package dev.celestiacraft.motion_value.api.rule;

import dev.celestiacraft.motion_value.api.attack.AttackContext;
import dev.celestiacraft.motion_value.api.event.CombatStage;
import dev.celestiacraft.motion_value.api.event.RuleEvent;
import dev.celestiacraft.motion_value.api.modifier.ModifierApi;
import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.modifier.ModifierSnapshot;
import dev.celestiacraft.motion_value.common.somatics.SomaticsAdapter;
import net.minecraft.resources.ResourceLocation;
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
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

public class TriggerRegistry {
	private static final Set<ResourceLocation> TRIGGERS = ConcurrentHashMap.newKeySet();
	private static final Set<ResourceLocation> HIT_STAGES = Set.of(CombatStage.HIT_PRE.getId(),
			CombatStage.SPECIAL_SUCCESS.getId(), CombatStage.SPECIAL_FAILURE.getId(),
			CombatStage.DAMAGE_PRE.getId(), CombatStage.DAMAGE_POST.getId(), CombatStage.HIT_POST.getId());
	private static final ThreadLocal<Set<ResourceLocation>> ACTIVE = ThreadLocal.withInitial(HashSet::new);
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
		context.requireServer();
		AttackContext attack = Objects.requireNonNull(context.getAttack(), "attack");
		return runHit(context, modifiers, reaction, calculate, (packet) -> {
			return SomaticsAdapter.resolve(attack, packet);
		});
	}

	Optional<HitReceipt> runHit(RuleContext context, List<ModifierEntry> modifiers, Supplier<Reaction> reaction,
			Function<ModifierSnapshot, DamagePacket> calculate, Function<DamagePacket, HitReceipt> resolve) {
		RuleEvent.Pre hit = new RuleEvent.Pre(CombatStage.HIT_PRE, context, modifiers);
		if (!dispatch(hit)) {
			return Optional.empty();
		}
		Reaction result = Objects.requireNonNull(reaction.get(), "reaction");
		if (result == Reaction.FAILURE) {
			dispatch(new RuleEvent(CombatStage.SPECIAL_FAILURE.getId(), context));
		} else if (result != Reaction.NONE) {
			RuleEvent.SpecialSuccess success = new RuleEvent.SpecialSuccess(context, result == Reaction.CONSUMED);
			if (!dispatch(success) || success.isConsumed()) {
				return Optional.empty();
			}
		}
		RuleEvent.Pre damage = new RuleEvent.Pre(CombatStage.DAMAGE_PRE, context, hit.getModifiers());
		if (!dispatch(damage)) {
			return Optional.empty();
		}
		DamagePacket packet = calculate.apply(ModifierApi.snapshot(damage.getModifiers()));
		dispatch(RuleEvent.afterDamage(context, packet));
		HitReceipt receipt = resolve.apply(packet);
		if (receipt.outcome() == ResolutionOutcome.SETTLED && !receipt.invalidated()) {
			dispatch(RuleEvent.afterHit(context, packet, receipt));
		}
		return Optional.of(receipt);
	}

	// 同一同步调用链内禁止重复进入同名触发点
	boolean dispatch(RuleEvent event) {
		ResourceLocation id = event.getTrigger();
		Set<ResourceLocation> active = ACTIVE.get();
		if (active.size() >= MAX_DEPTH || !active.add(id)) {
			return false;
		}
		try {
			for (Rule rule : rules.getOrDefault(id, List.of())) {
				rule.execute(event);
				if (event.isCanceled()) {
					return false;
				}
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

	public enum Reaction {
		NONE, FAILURE, SUCCESS, CONSUMED
	}
}