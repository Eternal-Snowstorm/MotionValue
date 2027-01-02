package dev.celestiacraft.motion_value.api.rule;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.attack.AttackContext;
import dev.celestiacraft.motion_value.api.attack.AttackDamage;
import dev.celestiacraft.motion_value.api.event.CombatStage;
import dev.celestiacraft.motion_value.api.event.RuleEvent;
import dev.celestiacraft.motion_value.api.feedback.FeedbackService;
import dev.celestiacraft.motion_value.api.modifier.ModifierApi;
import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.modifier.ModifierSnapshot;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.move.MoveRegistry;
import dev.celestiacraft.motion_value.api.skill.SkillApi;
import dev.celestiacraft.motion_value.common.attack.IndirectSource;
import dev.celestiacraft.motion_value.common.somatics.SomaticsAdapter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.MinecraftForge;
import top.matcha.somatics.api.damage.DamagePacket;
import top.matcha.somatics.api.damage.HitReceipt;
import top.matcha.somatics.api.damage.ResolutionOutcome;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

public class TriggerRegistry {
	private static final Set<ResourceLocation> TRIGGERS = ConcurrentHashMap.newKeySet();
	private static final Set<ResourceLocation> HIT_STAGES = Set.of(CombatStage.HIT_PRE.getId(),
			CombatStage.SPECIAL_SUCCESS.getId(), CombatStage.SPECIAL_FAILURE.getId(),
			CombatStage.DAMAGE_PRE.getId(), CombatStage.DAMAGE_POST.getId(), CombatStage.CRITICAL.getId(),
			CombatStage.WEAKNESS.getId(), CombatStage.HIT_POST.getId());
	private static final ThreadLocal<Set<ResourceLocation>> ACTIVE = ThreadLocal.withInitial(HashSet::new);
	private static final ThreadLocal<RuleContext> RESOLVING = new ThreadLocal<>();
	private static final int MAX_DEPTH = 32;

	static {
		for (CombatStage stage : CombatStage.values()) {
			register(stage.getId());
		}
	}

	private final Map<ResourceLocation, List<Rule>> rules;
	private final Consumer<RuleEvent> publisher;

	public static void register(ResourceLocation id) {
		if (!TRIGGERS.add(id)) {
			throw new IllegalArgumentException("Duplicate trigger: " + id);
		}
	}

	// 每个来源按注册顺序编译规则，重载时整体替换
	public TriggerRegistry(List<Rule> rules) {
		this(rules, (event) -> {
			MinecraftForge.EVENT_BUS.post(event);
		});
	}

	TriggerRegistry(List<Rule> rules, Consumer<RuleEvent> publisher) {
		this.publisher = Objects.requireNonNull(publisher, "publisher");
		Map<ResourceLocation, List<Rule>> groups = new HashMap<>();
		for (Rule rule : rules) {
			requireRegistered(rule.getTrigger());
			groups.computeIfAbsent(rule.getTrigger(), (id) -> {
				return new ArrayList<>();
			}).add(rule);
		}
		groups.replaceAll((id, group) -> {
			group.sort(Comparator.comparingInt(Rule::getPriority).reversed());
			return List.copyOf(group);
		});
		this.rules = Map.copyOf(groups);
	}

	// 动作和其他具名触发点独立触发，命中阶段只能按固定顺序进入
	public void fire(ResourceLocation trigger, RuleContext context) {
		context.requireServer();
		requireRegistered(trigger);
		if (HIT_STAGES.contains(trigger)) {
			throw new IllegalArgumentException("Use resolveHit for hit stages");
		}
		dispatch(new RuleEvent(trigger, context));
	}

	// 调度方已完成段过滤，此处固定判定、计算和结算的先后关系
	public Optional<HitReceipt> resolveHit(RuleContext context, List<ModifierEntry> modifiers,
			Supplier<Reaction> reaction, Function<ModifierSnapshot, DamagePacket> calculate) {
		return resolveHit(context, modifiers, reaction, calculate, () -> {
		});
	}

	public Optional<HitReceipt> resolveHit(RuleContext context, List<ModifierEntry> modifiers,
			Supplier<Reaction> reaction, Function<ModifierSnapshot, DamagePacket> calculate, Runnable onBlocked) {
		context.requireServer();
		AttackContext attack = Objects.requireNonNull(context.getAttack(), "attack");
		return runHit(context, modifiers, reaction, calculate, (packet) -> {
			return settle(context, packet, () -> {
				return SomaticsAdapter.resolve(attack, packet);
			});
		}, Objects.requireNonNull(onBlocked, "onBlocked"));
	}

	Optional<HitReceipt> runHit(RuleContext context, List<ModifierEntry> modifiers, Supplier<Reaction> reaction,
			Function<ModifierSnapshot, DamagePacket> calculate, Function<DamagePacket, HitReceipt> resolve) {
		return runHit(context, modifiers, reaction, calculate, resolve, () -> {
		});
	}

	Optional<HitReceipt> runHit(RuleContext context, List<ModifierEntry> modifiers, Supplier<Reaction> reaction,
			Function<ModifierSnapshot, DamagePacket> calculate, Function<DamagePacket, HitReceipt> resolve, Runnable onBlocked) {
		RuleEvent.Pre hit = new RuleEvent.Pre(CombatStage.HIT_PRE, context, modifiers);
		ReactionSource source = reaction instanceof ReactionSource pending ? pending : null;
		if (!dispatch(hit) || (source != null && !source.isActive())) {
			return Optional.empty();
		}
		Reaction result = Objects.requireNonNull(reaction.get(), "reaction");
		if (result == Reaction.EVADED) {
			return Optional.empty();
		}
		if (result == Reaction.FAILURE) {
			dispatch(new RuleEvent(CombatStage.SPECIAL_FAILURE.getId(), context));
		} else if (result != Reaction.NONE) {
			RuleEvent.SpecialSuccess success = new RuleEvent.SpecialSuccess(context, result == Reaction.CONSUMED,
					source == null ? null : source.getType());
			if (!dispatch(success) || (source != null && !source.isActive())) {
				return Optional.empty();
			}
			// 削血格挡同样占用本段目标，但仍需提交本次剩余伤害
			if (source != null && (result != Reaction.CONSUMED || success.isConsumed())) {
				source.accepted();
			}
			if (success.isConsumed() || result == Reaction.BLOCKED) {
				onBlocked.run();
			}
			if (success.isConsumed()) {
				return Optional.empty();
			}
		}
		RuleEvent.Pre damage = new RuleEvent.Pre(CombatStage.DAMAGE_PRE, context, hit.getModifiers());
		if (!dispatch(damage) || (source != null && !source.isActive())) {
			return Optional.empty();
		}
		DamagePacket packet = calculate.apply(ModifierApi.snapshot(damage.getModifiers()));
		dispatch(RuleEvent.afterDamage(context, packet));
		if (source != null && !source.isActive()) {
			return Optional.empty();
		}
		HitReceipt receipt = submit(context, () -> {
			return resolve.apply(packet);
		});
		if (receipt.outcome() == ResolutionOutcome.SETTLED && !receipt.invalidated()) {
			AttackContext attack = context.getAttack();
			AttackDamage damageResult = attack == null ? null : attack.getDamage();
			if (damageResult != null && !AttackDamage.NORMAL.equals(damageResult.getCriticalType())) {
				dispatch(RuleEvent.settled(CombatStage.CRITICAL, context, packet, receipt));
			}
			if (damageResult != null && damageResult.isWeaknessApplied()) {
				dispatch(RuleEvent.settled(CombatStage.WEAKNESS, context, packet, receipt));
			}
			dispatch(RuleEvent.afterHit(context, packet, receipt));
		}
		return Optional.of(receipt);
	}

	// 仅向本次命中的负责人发布正式回执
	static HitReceipt settle(RuleContext context, DamagePacket packet, Supplier<HitReceipt> resolve) {
		AttackContext attack = context.getAttack();
		LivingEntity target = attack == null ? context.getTarget() : attack.getTarget();
		HitReceipt receipt = resolve.get();
		if (target == null || !(target.level() instanceof ServerLevel level)
				|| receipt == null || receipt.outcome() != ResolutionOutcome.SETTLED || receipt.invalidated()) {
			return receipt;
		}
		ResourceLocation moveId = attack == null ? null : attack.getMoveId();
		AttackDamage damage = attack == null ? null : attack.getDamage();
		ResourceLocation critical = damage != null && damage.getPacket() == packet
				? damage.getCriticalType() : AttackDamage.NORMAL;
		try {
			UUID owner = IndirectSource.responsible(context);
			ServerPlayer player = owner == null ? null : level.getServer().getPlayerList().getPlayer(owner);
			if (player == null || player.hasDisconnected() || player.level() != level) {
				return receipt;
			}
			MoveDefinition move = moveId == null ? null : MoveRegistry.INSTANCE.snapshot().move(moveId).orElse(null);
			FeedbackService.publish(player, move == null ? null : move.getAttacker().getId(), moveId,
					target, packet, receipt, critical);
		} catch (RuntimeException exception) {
			MotionValue.LOGGER.warn("Failed to publish hit feedback for {}", moveId, exception);
		}
		return receipt;
	}

	// 保存嵌套结算上下文，避免重复进入原版受击反应
	static HitReceipt submit(RuleContext context, Supplier<HitReceipt> resolve) {
		RuleContext previous = RESOLVING.get();
		RESOLVING.set(context);
		try {
			return resolve.get();
		} finally {
			if (previous == null) {
				RESOLVING.remove();
			} else {
				RESOLVING.set(previous);
			}
		}
	}

	// SC 提交内的原版受击事件不能重复执行反应
	public static boolean isResolvingHit() {
		return RESOLVING.get() != null;
	}

	// 同一同步调用链内禁止重复进入同名触发点
	boolean dispatch(RuleEvent event) {
		ResourceLocation id = event.getTrigger();
		Set<ResourceLocation> active = ACTIVE.get();
		if (active.size() >= MAX_DEPTH || !active.add(id)) {
			return false;
		}
		try {
			List<Rule> local = rules.getOrDefault(id, List.of());
			int[] cursor = {0};
			IntConsumer through = (priority) -> {
				while (!event.isCanceled() && cursor[0] < local.size()
						&& local.get(cursor[0]).getPriority() >= priority) {
					local.get(cursor[0]++).execute(event);
				}
			};
			if (event.getContext().getCaster() != null) {
				SkillApi.trigger(event, through);
			}
			through.accept(Integer.MIN_VALUE);
			if (event.isCanceled()) {
				return false;
			}
			publisher.accept(event);
			return !event.isCanceled();
		} finally {
			active.remove(id);
			if (active.isEmpty()) {
				ACTIVE.remove();
			}
		}
	}

	private static void requireRegistered(ResourceLocation trigger) {
		if (!TRIGGERS.contains(trigger)) {
			throw new IllegalArgumentException("Unknown trigger: " + trigger);
		}
	}

	// 支持在成功事件通过后才消耗反应窗口
	public interface ReactionSource extends Supplier<Reaction> {
		boolean isActive();

		ResourceLocation getType();

		void accepted();
	}

	public enum Reaction {
		NONE, FAILURE, SUCCESS, CONSUMED, BLOCKED, EVADED
	}
}
