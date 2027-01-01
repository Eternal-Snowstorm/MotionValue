package dev.celestiacraft.motion_value.common.attack;

import dev.celestiacraft.motion_value.api.attack.AoePartSelector;
import dev.celestiacraft.motion_value.api.attack.AttackContext;
import dev.celestiacraft.motion_value.api.attack.AttackDamage;
import dev.celestiacraft.motion_value.api.attack.AttackHitInfo;
import dev.celestiacraft.motion_value.api.attack.AttackSegmentHandle;
import dev.celestiacraft.motion_value.api.attack.AttackSegmentRuntime;
import dev.celestiacraft.motion_value.api.attack.AttackSettings;
import dev.celestiacraft.motion_value.api.attack.DamageInput;
import dev.celestiacraft.motion_value.api.attack.DeflectionControl;
import dev.celestiacraft.motion_value.api.attack.HitPart;
import dev.celestiacraft.motion_value.api.attack.HitVolume;
import dev.celestiacraft.motion_value.api.attack.SharpnessTier;
import dev.celestiacraft.motion_value.api.attack.SweptVolume;
import dev.celestiacraft.motion_value.api.attack.WorldVolume;
import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.move.HitSegment;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.reaction.ReactionApi;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import dev.celestiacraft.motion_value.api.rule.TriggerRegistry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.api.damage.HitContext;
import top.matcha.somatics.api.damage.HitReceipt;
import top.matcha.somatics.api.parts.PartQueryApi;
import top.matcha.somatics.common.parts.BodyPartEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Supplier;

public class AttackDispatcher {
	private static final Map<AttackSegmentRuntime, AttackRuntimeState> STATES = new WeakHashMap<>();
	private static final Map<EntityCacheKey, CachedEntities> ENTITY_CACHE = new HashMap<>();
	private static final Map<HitSegment, List<HitVolume>> PARSED_VOLUMES = new WeakHashMap<>();
	private static volatile AttackSettings settings = AttackSettings.defaults();

	private AttackDispatcher() {
	}

	public static void configure(AttackSettings value) {
		settings = Objects.requireNonNull(value, "settings");
	}

	public static void reset() {
		settings = AttackSettings.defaults();
	}

	public static AttackSettings getSettings() {
		return settings;
	}

	// 清空全部候选实体缓存
	public static void clearEntityCache() {
		synchronized (ENTITY_CACHE) {
			ENTITY_CACHE.clear();
		}
	}

	// 仅清空指定世界的候选实体缓存
	public static void clearEntityCacheFor(Level level) {
		Objects.requireNonNull(level, "level");
		synchronized (ENTITY_CACHE) {
			Iterator<Map.Entry<EntityCacheKey, CachedEntities>> iterator = ENTITY_CACHE.entrySet().iterator();
			while (iterator.hasNext()) {
				Map.Entry<EntityCacheKey, CachedEntities> entry = iterator.next();
				if (entry.getKey().level == level) {
					iterator.remove();
				}
			}
		}
	}

	// 推进一次动作逻辑 tick, 返回本次触发的命中停顿 tick
	public static int tick(LivingEntity actor, MoveDefinition move, AttackSegmentRuntime runtime, int tick,
			RuleValues values) {
		Objects.requireNonNull(actor, "actor");
		Objects.requireNonNull(move, "move");
		Objects.requireNonNull(runtime, "runtime");
		Objects.requireNonNull(values, "values");
		if (tick < 0) {
			throw new IllegalArgumentException("Action tick must be non-negative");
		}
		if (actor.level() == null || actor.level().isClientSide) {
			throw new IllegalStateException("Attack dispatch must run on the logical server");
		}
		if (!runtime.getAttackerId().equals(actor.getUUID())) {
			throw new IllegalArgumentException("Attack runtime belongs to another attacker");
		}
		if (!actor.isAlive() || actor.isRemoved()) {
			end(runtime);
			return 0;
		}
		AttackSettings current = settings;
		AttackRuntimeState state = stateFor(runtime, move);
		state.setLastLevel(actor.level());
		if (!state.acceptTick(tick)) {
			return 0;
		}
		List<SegmentPlan> plans = state.plan(move, tick);
		if (plans.isEmpty()) {
			state.clearPrevious();
			return 0;
		}
		long gameTime = actor.level().getGameTime();
		int hitStop = 0;
		for (SegmentPlan plan : plans) {
			if (!isCurrentState(runtime, state)) {
				break;
			}
			AttackSegmentHandle handle;
			if (plan.isNewSegment()) {
				handle = state.startSegment(plan.getSegmentIndex());
			} else {
				handle = state.getActiveHandle();
				if (handle == null || !runtime.isActive(handle)) {
					break;
				}
			}
			HitSegment segment = move.getSegments().get(plan.getSegmentIndex());
			int pause = evaluate(actor, move, runtime, state, handle, plan.getSegmentIndex(), segment, tick,
					values, current, gameTime);
			hitStop = current.getHitStopPolicy().combine(hitStop, pause);
			if (!isCurrentState(runtime, state) || !runtime.isActive(handle)) {
				break;
			}
		}
		return hitStop;
	}

	// 结束动作并清理运行时状态与当前活动段
	public static void end(AttackSegmentRuntime runtime) {
		Objects.requireNonNull(runtime, "runtime");
		AttackRuntimeState state;
		synchronized (STATES) {
			state = STATES.remove(runtime);
		}
		if (state != null) {
			if (state.getActiveHandle() != null) {
				runtime.endSegment(state.getActiveHandle());
			}
			Level level = state.getLastLevel();
			if (level != null) {
				clearEntityCacheFor(level);
			}
		}
	}

	private static boolean isCurrentState(AttackSegmentRuntime runtime, AttackRuntimeState state) {
		synchronized (STATES) {
			return STATES.get(runtime) == state;
		}
	}

	private static AttackRuntimeState stateFor(AttackSegmentRuntime runtime, MoveDefinition move) {
		synchronized (STATES) {
			AttackRuntimeState state = STATES.get(runtime);
			if (state == null) {
				state = new AttackRuntimeState(runtime, move.getId());
				STATES.put(runtime, state);
				return state;
			}
			if (!state.getMoveId().equals(move.getId())) {
				throw new IllegalArgumentException("Attack runtime is bound to another move");
			}
			return state;
		}
	}

	private static int evaluate(LivingEntity actor, MoveDefinition move, AttackSegmentRuntime runtime,
			AttackRuntimeState state, AttackSegmentHandle handle, int segmentIndex, HitSegment segment, int tick,
			RuleValues values, AttackSettings current, long gameTime) {
		List<HitVolume> volumes = parsedVolumes(segment);
		List<WorldVolume> currentVolumes = new ArrayList<>(volumes.size());
		for (HitVolume volume : volumes) {
			Vec3 origin = current.getVolumePlacement().worldOrigin(actor, volume, tick);
			currentVolumes.add(volume.worldAt(origin));
		}
		Vec3 anchor = actor.position();
		ResourceKey<Level> dimension = actor.level().dimension();
		List<WorldVolume> previous = state.getPreviousVolumes();
		if (previous != null) {
			boolean discard = previous.size() != currentVolumes.size();
			if (!discard) {
				discard = current.getTeleportDetector().isDiscontinuous(actor, state.getPreviousAnchor(), anchor,
						state.getPreviousDimension(), dimension);
			}
			if (!discard) {
				for (int index = 0; index < previous.size(); index++) {
					if (previous.get(index).getType() != currentVolumes.get(index).getType()) {
						discard = true;
						break;
					}
				}
			}
			if (discard) {
				previous = null;
				state.clearPrevious();
			}
		}
		List<SweptVolume> sweeps = new ArrayList<>(currentVolumes.size());
		for (int index = 0; index < currentVolumes.size(); index++) {
			WorldVolume ended = currentVolumes.get(index);
			if (previous == null) {
				sweeps.add(SweptVolume.of(ended));
			} else {
				sweeps.add(SweptVolume.of(previous.get(index), ended));
			}
		}
		if (sweeps.isEmpty()) {
			state.commitPose(anchor, dimension, currentVolumes);
			return 0;
		}
		AABB bounds = sweeps.get(0).boundingBox();
		for (int index = 1; index < sweeps.size(); index++) {
			bounds = bounds.minmax(sweeps.get(index).boundingBox());
		}
		List<LivingEntity> targets = findTargets(actor, bounds, gameTime, current);
		int hitStop = 0;
		for (LivingEntity target : targets) {
			if (!isCurrentState(runtime, state) || !runtime.isActive(handle)) {
				return hitStop;
			}
			UUID targetId = target.getUUID();
			if (runtime.isTargetBlocked(handle, targetId) || runtime.isTargetResolved(handle, targetId)) {
				continue;
			}
			List<BodyPartEntity> parts = PartQueryApi.getParts(target);
			BodyPartEntity hitPart;
			Vec3 hitPosition;
			if (!parts.isEmpty()) {
				HitPart selected = choosePart(actor, target, move, segmentIndex, segment, bounds, sweeps, parts, current);
				if (selected == null || selected.getPartEntity() == null) {
					continue;
				}
				hitPart = selected.getPartEntity();
				hitPosition = current.getHitPositionProvider().position(target, hitPart);
			} else {
				if (!intersectsAny(sweeps, target.getBoundingBox())) {
					continue;
				}
				hitPart = null;
				hitPosition = current.getHitPositionProvider().position(target, null);
			}
			AttackHitInfo info = new AttackHitInfo(actor, target, move, segmentIndex, segment, tick, values, hitPart);
			HitContext hitContext = current.getHitContextProvider().create(info, hitPosition);
			AttackContext attack = new AttackContext(move.getId(), handle, target, hitPart, hitContext);
			RuleContext ruleContext = new RuleContext(actor, actor, target, attack,
					current.getSkillLevelProvider().getSkillLevel(info), values);
			DamageInput input = Objects.requireNonNull(current.getDamageInputProvider().provide(info), "damageInput");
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
				return isCurrentState(runtime, state) && runtime.isActive(handle);
			});
			if (!isCurrentState(runtime, state) || !runtime.isActive(handle)) {
				return hitStop;
			}
			Optional<HitReceipt> receipt = AttackDamage.resolve(ruleContext, move, input, modifiers, reaction, onBlocked);
			boolean sharpnessEnabled = segment.getDamage().usesSharpness() && input.getSharpness() != SharpnessTier.NONE;
			DeflectionControl.handleReceipt(actor, target, move, sharpnessEnabled, receipt.orElse(null), attack.getDamage());
			if (!isCurrentState(runtime, state) || !runtime.isActive(handle)) {
				return hitStop;
			}
			AttackSettlement.Classification classification = AttackSettlement.classify(runtime, handle, targetId,
					blockedFlag[0], receipt);
			boolean effective = receipt.isPresent() && AttackSettlement.isEffective(receipt.get());
			if (current.getHitStopPredicate().shouldPause(
					classification == AttackSettlement.Classification.BLOCKED, effective, receipt.isPresent())) {
				int stop = Math.max(0, segment.getHitStop());
				hitStop = current.getHitStopPolicy().combine(hitStop, stop);
			}
		}
		if (isCurrentState(runtime, state) && runtime.isActive(handle)) {
			state.commitPose(anchor, dimension, currentVolumes);
		}
		return hitStop;
	}

	private static HitPart choosePart(LivingEntity actor, LivingEntity target, MoveDefinition move, int segmentIndex,
			HitSegment segment, AABB bounds, List<SweptVolume> sweeps, List<BodyPartEntity> parts,
			AttackSettings current) {
		List<HitPart> candidates = new ArrayList<>();
		for (BodyPartEntity part : parts) {
			if (!part.isPickable()) {
				continue;
			}
			AABB box = part.getBoundingBox();
			if (!intersectsAny(sweeps, box)) {
				continue;
			}
			double score = current.getHitzoneProvider().score(target, part, move, segmentIndex, segment);
			boolean head = current.getHeadPartProvider().isHead(target, part);
			candidates.add(new HitPart(part.getPartId(), part.getBoxIndex(), part.getFlatIndex(), box, head, score, part));
		}
		if (candidates.isEmpty()) {
			return null;
		}
		Vec3 center = current.getAoeCenterProvider().center(actor, target, move, segmentIndex, bounds);
		Optional<HitPart> chosen = AoePartSelector.select(candidates, current.getPartSelectionStrategy(), center,
				current.getPartTieEpsilon());
		if (chosen.isEmpty()) {
			return null;
		}
		return chosen.get();
	}

	private static List<LivingEntity> findTargets(LivingEntity actor, AABB bounds, long gameTime,
			AttackSettings current) {
		Level level = actor.level();
		List<LivingEntity> result = new ArrayList<>();
		synchronized (ENTITY_CACHE) {
			Iterator<Map.Entry<EntityCacheKey, CachedEntities>> iterator = ENTITY_CACHE.entrySet().iterator();
			while (iterator.hasNext()) {
				Map.Entry<EntityCacheKey, CachedEntities> entry = iterator.next();
				EntityCacheKey key = entry.getKey();
				if (key.gameTime != gameTime || key.level != level) {
					iterator.remove();
				}
			}
			EntityCacheKey key = new EntityCacheKey(level, actor.getId(), gameTime);
			CachedEntities cached = ENTITY_CACHE.get(key);
			if (cached == null) {
				List<Entity> found = level.getEntities(actor, bounds, AttackDispatcher::isAttackCandidate);
				cached = new CachedEntities(bounds, new ArrayList<>(found));
				ENTITY_CACHE.put(key, cached);
			} else if (!covers(cached.covered, bounds)) {
				AABB union = cached.covered.minmax(bounds);
				List<Entity> found = level.getEntities(actor, union, AttackDispatcher::isAttackCandidate);
				cached.covered = union;
				cached.entities = new ArrayList<>(found);
			}
			Map<Integer, LivingEntity> hosts = new LinkedHashMap<>();
			List<Integer> directIds = new ArrayList<>();
			List<Integer> partParentIds = new ArrayList<>();
			for (Entity entity : cached.entities) {
				LivingEntity host = resolveHost(entity);
				if (host == null || !acceptsHost(actor, host, current)) {
					continue;
				}
				hosts.putIfAbsent(host.getId(), host);
				if (entity instanceof PartEntity<?>) {
					partParentIds.add(host.getId());
				} else {
					directIds.add(host.getId());
				}
			}
			for (Integer id : AttackHostCandidates.merge(directIds, partParentIds)) {
				LivingEntity host = hosts.get(id);
				if (host != null) {
					result.add(host);
				}
			}
		}
		return result;
	}

	// Forge 同一次查询纳入活体宿主与多部位实体
	private static boolean isAttackCandidate(Entity entity) {
		return entity instanceof LivingEntity || entity instanceof PartEntity;
	}

	// 多部位实体按宿主归并, 宿主未重叠也能通过部位命中
	@Nullable
	private static LivingEntity resolveHost(Entity entity) {
		if (entity instanceof LivingEntity living) {
			return living;
		}
		if (entity instanceof PartEntity<?> part) {
			Entity parent = part.getParent();
			if (parent instanceof LivingEntity living) {
				return living;
			}
		}
		return null;
	}

	private static boolean acceptsHost(LivingEntity actor, LivingEntity host, AttackSettings current) {
		if (host == actor || actor.getUUID().equals(host.getUUID())) {
			return false;
		}
		if (!host.isAlive() || host.isRemoved()) {
			return false;
		}
		return current.getTargetFilter().accept(actor, host);
	}

	private static List<HitVolume> parsedVolumes(HitSegment segment) {
		synchronized (PARSED_VOLUMES) {
			List<HitVolume> cached = PARSED_VOLUMES.get(segment);
			if (cached == null) {
				cached = HitVolume.parseAll(segment.getVolumes());
				PARSED_VOLUMES.put(segment, cached);
			}
			return cached;
		}
	}

	private static boolean intersectsAny(List<SweptVolume> sweeps, AABB box) {
		for (SweptVolume sweep : sweeps) {
			if (sweep.intersects(box)) {
				return true;
			}
		}
		return false;
	}

	private static boolean covers(AABB outer, AABB inner) {
		return outer.minX <= inner.minX && outer.minY <= inner.minY && outer.minZ <= inner.minZ
				&& outer.maxX >= inner.maxX && outer.maxY >= inner.maxY && outer.maxZ >= inner.maxZ;
	}

	private static class EntityCacheKey {
		private final Level level;
		private final int actorId;
		private final long gameTime;

		private EntityCacheKey(Level level, int actorId, long gameTime) {
			this.level = level;
			this.actorId = actorId;
			this.gameTime = gameTime;
		}

		@Override
		public boolean equals(Object other) {
			if (this == other) {
				return true;
			}
			if (!(other instanceof EntityCacheKey key)) {
				return false;
			}
			return level == key.level && actorId == key.actorId && gameTime == key.gameTime;
		}

		@Override
		public int hashCode() {
			int result = System.identityHashCode(level);
			result = 31 * result + actorId;
			result = 31 * result + Long.hashCode(gameTime);
			return result;
		}
	}

	private static class CachedEntities {
		private AABB covered;
		private List<Entity> entities;

		private CachedEntities(AABB covered, List<Entity> entities) {
			this.covered = covered;
			this.entities = entities;
		}
	}
}