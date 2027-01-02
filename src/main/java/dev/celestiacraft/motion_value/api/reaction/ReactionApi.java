package dev.celestiacraft.motion_value.api.reaction;

import dev.celestiacraft.motion_value.api.action.ActionRuntimeApi;
import dev.celestiacraft.motion_value.api.action.ActionWindows;
import dev.celestiacraft.motion_value.api.attack.AttackContext;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import dev.celestiacraft.motion_value.api.rule.TriggerRegistry;
import dev.celestiacraft.motion_value.common.event.ReactionEvent;
import dev.celestiacraft.motion_value.common.event.ReactionEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;

public class ReactionApi {
	private static volatile @Nullable ReactionValueProvider valueProvider;

	private ReactionApi() {
	}

	// 设置防守方条件求值使用的数值来源
	public static void setValueProvider(@Nullable ReactionValueProvider provider) {
		valueProvider = provider;
	}

	// 按优先级与激活顺序选取首个可用反应并返回分类
	public static TriggerRegistry.Reaction react(RuleContext context, MoveDefinition move) {
		TriggerRegistry.ReactionSource pending = pending(context, move, () -> {
			return true;
		});
		TriggerRegistry.Reaction result = pending.get();
		pending.accepted();
		return result;
	}

	// 让命中调度在特殊判定事件通过后提交窗口消耗
	public static TriggerRegistry.ReactionSource pending(RuleContext context, MoveDefinition move, BooleanSupplier active) {
		Objects.requireNonNull(context, "context");
		Objects.requireNonNull(move, "move");
		return new TriggerRegistry.ReactionSource() {
			private final LivingEntity actor = resolveActor(context);
			private Selection selected;

			@Override
			public boolean isActive() {
				return active.getAsBoolean();
			}

			@Override
			public TriggerRegistry.Reaction get() {
				if (actor == null || !isActive()) {
					return TriggerRegistry.Reaction.NONE;
				}
				List<ActionWindows.ActiveWindow> candidates = ActionWindows.active(actor);
				if (candidates.isEmpty()) {
					return TriggerRegistry.Reaction.NONE;
				}
				Entity source = resolveSource(context, actor);
				Vec3 position = resolveSourcePosition(context, source);
				RuleValues fallback = context.getAttack() == null ? context.getValues() : ActionRuntimeApi.getActionValues(actor);
				RuleContext defender = new RuleContext(actor, source, actor, context.getAttack(),
						context.getSkillLevel(), defenderValues(actor, fallback));
				selected = select(candidates, defender, move, actor, source, position, null);
				if (selected == null) {
					return TriggerRegistry.Reaction.NONE;
				}
				if (selected.window.getConsume() == ReactionWindow.ConsumePolicy.ON_TRIGGER
						|| selected.outcome == ReactionOutcome.EVADED) {
					accepted();
				}
				return selected.outcome.toReaction();
			}

			@Override
			public ResourceLocation getType() {
				return selected == null ? null : selected.window.getType();
			}

			@Override
			public void accepted() {
				if (selected != null && shouldConsume(selected.window, selected.outcome)) {
					ActionWindows.consume(actor, selected.active.getActivationId());
				}
			}
		};
	}

	// 原版受击入口触发窗口并允许监听方改写或取消
	@Nullable
	public static ReactionOutcome reactVanilla(LivingEntity actor, @Nullable Entity source,
			DamageSource damageSource, float amount) {
		Objects.requireNonNull(actor, "actor");
		Objects.requireNonNull(damageSource, "damageSource");
		if (TriggerRegistry.isResolvingHit()) {
			return null;
		}
		List<ActionWindows.ActiveWindow> candidates = ActionWindows.active(actor);
		if (candidates.isEmpty()) {
			return null;
		}
		Vec3 sourcePosition = null;
		if (source != null) {
			sourcePosition = source.position();
		} else {
			sourcePosition = damageSource.getSourcePosition();
		}
		RuleValues values = defenderValues(actor, ActionRuntimeApi.getActionValues(actor));
		RuleContext defender = new RuleContext(actor, source, actor, null, 0, values);
		Selection selection = select(candidates, defender, null, actor, source, sourcePosition, damageSource);
		if (selection == null) {
			return null;
		}
		ReactionEvent event = new ReactionEvent(actor, source, damageSource, amount, selection.window, selection.outcome);
		ReactionEvents.post(event);
		ReactionOutcome outcome = event.getOutcome();
		if (selection.window.getConsume() == ReactionWindow.ConsumePolicy.ON_TRIGGER
				|| (!event.isCanceled() && shouldConsume(selection.window, outcome))) {
			ActionWindows.consume(actor, selection.active.getActivationId());
		}
		if (event.isCanceled()) {
			return null;
		}
		return outcome;
	}

	// 遍历窗口并返回首个非空处理结果
	@Nullable
	private static Selection select(List<ActionWindows.ActiveWindow> candidates, RuleContext rule,
			@Nullable MoveDefinition move, LivingEntity actor, @Nullable Entity source,
			@Nullable Vec3 sourcePosition, @Nullable DamageSource damageSource) {
		for (ActionWindows.ActiveWindow active : candidates) {
			ReactionWindow window = active.getWindow();
			if (!window.getCondition().test(rule)) {
				continue;
			}
			if (!withinAngle(actor, window, sourcePosition)) {
				continue;
			}
			ReactionHandler handler = ReactionHandlers.require(window.getType());
			ReactionContext reaction = new ReactionContext(rule, move, actor, window, source, sourcePosition,
					damageSource);
			ReactionOutcome outcome = handler.evaluate(reaction);
			if (outcome == null) {
				continue;
			}
			return new Selection(active, window, outcome);
		}
		return null;
	}

	// 取防守方数值快照或回退到命中上下文快照
	private static RuleValues defenderValues(LivingEntity actor, RuleValues fallback) {
		ReactionValueProvider provider = valueProvider;
		if (provider != null) {
			RuleValues values = provider.values(actor);
			if (values != null) {
				return values;
			}
		}
		return fallback;
	}

	// 判断本次分类是否触发窗口消耗
	private static boolean shouldConsume(ReactionWindow window, ReactionOutcome outcome) {
		if (window.getConsume() == ReactionWindow.ConsumePolicy.ON_TRIGGER) {
			return true;
		}
		if (window.getConsume() == ReactionWindow.ConsumePolicy.ON_SUCCESS) {
			return outcome.isSuccess();
		}
		return false;
	}

	// 确定当前受击侧的实体键
	@Nullable
	private static LivingEntity resolveActor(RuleContext context) {
		AttackContext attack = context.getAttack();
		if (attack != null) {
			return attack.getTarget();
		}
		return context.getTarget();
	}

	// 优先取伤害直接来源并回退至原版受击观测
	@Nullable
	private static Entity resolveSource(RuleContext context, LivingEntity actor) {
		if (context.getSource() != null) {
			return context.getSource();
		}
		if (context.getCaster() != null && context.getCaster() != actor) {
			return context.getCaster();
		}
		return ReactionEvents.recentSource(actor);
	}

	// 取来源实体位置或命中来源位置
	@Nullable
	private static Vec3 resolveSourcePosition(RuleContext context, @Nullable Entity source) {
		if (context.getAttack() != null && context.getAttack().isOwnerLocked()) {
			return context.getAttack().getHit().sourcePosition();
		}
		if (source != null) {
			return source.position();
		}
		AttackContext attack = context.getAttack();
		if (attack != null) {
			return attack.getHit().sourcePosition();
		}
		return null;
	}

	// 按水平朝向检查窗口配置的夹角上限
	private static boolean withinAngle(LivingEntity actor, ReactionWindow window, @Nullable Vec3 sourcePosition) {
		Double limit = window.getAngle();
		if (limit == null || limit >= 360.0D) {
			return true;
		}
		if (sourcePosition == null) {
			return false;
		}
		Vec3 origin = actor.position();
		Vec3 toSource = new Vec3(sourcePosition.x - origin.x, 0.0D, sourcePosition.z - origin.z);
		if (toSource.lengthSqr() < 1.0E-8D) {
			return false;
		}
		Vec3 look = actor.getLookAngle();
		Vec3 facing = new Vec3(look.x, 0.0D, look.z);
		if (facing.lengthSqr() < 1.0E-8D) {
			double radians = Math.toRadians(actor.getYRot());
			facing = new Vec3(-Math.sin(radians), 0.0D, Math.cos(radians));
		}
		double dot = facing.normalize().dot(toSource.normalize());
		double clamped = Math.max(-1.0D, Math.min(1.0D, dot));
		double degrees = Math.toDegrees(Math.acos(clamped));
		return degrees <= limit + 1.0E-6D;
	}

	private static class Selection {
		private final ActionWindows.ActiveWindow active;
		private final ReactionWindow window;
		private final ReactionOutcome outcome;

		private Selection(ActionWindows.ActiveWindow active, ReactionWindow window, ReactionOutcome outcome) {
			this.active = active;
			this.window = window;
			this.outcome = outcome;
		}
	}
}