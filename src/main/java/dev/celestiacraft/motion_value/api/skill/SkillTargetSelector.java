package dev.celestiacraft.motion_value.api.skill;

import dev.celestiacraft.motion_value.api.rule.RuleContext;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

public class SkillTargetSelector {
	public enum Kind {
		SELF,
		SOURCE,
		TARGET,
		RADIUS
	}

	public enum Anchor {
		CASTER,
		SOURCE,
		TARGET
	}

	private final Kind kind;
	private final Anchor anchor;
	private final double radius;
	private final boolean includeCenter;

	private SkillTargetSelector(Kind kind, Anchor anchor, double radius, boolean includeCenter) {
		this.kind = kind;
		this.anchor = anchor;
		this.radius = radius;
		this.includeCenter = includeCenter;
	}

	// 选择效果施放者自身
	public static SkillTargetSelector self() {
		return new SkillTargetSelector(Kind.SELF, Anchor.CASTER, 0.0D, true);
	}

	// 选择触发来源实体，来源非生物时返回空
	public static SkillTargetSelector source() {
		return new SkillTargetSelector(Kind.SOURCE, Anchor.SOURCE, 0.0D, true);
	}

	// 选择触发目标
	public static SkillTargetSelector target() {
		return new SkillTargetSelector(Kind.TARGET, Anchor.TARGET, 0.0D, true);
	}

	// 以施放者为中心按半径选择生物
	public static SkillTargetSelector radius(double radius) {
		return radius(Anchor.CASTER, radius, true);
	}

	// 按指定中心与半径选择生物，包含中心
	public static SkillTargetSelector radius(Anchor anchor, double radius) {
		return radius(anchor, radius, true);
	}

	// 按指定中心、半径与是否包含中心选择生物
	public static SkillTargetSelector radius(Anchor anchor, double radius, boolean includeCenter) {
		Objects.requireNonNull(anchor, "anchor");
		if (!Double.isFinite(radius) || radius < 0.0D) {
			throw new IllegalArgumentException("Skill target radius must be finite and non-negative");
		}
		return new SkillTargetSelector(Kind.RADIUS, anchor, radius, includeCenter);
	}

	public Kind getKind() {
		return kind;
	}

	public Anchor getAnchor() {
		return anchor;
	}

	public double getRadius() {
		return radius;
	}

	public boolean isIncludeCenter() {
		return includeCenter;
	}

	// 按选择器规则返回候选生物并应用调用方谓词
	public List<LivingEntity> select(RuleContext context, Predicate<LivingEntity> filter) {
		Objects.requireNonNull(context, "context");
		Objects.requireNonNull(filter, "filter");
		requireServerSide(context);
		if (kind == Kind.SELF) {
			return selectSingle(context.getCaster(), filter);
		}
		if (kind == Kind.SOURCE) {
			Entity source = context.getSource();
			if (source instanceof LivingEntity living) {
				return selectSingle(living, filter);
			}
			return List.of();
		}
		if (kind == Kind.TARGET) {
			return selectSingle(context.getTarget(), filter);
		}
		return selectRadius(context, filter);
	}

	private static void requireServerSide(RuleContext context) {
		requireServerEntity(context.getCaster());
		requireServerEntity(context.getSource());
		requireServerEntity(context.getTarget());
	}

	private static void requireServerEntity(Entity entity) {
		if (entity != null && entity.level() != null && entity.level().isClientSide()) {
			throw new IllegalStateException("Skill target selection requires the server side");
		}
	}

	private static List<LivingEntity> selectSingle(LivingEntity entity, Predicate<LivingEntity> filter) {
		if (entity == null || entity.level() == null) {
			return List.of();
		}
		if (entity.level().isClientSide()) {
			throw new IllegalStateException("Skill target selection requires the server side");
		}
		if (!filter.test(entity)) {
			return List.of();
		}
		return List.of(entity);
	}

	private LivingEntity resolveAnchor(RuleContext context) {
		if (anchor == Anchor.SOURCE) {
			Entity source = context.getSource();
			if (source instanceof LivingEntity living) {
				return living;
			}
			return null;
		}
		if (anchor == Anchor.TARGET) {
			return context.getTarget();
		}
		return context.getCaster();
	}

	private List<LivingEntity> selectRadius(RuleContext context, Predicate<LivingEntity> filter) {
		LivingEntity center = resolveAnchor(context);
		if (center == null || center.level() == null) {
			return List.of();
		}
		if (!(center.level() instanceof ServerLevel serverLevel)) {
			throw new IllegalStateException("Skill radius selection requires a server level");
		}
		double radiusSquared = radius * radius;
		AABB area = center.getBoundingBox().inflate(radius);
		List<LivingEntity> candidates = serverLevel.getEntitiesOfClass(LivingEntity.class, area,
				(entity) -> {
					return entity.distanceToSqr(center) <= radiusSquared;
				});
		List<LivingEntity> result = new ArrayList<>();
		if (includeCenter && filter.test(center)) {
			result.add(center);
		}
		for (LivingEntity candidate : candidates) {
			if (candidate == center) {
				continue;
			}
			if (filter.test(candidate)) {
				result.add(candidate);
			}
		}
		result.sort((left, right) -> {
			int distance = Double.compare(left.distanceToSqr(center), right.distanceToSqr(center));
			if (distance != 0) {
				return distance;
			}
			return Integer.compare(left.getId(), right.getId());
		});
		return List.copyOf(result);
	}
}