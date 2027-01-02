package dev.celestiacraft.motion_value.common.attack;

import dev.celestiacraft.motion_value.api.attack.AoePartSelector;
import dev.celestiacraft.motion_value.api.attack.AttackContext;
import dev.celestiacraft.motion_value.api.attack.AttackDamage;
import dev.celestiacraft.motion_value.api.attack.AttackHitInfo;
import dev.celestiacraft.motion_value.api.attack.AttackSegmentHandle;
import dev.celestiacraft.motion_value.api.attack.AttackSegmentRuntime;
import dev.celestiacraft.motion_value.api.attack.AttackSettings;
import dev.celestiacraft.motion_value.api.attack.DamageInput;
import dev.celestiacraft.motion_value.api.attack.HitKeyframe;
import dev.celestiacraft.motion_value.api.attack.HitPart;
import dev.celestiacraft.motion_value.api.attack.SharpnessTier;
import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.move.HitSegment;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.reaction.ReactionApi;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import dev.celestiacraft.motion_value.api.rule.TriggerRegistry;
import lombok.Getter;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.api.damage.AttackForm;
import top.matcha.somatics.api.damage.HitContext;
import top.matcha.somatics.api.damage.HitReceipt;
import top.matcha.somatics.api.parts.PartQueryApi;
import top.matcha.somatics.common.parts.BodyPartEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public class IndirectDispatcher {
	private static final double EPSILON = 1.0E-9D;

	private IndirectDispatcher() {
	}

	// 沿球形扫掠路径探测最近可命中实体, 不检测方块
	@Nullable
	public static Contact trace(IndirectSource source, Vec3 start, Vec3 end, double radius) {
		if (!usable(source)) {
			return null;
		}
		requireVector(start, "start");
		requireVector(end, "end");
		requireRadius(radius);
		LivingEntity actor = source.getActor();
		AttackSettings current = AttackDispatcher.getSettings();
		AABB bounds = sweepBounds(start, end, radius);
		List<LivingEntity> targets = AttackDispatcher.findTargets(actor, bounds, source.getLevel().getGameTime(), current);
		Contact best = null;
		double bestT = Double.POSITIVE_INFINITY;
		for (LivingEntity target : targets) {
			ScoredContact found = nearestContact(target, start, end, radius);
			if (found == null) {
				continue;
			}
			if (found.t < bestT) {
				bestT = found.t;
				best = new Contact(target, found.part, start, start.add(end.subtract(start).scale(found.t)));
			}
		}
		return best;
	}

	// 结算单次投射物碰撞, 使用独立段运行时与独立令牌
	public static void impact(IndirectSource source, int segmentIndex, Contact contact) {
		if (!usable(source) || contact == null) {
			return;
		}
		LivingEntity actor = source.getActor();
		LivingEntity target = contact.getTarget();
		if (target == null || !target.isAlive() || target.isRemoved() || target.level() != source.getLevel()) {
			return;
		}
		if (actor.getUUID().equals(target.getUUID())) {
			return;
		}
		MoveDefinition move = source.getMove();
		if (move == null) {
			return;
		}
		segment(move, segmentIndex);
		AttackSettings current = AttackDispatcher.getSettings();
		if (!AttackDispatcher.acceptsHost(actor, target, current)) {
			return;
		}
		AttackSegmentRuntime runtime = new AttackSegmentRuntime(actor.getUUID(), move.getId());
		AttackSegmentHandle handle = runtime.beginNextSegment(segmentIndex);
		try {
			settle(source, runtime, handle, move, segmentIndex, target, contact.getHitPart(), contact.origin, contact.getPosition(),
					AttackForm.PROJECTILE, current);
		} finally {
			runtime.endSegment(handle);
		}
	}

	// 对球形范围内每个宿主结算一次, 每次调用独立分段
	public static void area(IndirectSource source, int segmentIndex, Vec3 center, double radius) {
		if (!usable(source) || center == null) {
			return;
		}
		requireVector(center, "center");
		requireRadius(radius);
		LivingEntity actor = source.getActor();
		MoveDefinition move = source.getMove();
		if (move == null) {
			return;
		}
		HitSegment segment = segment(move, segmentIndex);
		AttackSettings current = AttackDispatcher.getSettings();
		AABB bounds = sweepBounds(center, center, radius);
		double radiusSquared = radius * radius;
		AttackSegmentRuntime runtime = new AttackSegmentRuntime(actor.getUUID(), move.getId());
		AttackSegmentHandle handle = runtime.beginNextSegment(segmentIndex);
		try {
			List<LivingEntity> targets = AttackDispatcher.findTargets(actor, bounds, source.getLevel().getGameTime(), current);
			for (LivingEntity target : targets) {
				if (!runtime.isActive(handle) || !source.isValid()) {
					break;
				}
				RemainingTarget chosen = chooseAreaTarget(actor, target, move, segmentIndex, segment, center,
						radiusSquared, bounds, current);
				if (chosen == null) {
					continue;
				}
				settle(source, runtime, handle, move, segmentIndex, target, chosen.part, center, chosen.position,
						AttackForm.AREA, current);
			}
		} finally {
			runtime.endSegment(handle);
		}
	}

	// 校验来源与发起者处于同一服务端世界
	private static boolean usable(@Nullable IndirectSource source) {
		if (source == null || !source.isValid() || source.getActor() == null || source.getLevel() == null) {
			return false;
		}
		LivingEntity actor = source.getActor();
		if (!actor.isAlive() || actor.isRemoved()) {
			return false;
		}
		return actor.level() == source.getLevel();
	}

	// 将间接来源攻击形态固定并保留弱点与特性参数
	static DamageInput indirectInput(DamageInput original, AttackForm form) {
		Objects.requireNonNull(original, "original");
		Objects.requireNonNull(form, "form");
		return new DamageInput(SharpnessTier.NONE, form, original.getTraits(), original.getWeaknessTags(),
				original.getThreshold(), original.getAffinityBonus());
	}

	// 结算单个目标并写入段记录, 不触发近战反震与斩味消耗
	private static void settle(IndirectSource source, AttackSegmentRuntime runtime, AttackSegmentHandle handle,
			MoveDefinition move, int segmentIndex, LivingEntity target, @Nullable BodyPartEntity hitPart,
			Vec3 origin, Vec3 hitPosition, AttackForm form, AttackSettings current) {
		LivingEntity actor = source.getActor();
		UUID targetId = target.getUUID();
		if (!source.isValid() || !target.isAlive() || target.level() != source.getLevel()
				|| runtime.isTargetBlocked(handle, targetId) || runtime.isTargetResolved(handle, targetId)) {
			return;
		}
		HitSegment segment = move.getSegments().get(segmentIndex);
		RuleValues values = source.getValues();
		if (values == null) {
			values = RuleValues.EMPTY;
		}
		int tick = (int) Math.min(Integer.MAX_VALUE, source.getLevel().getGameTime());
		AttackHitInfo info = new AttackHitInfo(actor, target, move, segmentIndex, segment, tick, values, hitPart, origin);
		HitContext hitContext = current.getHitContextProvider().create(info, hitPosition);
		AttackContext attack = new AttackContext(move.getId(), handle, target, hitPart, hitContext, source.getOwnerId());
		RuleContext ruleContext = new RuleContext(actor, actor, target, attack,
				current.getSkillLevelProvider().getSkillLevel(info), values);
		DamageInput base = Objects.requireNonNull(current.getDamageInputProvider().provide(info), "damageInput");
		DamageInput input = indirectInput(base, form);
		List<ModifierEntry> modifiers = current.collectModifiers(info);
		boolean[] blockedFlag = {false};
		Runnable onBlocked = () -> {
			if (!runtime.isActive(handle)) {
				return;
			}
			blockedFlag[0] = true;
			AttackSettlement.markBlocked(runtime, handle, targetId);
		};
		Supplier<TriggerRegistry.Reaction> reaction = ReactionApi.pending(ruleContext, move, () -> {
			return runtime.isActive(handle) && source.isValid() && target.isAlive() && target.level() == source.getLevel();
		});
		if (!runtime.isActive(handle)) {
			return;
		}
		Optional<HitReceipt> receipt = AttackDamage.resolve(ruleContext, move, input, modifiers, reaction, onBlocked);
		AttackSettlement.classify(runtime, handle, targetId, blockedFlag[0], receipt);
	}

	// 为范围伤害的单个宿主选取唯一命中部位与位置
	@Nullable
	private static RemainingTarget chooseAreaTarget(LivingEntity actor, LivingEntity target, MoveDefinition move,
			int segmentIndex, HitSegment segment, Vec3 center, double radiusSquared, AABB bounds,
			AttackSettings current) {
		List<BodyPartEntity> parts = PartQueryApi.getParts(target);
		if (parts.isEmpty()) {
			if (distanceSq(center, target.getBoundingBox()) > radiusSquared) {
				return null;
			}
			Vec3 position = current.getHitPositionProvider().position(target, null);
			return new RemainingTarget(null, position);
		}
		List<HitPart> candidates = new ArrayList<>();
		for (BodyPartEntity part : parts) {
			if (!part.isPickable()) {
				continue;
			}
			AABB box = part.getBoundingBox();
			if (distanceSq(center, box) > radiusSquared) {
				continue;
			}
			double score = current.getHitzoneProvider().score(target, part, move, segmentIndex, segment);
			boolean head = current.getHeadPartProvider().isHead(target, part);
			candidates.add(new HitPart(part.getPartId(), part.getBoxIndex(), part.getFlatIndex(), box, head, score, part));
		}
		if (candidates.isEmpty()) {
			return null;
		}
		Vec3 selectionCenter = current.getAoeCenterProvider().center(actor, target, move, segmentIndex, bounds);
		Optional<HitPart> selected = AoePartSelector.select(candidates, current.getPartSelectionStrategy(),
				selectionCenter, current.getPartTieEpsilon());
		if (selected.isEmpty() || selected.get().getPartEntity() == null) {
			return null;
		}
		BodyPartEntity hitPart = selected.get().getPartEntity();
		Vec3 position = current.getHitPositionProvider().position(target, hitPart);
		return new RemainingTarget(hitPart, position);
	}

	// 计算宿主最近命中部位与命中路径参数
	@Nullable
	private static ScoredContact nearestContact(LivingEntity target, Vec3 start, Vec3 end, double radius) {
		List<BodyPartEntity> parts = PartQueryApi.getParts(target);
		if (!parts.isEmpty()) {
			double bestT = Double.POSITIVE_INFINITY;
			BodyPartEntity bestPart = null;
			for (BodyPartEntity part : parts) {
				if (!part.isPickable()) {
					continue;
				}
				double t = sweepSphereBox(start, end, radius, part.getBoundingBox());
				if (!Double.isNaN(t) && t < bestT) {
					bestT = t;
					bestPart = part;
				}
			}
			if (bestPart == null) {
				return null;
			}
			return new ScoredContact(bestPart, bestT);
		}
		double t = sweepSphereBox(start, end, radius, target.getBoundingBox());
		if (Double.isNaN(t)) {
			return null;
		}
		return new ScoredContact(null, t);
	}

	// 计算真实球形扫掠首次接触轴对齐盒子的路径参数
	static double sweepSphereBox(Vec3 start, Vec3 end, double radius, AABB box) {
		Objects.requireNonNull(start, "start");
		Objects.requireNonNull(end, "end");
		Objects.requireNonNull(box, "box");
		if (!Double.isFinite(radius) || radius < 0.0D) {
			throw new IllegalArgumentException("radius must be finite and non-negative");
		}
		double radiusSquared = radius * radius;
		if (distanceSq(start, box) <= radiusSquared) {
			return 0.0D;
		}
		Vec3 delta = end.subtract(start);
		if (delta.lengthSqr() <= 1.0E-12D) {
			return Double.NaN;
		}
		if (!boxesOverlap(sweepBounds(start, end, radius), box)) {
			return Double.NaN;
		}
		double nearest = minimumDistanceT(start, delta, box);
		double minimum = distanceSq(start.add(delta.scale(nearest)), box);
		if (minimum > radiusSquared + EPSILON) {
			return Double.NaN;
		}
		double low = 0.0D;
		double high = nearest;
		for (int index = 0; index < 48; index++) {
			double middle = (low + high) * 0.5D;
			if (distanceSq(start.add(delta.scale(middle)), box) <= radiusSquared) {
				high = middle;
			} else {
				low = middle;
			}
		}
		return high;
	}

	// 用凸性搜索线段上到盒子距离平方最小的参数
	private static double minimumDistanceT(Vec3 start, Vec3 delta, AABB box) {
		double left = 0.0D;
		double right = 1.0D;
		for (int index = 0; index < 64; index++) {
			double third = (right - left) / 3.0D;
			double first = left + third;
			double second = right - third;
			double firstDistance = distanceSq(start.add(delta.scale(first)), box);
			double secondDistance = distanceSq(start.add(delta.scale(second)), box);
			if (firstDistance <= secondDistance) {
				right = second;
			} else {
				left = first;
			}
		}
		return (left + right) * 0.5D;
	}

	// 计算点到轴对齐盒子的最短距离平方
	static double distanceSq(Vec3 point, AABB box) {
		double dx = Math.max(Math.max(box.minX - point.x, point.x - box.maxX), 0.0D);
		double dy = Math.max(Math.max(box.minY - point.y, point.y - box.maxY), 0.0D);
		double dz = Math.max(Math.max(box.minZ - point.z, point.z - box.maxZ), 0.0D);
		return dx * dx + dy * dy + dz * dz;
	}

	// 返回包围球形扫掠路径的轴对齐盒
	private static AABB sweepBounds(Vec3 start, Vec3 end, double radius) {
		double minX = Math.min(start.x, end.x) - radius;
		double minY = Math.min(start.y, end.y) - radius;
		double minZ = Math.min(start.z, end.z) - radius;
		double maxX = Math.max(start.x, end.x) + radius;
		double maxY = Math.max(start.y, end.y) + radius;
		double maxZ = Math.max(start.z, end.z) + radius;
		return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
	}

	// 判断两个轴对齐盒是否相交
	private static boolean boxesOverlap(AABB first, AABB second) {
		return first.minX <= second.maxX && first.maxX >= second.minX
				&& first.minY <= second.maxY && first.maxY >= second.minY
				&& first.minZ <= second.maxZ && first.maxZ >= second.minZ;
	}

	// 校验向量各分量有限
	private static void requireVector(Vec3 value, String name) {
		if (value == null || !Double.isFinite(value.x) || !Double.isFinite(value.y) || !Double.isFinite(value.z)) {
			throw new IllegalArgumentException("Vector must be finite: " + name);
		}
	}

	// 校验半径有限且非负
	private static void requireRadius(double radius) {
		if (!Double.isFinite(radius) || radius < 0.0D) {
			throw new IllegalArgumentException("radius must be finite and non-negative");
		}
	}

	// 取得并校验指定段下标
	private static HitSegment segment(MoveDefinition move, int segmentIndex) {
		if (segmentIndex < 0 || segmentIndex >= move.getSegments().size()) {
			throw new IllegalArgumentException("Invalid segment index: " + segmentIndex);
		}
		return move.getSegments().get(segmentIndex);
	}

	public static class Contact {
		private final Vec3 origin;
		@Getter
		private final LivingEntity target;
		@Getter
		private final @Nullable BodyPartEntity hitPart;
		@Getter
		private final Vec3 position;

		// 保存单次碰撞的目标, 部位与命中位置
		private Contact(LivingEntity target, @Nullable BodyPartEntity hitPart, Vec3 origin, Vec3 position) {
			this.origin = origin;
			this.target = target;
			this.hitPart = hitPart;
			this.position = position;
		}
	}

	private static class ScoredContact {
		private final @Nullable BodyPartEntity part;
		private final double t;

		// 保存宿主最近命中部位与路径参数
		private ScoredContact(@Nullable BodyPartEntity part, double t) {
			this.part = part;
			this.t = t;
		}
	}

	private static class RemainingTarget {
		private final @Nullable BodyPartEntity part;
		private final Vec3 position;

		// 保存范围伤害选出的部位与命中位置
		private RemainingTarget(@Nullable BodyPartEntity part, Vec3 position) {
			this.part = part;
			this.position = position;
		}
	}
}