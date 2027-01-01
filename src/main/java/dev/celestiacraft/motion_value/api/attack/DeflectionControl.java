package dev.celestiacraft.motion_value.api.attack;

import dev.celestiacraft.motion_value.api.action.ActionInterruptReason;
import dev.celestiacraft.motion_value.api.action.ActionRuntimeApi;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.api.damage.HitReceipt;
import top.matcha.somatics.api.damage.ResolutionOutcome;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class DeflectionControl {
	private static final Map<UUID, RecoilState> STATES = new ConcurrentHashMap<>();

	private DeflectionControl() {
	}

	// 判断攻击者当前是否被反震锁定派生
	public static boolean locked(LivingEntity actor) {
		if (actor == null) {
			return false;
		}
		if (!actor.isAlive() || actor.isRemoved() || actor.level() == null) {
			STATES.remove(actor.getUUID());
			return false;
		}
		return isLocked(actor.getUUID(), actor.level().getGameTime());
	}

	// 判断取消窗口是否对攻击者开放
	public static boolean isCancelWindowOpen(LivingEntity actor) {
		if (actor == null || actor.level() == null) {
			return false;
		}
		return isCancelWindowOpen(actor.getUUID(), actor.level().getGameTime());
	}

	// 按正式回执结算斩味消耗与弹刀反震
	public static void handleReceipt(LivingEntity actor, LivingEntity target, MoveDefinition move,
			boolean sharpnessEnabled, @Nullable HitReceipt receipt) {
		handleReceipt(actor, target, move, sharpnessEnabled, receipt, null);
	}

	// 按有效回执选取消耗，仅在写入斩味时取整
	public static void handleReceipt(LivingEntity actor, LivingEntity target, MoveDefinition move,
			boolean sharpnessEnabled, @Nullable HitReceipt receipt, @Nullable AttackDamage damage) {
		if (actor == null || target == null || move == null || receipt == null) {
			return;
		}
		if (!isValidReceipt(receipt)) {
			return;
		}
		DeflectionRule rule = DeflectionRuleRegistry.find(move.getId(), move.getAttacker().getId());
		if (rule == null) {
			return;
		}
		if (sharpnessEnabled) {
			int cost = receipt.deflected() ? rule.getDeflectSharpnessCost() : rule.getNormalSharpnessCost();
			SharpnessRuntime.consume(actor, damage == null ? cost : damage.sharpnessCost(cost));
		}
		if (receipt.deflected() && rule.hasRecoil() && canTriggerRecoil(actor, move)) {
			trigger(actor, target, rule);
		}
	}

	// 清除指定攻击者的反震状态
	public static void clear(LivingEntity actor) {
		Objects.requireNonNull(actor, "actor");
		clear(actor.getUUID());
	}

	// 按 UUID 清除反震状态
	public static void clear(UUID actorId) {
		Objects.requireNonNull(actorId, "actorId");
		STATES.remove(actorId);
	}

	// 清空全部反震状态
	public static void clearAll() {
		STATES.clear();
	}

	// 判断回执是否为有效结算结果
	static boolean isValidReceipt(HitReceipt receipt) {
		return receipt.outcome() == ResolutionOutcome.SETTLED && !receipt.invalidated();
	}

	// 判断回执是否为有效弹刀结果
	static boolean isValidDeflectedReceipt(HitReceipt receipt) {
		return isValidReceipt(receipt) && receipt.deflected();
	}

	// 登记一次反震状态供纯逻辑测试与触发调用
	static void begin(UUID actorId, long gameTime, DeflectionRule rule) {
		Objects.requireNonNull(actorId, "actorId");
		Objects.requireNonNull(rule, "rule");
		if (!rule.hasRecoil() || rule.getStaggerTicks() <= 0) {
			STATES.remove(actorId);
			return;
		}
		STATES.put(actorId, new RecoilState(gameTime, rule));
	}

	// 按当前游戏时间判断反震锁定是否生效
	static boolean isLocked(UUID actorId, long gameTime) {
		RecoilState state = STATES.get(actorId);
		if (state == null) {
			return false;
		}
		long elapsed = gameTime - state.startGameTime;
		if (elapsed < 0L || elapsed >= state.staggerTicks) {
			STATES.remove(actorId, state);
			return false;
		}
		if (!state.lockDerivation) {
			return false;
		}
		return !state.inCancelWindow(elapsed);
	}

	// 判断反震取消窗口是否开放且状态未过期
	static boolean isCancelWindowOpen(UUID actorId, long gameTime) {
		RecoilState state = STATES.get(actorId);
		if (state == null) {
			return false;
		}
		long elapsed = gameTime - state.startGameTime;
		if (elapsed < 0L || elapsed >= state.staggerTicks) {
			STATES.remove(actorId, state);
			return false;
		}
		return state.inCancelWindow(elapsed);
	}

	// 只在未切入其他新招式时触发反震, 避免误伤后续动作
	static boolean sameMove(@Nullable ResourceLocation current, ResourceLocation moveId) {
		if (current == null) {
			return true;
		}
		return current.equals(moveId);
	}

	// 判断当前动作是否仍为本次命中的原招式
	private static boolean canTriggerRecoil(LivingEntity actor, MoveDefinition move) {
		return sameMove(ActionRuntimeApi.getCurrentMove(actor), move.getId());
	}

	// 按目标与攻击者位置计算反震位移向量
	static Vec3 computeRecoilOffset(Vec3 attackerPos, Vec3 targetPos, @Nullable Vec3 look, double distance) {
		if (attackerPos == null || targetPos == null || !(distance > 0.0D)) {
			return Vec3.ZERO;
		}
		Vec3 difference = attackerPos.subtract(targetPos);
		Vec3 horizontal = new Vec3(difference.x, 0.0D, difference.z);
		if (horizontal.lengthSqr() < 1.0E-8D) {
			if (look == null) {
				return Vec3.ZERO;
			}
			horizontal = new Vec3(-look.x, 0.0D, -look.z);
		}
		if (horizontal.lengthSqr() < 1.0E-8D) {
			return Vec3.ZERO;
		}
		return horizontal.normalize().scale(distance);
	}

	// 触发反震状态、位移与反震动作
	private static void trigger(LivingEntity actor, LivingEntity target, DeflectionRule rule) {
		long gameTime = actor.level() == null ? 0L : actor.level().getGameTime();
		begin(actor.getUUID(), gameTime, rule);
		Vec3 offset = computeRecoilOffset(actor.position(), target.position(), actor.getLookAngle(), rule.getRecoilDistance());
		if (offset.lengthSqr() > 0.0D) {
			actor.move(MoverType.SELF, offset);
			if (actor instanceof ServerPlayer player) {
				player.connection.teleport(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
			}
		}
		ActionRuntimeApi.interrupt(actor, ActionInterruptReason.INTERRUPTED);
		if (rule.getRecoilMove() == null) {
			return;
		}
		ActionRuntimeApi.start(actor, rule.getRecoilMove());
	}

	private static class RecoilState {
		private final long startGameTime;
		private final int staggerTicks;
		private final boolean lockDerivation;
		private final int cancelStart;
		private final int cancelEnd;

		// 从规则复制反震时间轴与取消窗口
		private RecoilState(long startGameTime, DeflectionRule rule) {
			this.startGameTime = startGameTime;
			this.staggerTicks = rule.getStaggerTicks();
			this.lockDerivation = rule.isLockDerivation();
			this.cancelStart = rule.getCancelStart();
			this.cancelEnd = rule.getCancelEnd();
		}

		// 判断经过 tick 是否落在取消窗口内
		private boolean inCancelWindow(long elapsed) {
			if (cancelEnd <= cancelStart) {
				return false;
			}
			return elapsed >= cancelStart && elapsed < cancelEnd;
		}
	}
}