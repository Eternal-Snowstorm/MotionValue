package dev.celestiacraft.motion_value.api.attack;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.modifier.ModifierBounds;
import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.modifier.ModifierSnapshot;
import dev.celestiacraft.motion_value.api.move.AttackerDefinition;
import dev.celestiacraft.motion_value.api.move.HitSegment;
import dev.celestiacraft.motion_value.api.move.MoveDamage;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import dev.celestiacraft.motion_value.api.rule.TriggerRegistry;
import dev.celestiacraft.motion_value.common.attack.DeflectionPhaseHandler;
import dev.celestiacraft.motion_value.common.somatics.SomaticsAdapter;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.api.damage.DamageChannelEntry;
import top.matcha.somatics.api.damage.DamageFlag;
import top.matcha.somatics.api.damage.DamagePacket;
import top.matcha.somatics.api.damage.DeflectionSpec;
import top.matcha.somatics.api.damage.HitContext;
import top.matcha.somatics.api.damage.HitReceipt;
import top.matcha.somatics.api.damage.ImpactSpec;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

public class AttackDamage {
	public static final ResourceLocation NORMAL = MotionValue.loadResource("normal");
	public static final ResourceLocation NEGATIVE = MotionValue.loadResource("negative_critical");
	public static final ResourceLocation CRITICAL = MotionValue.loadResource("critical");
	public static final ResourceLocation BOOSTED = MotionValue.loadResource("boosted_critical");

	private static final ModifierBounds NON_NEGATIVE = ModifierBounds.of(0.0D, Double.POSITIVE_INFINITY);
	private static final ModifierBounds AFFINITY = ModifierBounds.of(-100.0D, 100.0D);
	private final DamagePacket packet;
	private final ModifierSnapshot modifiers;
	private final ResourceLocation criticalType;
	private final double affinity;
	private final boolean weaknessApplied;

	private AttackDamage(DamagePacket packet, ResourceLocation criticalType, double affinity, boolean weaknessApplied,
			ModifierSnapshot modifiers) {
		this.modifiers = modifiers;
		this.packet = packet;
		this.criticalType = criticalType;
		this.affinity = affinity;
		this.weaknessApplied = weaknessApplied;
	}

	// 调度方传入已选变体和已过滤的命中，沿用段规则与 SC 正式结算
	public static Optional<HitReceipt> resolve(RuleContext context, MoveDefinition move, DamageInput input,
			List<ModifierEntry> modifiers, Supplier<TriggerRegistry.Reaction> reaction) {
		return resolve(context, move, input, modifiers, reaction, () -> {
		});
	}

	// 格挡记录由调度方写入，不能从空回执推断格挡成功
	public static Optional<HitReceipt> resolve(RuleContext context, MoveDefinition move, DamageInput input,
			List<ModifierEntry> modifiers, Supplier<TriggerRegistry.Reaction> reaction, Runnable onBlocked) {
		AttackContext attack = Objects.requireNonNull(context.getAttack(), "attack");
		AttackSegmentHandle handle = attack.getSegment();
		if (!attack.getMoveId().equals(move.getId()) || handle.getSegmentIndex() >= move.getSegments().size()) {
			throw new IllegalArgumentException("Hit does not match the selected move and segment");
		}
		HitSegment segment = move.getSegments().get(handle.getSegmentIndex());
		try (DeflectionPhaseHandler.Scope ignored = DeflectionPhaseHandler.enter(move, attack)) {
			return segment.getTriggers().resolveHit(context, modifiers, reaction, (snapshot) -> {
				AttackDamage damage = calculate(context, move, handle, attack.getHit(), input, snapshot, (tag) -> {
					return SomaticsAdapter.getEffectiveHitzone(attack, tag);
				}, () -> {
					return attack.getTarget().getRandom().nextDouble();
				});
				attack.setDamage(damage);
				return damage.packet;
			}, onBlocked);
		}
	}

	// 同一次命中共用修正快照、弱点加成与一次会心判定
	static AttackDamage calculate(RuleContext context, MoveDefinition move, AttackSegmentHandle handle, HitContext hit,
			DamageInput input, ModifierSnapshot stats, ToIntFunction<ResourceLocation> hitzone, DoubleSupplier random) {
		AttackerDefinition owner = move.getAttacker();
		HitSegment segment = move.getSegments().get(handle.getSegmentIndex());
		MoveDamage damage = segment.getDamage();
		SharpnessTier tier = damage.usesSharpness() ? input.getSharpness() : SharpnessTier.NONE;
		boolean canCrit = damage.canCrit() && damage.getChannelTemplates().stream().anyMatch((channel) -> {
			return !direct(channel);
		});
		boolean weakness = canCrit && matchesWeakness(damage, input, hitzone);
		double baseAffinity = owner.getAffinity() + (weakness ? input.getAffinityBonus() : 0.0D);
		double affinity = canCrit ? stats.evaluate(DamageStats.AFFINITY, baseAffinity, AFFINITY) : 0.0D;
		boolean critical = affinity != 0.0D && random.getAsDouble() < Math.abs(affinity) / 100.0D;
		double physicalCrit = 1.0D;
		double elementCrit = 1.0D;
		ResourceLocation type = NORMAL;
		if (critical && affinity > 0.0D) {
			physicalCrit = stats.evaluate(DamageStats.CRITICAL_MULTIPLIER, 1.25D, NON_NEGATIVE);
			elementCrit = stats.evaluate(DamageStats.ELEMENT_CRITICAL_MULTIPLIER, 1.0D, NON_NEGATIVE);
			type = physicalCrit > 1.25D ? BOOSTED : CRITICAL;
		} else if (critical) {
			physicalCrit = 0.75D;
			type = NEGATIVE;
		}
		List<DamageChannelEntry> channels = new ArrayList<>();
		for (DamageChannelEntry template : damage.getChannelTemplates()) {
			if (direct(template)) {
				channels.add(template);
				continue;
			}
			ResourceLocation element = template.effectiveElementId();
			double raw = element == null ? physical(owner, damage, stats) * tier.getPhysical() * physicalCrit
					: elemental(owner, damage, stats, element) * tier.getElemental() * elementCrit;
			double value = stats.evaluate(DamageStats.channel(template.channelId()), raw, NON_NEGATIVE);
			channels.add(new DamageChannelEntry(template.channelId(), output(value), template.damageTypeTag(),
					template.elementId(), template.flags()));
		}
		DeflectionSpec deflection = tier == SharpnessTier.NONE ? null : new DeflectionSpec(tier.getTier(), damage.hasMindsEye());
		DamagePacket packet = new DamagePacket(context.getSource(), context.getCaster(), channels, impact(segment, stats),
				accumulation(owner, damage, stats), hit, deflection, handle.getSegmentToken(), input.getForm(), input.getTraits());
		return new AttackDamage(packet, type, affinity, weakness, stats);
	}

	// 消耗复用本次命中的修正快照
	int sharpnessCost(int base) {
		return modifiers.evaluateInt(DamageStats.SHARPNESS_COST, base, 0, Integer.MAX_VALUE);
	}

	private static boolean direct(DamageChannelEntry channel) {
		Set<DamageFlag> flags = channel.flags();
		return flags.contains(DamageFlag.FIXED) || flags.contains(DamageFlag.PERCENT_MAX_HEALTH);
	}

	private static boolean matchesWeakness(MoveDamage damage, DamageInput input, ToIntFunction<ResourceLocation> hitzone) {
		if (input.getAffinityBonus() == 0.0D || input.getWeaknessTags().isEmpty()) {
			return false;
		}
		Set<ResourceLocation> checked = new HashSet<>();
		for (DamageChannelEntry channel : damage.getChannelTemplates()) {
			ResourceLocation tag = channel.damageTypeTag();
			if (!direct(channel) && !channel.flags().contains(DamageFlag.IGNORE_HITZONE)
					&& input.getWeaknessTags().contains(tag) && checked.add(tag)
					&& hitzone.applyAsInt(tag) >= input.getThreshold()) {
				return true;
			}
		}
		return false;
	}

	private static double physical(AttackerDefinition owner, MoveDamage damage, ModifierSnapshot stats) {
		double multiplier = stats.evaluate(DamageStats.MULTIPLIER, owner.getMultiplier());
		if (multiplier <= 0.0D) {
			throw new IllegalArgumentException("Modified weapon multiplier must be positive");
		}
		double attack = stats.evaluate(DamageStats.ATTACK, owner.getAttack(), NON_NEGATIVE);
		double motion = stats.evaluate(DamageStats.MOTION_VALUE, damage.getMotionValue(), NON_NEGATIVE);
		return attack / multiplier * (motion / 100.0D);
	}

	private static double elemental(AttackerDefinition owner, MoveDamage damage, ModifierSnapshot stats, ResourceLocation id) {
		double panel = stats.evaluate(DamageStats.element(id), owner.getElements().getOrDefault(id, 0.0D), NON_NEGATIVE);
		double modifier = stats.evaluate(DamageStats.ELEMENT_MODIFIER, damage.getElementModifier(), NON_NEGATIVE);
		return panel / 10.0D * modifier;
	}

	// 同 id 面板与判定段积蓄先相加，异常补正只应用一次
	private static Map<ResourceLocation, Float> accumulation(AttackerDefinition owner, MoveDamage damage, ModifierSnapshot stats) {
		Map<ResourceLocation, Double> bases = new HashMap<>(owner.getAccumulation());
		damage.getAccumulation().forEach((id, value) -> {
			bases.merge(id, value, Double::sum);
		});
		double modifier = stats.evaluate(DamageStats.STATUS_MODIFIER, damage.getStatusModifier(), NON_NEGATIVE);
		Map<ResourceLocation, Float> values = new HashMap<>();
		bases.forEach((id, value) -> {
			double amount = stats.evaluate(DamageStats.accumulation(id), value, NON_NEGATIVE);
			values.put(id, output(amount * modifier));
		});
		return values;
	}

	@Nullable
	private static ImpactSpec impact(HitSegment segment, ModifierSnapshot stats) {
		ImpactSpec impact = segment.getImpact();
		if (impact == null) {
			return null;
		}
		int ticks = stats.evaluateInt(DamageStats.STAGGER_TIME, impact.staggerTicks(), 0, Integer.MAX_VALUE);
		return new ImpactSpec(impact.level(), ticks, impact.knockback(), impact.kind());
	}

	private static float output(double value) {
		float result = (float) value;
		if (!Float.isFinite(result) || result < 0.0F) {
			throw new ArithmeticException("Invalid outgoing damage or accumulation: " + value);
		}
		return result;
	}

	public DamagePacket getPacket() {
		return packet;
	}

	public ResourceLocation getCriticalType() {
		return criticalType;
	}

	public double getAffinity() {
		return affinity;
	}

	public boolean isWeaknessApplied() {
		return weaknessApplied;
	}
}