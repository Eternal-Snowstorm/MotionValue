package dev.celestiacraft.motion_value.api.attack;

import dev.celestiacraft.motion_value.api.enhancement.WeaponEnhancementApi;
import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.move.HitSegment;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import dev.celestiacraft.motion_value.api.skill.SkillApi;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.api.damage.AttackForm;
import top.matcha.somatics.api.damage.DamageChannelEntry;
import top.matcha.somatics.api.damage.DamageFlag;
import top.matcha.somatics.api.damage.HitContext;
import top.matcha.somatics.api.parts.HitzoneApi;
import top.matcha.somatics.common.parts.BodyPartEntity;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public class AttackSettings {
	// 命中伤害输入由外部按上下文生成
	@FunctionalInterface
	public interface DamageInputProvider {
		DamageInput provide(AttackHitInfo hit);
	}

	// 修正来源按顺序汇总并保持浮点
	@FunctionalInterface
	public interface ModifierSource {
		List<ModifierEntry> collect(AttackHitInfo hit);
	}

	// 技能等级在规则求值前提供
	@FunctionalInterface
	public interface SkillLevelProvider {
		int getSkillLevel(AttackHitInfo hit);
	}

	// 计算部位用于范围选部位的肉质分
	@FunctionalInterface
	public interface PartHitzoneProvider {
		double score(LivingEntity target, BodyPartEntity part, MoveDefinition move, int segmentIndex,
				HitSegment segment);
	}

	// 判断候选部位是否属于头部
	@FunctionalInterface
	public interface HeadPartProvider {
		boolean isHead(LivingEntity target, BodyPartEntity part);
	}

	// 提供范围选部位的距离基准中心
	@FunctionalInterface
	public interface AoeCenterProvider {
		Vec3 center(LivingEntity actor, LivingEntity target, MoveDefinition move, int segmentIndex, AABB bounds);
	}

	// 把体积局部偏移放置到世界空间
	@FunctionalInterface
	public interface VolumePlacement {
		Vec3 worldOrigin(LivingEntity actor, HitVolume volume, int tick);
	}

	// 判断两次采样间姿态是否不连续
	@FunctionalInterface
	public interface TeleportDetector {
		boolean isDiscontinuous(LivingEntity actor, Vec3 previousAnchor, Vec3 currentAnchor,
				@Nullable ResourceKey<Level> previousDimension, @Nullable ResourceKey<Level> currentDimension);
	}

	// 过滤候选目标实体
	@FunctionalInterface
	public interface TargetFilter {
		boolean accept(LivingEntity actor, LivingEntity target);
	}

	// 构造传给受击结算的命中上下文
	@FunctionalInterface
	public interface HitContextProvider {
		HitContext create(AttackHitInfo hit, Vec3 hitPosition);
	}

	// 提供写入攻击上下文的命中位置
	@FunctionalInterface
	public interface HitPositionProvider {
		Vec3 position(LivingEntity target, @Nullable BodyPartEntity part);
	}

	// 判断本次命中是否触发命中停顿
	@FunctionalInterface
	public interface HitStopPredicate {
		boolean shouldPause(boolean blocked, boolean effectiveSettlement, boolean receiptPresent);
	}

	// 默认修正来源纳入当前武器强化态, 技能后续接线可追加
	public static final ModifierSource WEAPON_ENHANCEMENT = (hit) -> {
		if (hit.getActor() instanceof ServerPlayer player) {
			return WeaponEnhancementApi.entries(player);
		}
		return List.of();
	};

	// 默认接入被动技能修正, 与武器强化态一起汇总
	public static final ModifierSource PASSIVE_SKILLS = (hit) -> {
		if (hit.getActor() instanceof ServerPlayer player) {
			return SkillApi.entries(player);
		}
		return List.of();
	};

	private DamageInputProvider damageInputProvider;
	private SharpnessTier defaultSharpness = SharpnessTier.NONE;
	private AttackForm defaultForm = AttackForm.MELEE;
	private Set<ResourceLocation> defaultTraits = Set.of();
	private Set<ResourceLocation> defaultWeaknessTags = Set.of();
	private int defaultWeaknessThreshold = 0;
	private double defaultAffinityBonus = 0.0D;
	private List<ModifierSource> modifierSources = new ArrayList<>();
	private SkillLevelProvider skillLevelProvider;
	private PartSelectionStrategy partSelectionStrategy = PartSelectionStrategy.WEAKNESS_FIRST;
	private double partTieEpsilon = AoePartSelector.DEFAULT_TIE_EPSILON;
	private PartHitzoneProvider hitzoneProvider;
	private HeadPartProvider headPartProvider;
	private AoeCenterProvider aoeCenterProvider;
	private VolumePlacement volumePlacement;
	private TeleportDetector teleportDetector;
	private double teleportDistance = 8.0D;
	private TargetFilter targetFilter;
	private HitContextProvider hitContextProvider;
	private HitPositionProvider hitPositionProvider;
	private HitStopPolicy hitStopPolicy = HitStopPolicy.MAX;
	private HitStopPredicate hitStopPredicate;

	// 建立带默认实现的可配置对象
	public AttackSettings() {
		this.damageInputProvider = (hit) -> {
			return new DamageInput(AttackSettings.this.defaultSharpness, AttackSettings.this.defaultForm,
					AttackSettings.this.defaultTraits, AttackSettings.this.defaultWeaknessTags,
					AttackSettings.this.defaultWeaknessThreshold, AttackSettings.this.defaultAffinityBonus);
		};
		this.modifierSources.add(WEAPON_ENHANCEMENT);
		this.modifierSources.add(PASSIVE_SKILLS);
		this.skillLevelProvider = (hit) -> {
			return 0;
		};
		this.hitzoneProvider = AttackSettings::defaultHitzone;
		this.headPartProvider = AttackSettings::defaultHead;
		this.aoeCenterProvider = (actor, target, move, segmentIndex, bounds) -> {
			return bounds.getCenter();
		};
		this.volumePlacement = (actor, volume, tick) -> {
			return actor.position().add(volume.offsetAt(tick));
		};
		this.teleportDetector = (actor, previous, current, prevDim, currDim) -> {
			if (!Objects.equals(prevDim, currDim)) {
				return true;
			}
			return previous.distanceToSqr(current)
					> AttackSettings.this.teleportDistance * AttackSettings.this.teleportDistance;
		};
		this.targetFilter = AttackSettings::defaultTarget;
		this.hitPositionProvider = (target, part) -> {
			if (part != null) {
				return part.getBoundingBox().getCenter();
			}
			return target.getBoundingBox().getCenter();
		};
		this.hitContextProvider = AttackSettings::defaultHitContext;
		this.hitStopPredicate = (blocked, effective, receipt) -> {
			return blocked || effective;
		};
	}

	public static AttackSettings defaults() {
		return new AttackSettings();
	}

	public DamageInputProvider getDamageInputProvider() {
		return damageInputProvider;
	}

	public void setDamageInputProvider(DamageInputProvider provider) {
		this.damageInputProvider = Objects.requireNonNull(provider, "provider");
	}

	// 快捷设置默认 DamageInput 的全部参数
	public void setDefaultDamage(SharpnessTier sharpness, AttackForm form, Set<ResourceLocation> traits,
			Set<ResourceLocation> weaknessTags, int weaknessThreshold, double affinityBonus) {
		Objects.requireNonNull(sharpness, "sharpness");
		Objects.requireNonNull(form, "form");
		this.defaultSharpness = sharpness;
		this.defaultForm = form;
		this.defaultTraits = Set.copyOf(Objects.requireNonNull(traits, "traits"));
		this.defaultWeaknessTags = Set.copyOf(Objects.requireNonNull(weaknessTags, "weaknessTags"));
		this.defaultWeaknessThreshold = weaknessThreshold;
		this.defaultAffinityBonus = affinityBonus;
	}

	public SharpnessTier getDefaultSharpness() {
		return defaultSharpness;
	}

	public AttackForm getDefaultForm() {
		return defaultForm;
	}

	// 返回默认与追加的修正来源顺序快照
	public List<ModifierSource> getModifierSources() {
		return List.copyOf(modifierSources);
	}

	public void addModifierSource(ModifierSource source) {
		this.modifierSources.add(Objects.requireNonNull(source, "source"));
	}

	public void setModifierSources(List<ModifierSource> sources) {
		Objects.requireNonNull(sources, "sources");
		List<ModifierSource> copy = new ArrayList<>();
		for (ModifierSource source : sources) {
			copy.add(Objects.requireNonNull(source, "source"));
		}
		this.modifierSources = copy;
	}

	// 按注册顺序收集一次命中的全部修正条目
	public List<ModifierEntry> collectModifiers(AttackHitInfo hit) {
		List<ModifierEntry> result = new ArrayList<>();
		for (ModifierSource source : modifierSources) {
			List<ModifierEntry> entries = source.collect(hit);
			if (entries != null) {
				result.addAll(entries);
			}
		}
		return result;
	}

	public SkillLevelProvider getSkillLevelProvider() {
		return skillLevelProvider;
	}

	public void setSkillLevelProvider(SkillLevelProvider provider) {
		this.skillLevelProvider = Objects.requireNonNull(provider, "provider");
	}

	public PartSelectionStrategy getPartSelectionStrategy() {
		return partSelectionStrategy;
	}

	public void setPartSelectionStrategy(PartSelectionStrategy strategy) {
		this.partSelectionStrategy = Objects.requireNonNull(strategy, "strategy");
	}

	public double getPartTieEpsilon() {
		return partTieEpsilon;
	}

	public void setPartTieEpsilon(double epsilon) {
		if (!Double.isFinite(epsilon) || epsilon < 0.0D) {
			throw new IllegalArgumentException("partTieEpsilon must be finite and non-negative");
		}
		this.partTieEpsilon = epsilon;
	}

	public PartHitzoneProvider getHitzoneProvider() {
		return hitzoneProvider;
	}

	public void setHitzoneProvider(PartHitzoneProvider provider) {
		this.hitzoneProvider = Objects.requireNonNull(provider, "provider");
	}

	public HeadPartProvider getHeadPartProvider() {
		return headPartProvider;
	}

	public void setHeadPartProvider(HeadPartProvider provider) {
		this.headPartProvider = Objects.requireNonNull(provider, "provider");
	}

	public AoeCenterProvider getAoeCenterProvider() {
		return aoeCenterProvider;
	}

	public void setAoeCenterProvider(AoeCenterProvider provider) {
		this.aoeCenterProvider = Objects.requireNonNull(provider, "provider");
	}

	public VolumePlacement getVolumePlacement() {
		return volumePlacement;
	}

	public void setVolumePlacement(VolumePlacement placement) {
		this.volumePlacement = Objects.requireNonNull(placement, "placement");
	}

	public TeleportDetector getTeleportDetector() {
		return teleportDetector;
	}

	public void setTeleportDetector(TeleportDetector detector) {
		this.teleportDetector = Objects.requireNonNull(detector, "detector");
	}

	public double getTeleportDistance() {
		return teleportDistance;
	}

	public void setTeleportDistance(double distance) {
		if (!Double.isFinite(distance) || distance <= 0.0D) {
			throw new IllegalArgumentException("teleportDistance must be positive");
		}
		this.teleportDistance = distance;
	}

	public TargetFilter getTargetFilter() {
		return targetFilter;
	}

	public void setTargetFilter(TargetFilter filter) {
		this.targetFilter = Objects.requireNonNull(filter, "filter");
	}

	public HitContextProvider getHitContextProvider() {
		return hitContextProvider;
	}

	public void setHitContextProvider(HitContextProvider provider) {
		this.hitContextProvider = Objects.requireNonNull(provider, "provider");
	}

	public HitPositionProvider getHitPositionProvider() {
		return hitPositionProvider;
	}

	public void setHitPositionProvider(HitPositionProvider provider) {
		this.hitPositionProvider = Objects.requireNonNull(provider, "provider");
	}

	public HitStopPolicy getHitStopPolicy() {
		return hitStopPolicy;
	}

	public void setHitStopPolicy(HitStopPolicy policy) {
		this.hitStopPolicy = Objects.requireNonNull(policy, "policy");
	}

	public HitStopPredicate getHitStopPredicate() {
		return hitStopPredicate;
	}

	public void setHitStopPredicate(HitStopPredicate predicate) {
		this.hitStopPredicate = Objects.requireNonNull(predicate, "predicate");
	}

	// 默认按全部可用结算通道的最高肉质评分
	private static double defaultHitzone(LivingEntity target, BodyPartEntity part, MoveDefinition move,
			int segmentIndex, HitSegment segment) {
		Set<ResourceLocation> tags = new LinkedHashSet<>();
		for (DamageChannelEntry entry : segment.getDamage().getChannelTemplates()) {
			Set<DamageFlag> flags = entry.flags();
			if (flags.contains(DamageFlag.FIXED) || flags.contains(DamageFlag.PERCENT_MAX_HEALTH)
					|| flags.contains(DamageFlag.IGNORE_HITZONE)) {
				continue;
			}
			tags.add(entry.damageTypeTag());
		}
		int best = 0;
		for (ResourceLocation tag : tags) {
			best = Math.max(best, HitzoneApi.getEffective(target, part.getPartId(), tag));
		}
		return best;
	}

	// 默认按部位 id 或标签路径含 head 识别头部
	private static boolean defaultHead(LivingEntity target, BodyPartEntity part) {
		if (part.getPartId().getPath().contains("head")) {
			return true;
		}
		for (ResourceLocation tag : part.getPartTags()) {
			if (tag.getPath().contains("head")) {
				return true;
			}
		}
		return false;
	}

	// 默认排除自身、非存活与旁观实体
	private static boolean defaultTarget(LivingEntity actor, LivingEntity target) {
		if (target == actor || actor.getUUID().equals(target.getUUID())) {
			return false;
		}
		if (!target.isAlive() || target.isRemoved() || target.isSpectator()) {
			return false;
		}
		return true;
	}

	// 默认由攻击者位置指向命中位置构造命中上下文
	private static HitContext defaultHitContext(AttackHitInfo hit, Vec3 hitPosition) {
		Vec3 source = hit.getActor().position();
		double dx = hitPosition.x - source.x;
		double dy = hitPosition.y - source.y;
		double dz = hitPosition.z - source.z;
		double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
		double yaw = Math.toDegrees(Math.atan2(-dx, dz));
		double angle = Math.abs(Mth.wrapDegrees((float) yaw - hit.getActor().getYRot()));
		return new HitContext(hitPosition, source, (float) distance, (float) angle);
	}
}