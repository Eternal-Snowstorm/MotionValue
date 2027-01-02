package dev.celestiacraft.motion_value.common.attack;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.common.network.WorldSourceNetwork;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class WorldSources {
	public static final int MAX_SOURCES_PER_LEVEL = 1024;
	public static final int MAX_SOURCES_TOTAL = 4096;
	public static final double TRACKING_RANGE = 64.0D;
	private static final double TRACKING_RANGE_SQUARED = TRACKING_RANGE * TRACKING_RANGE;
	private static final Object LOCK = new Object();
	private static final Map<Object, WorldBucket> BUCKETS = new LinkedHashMap<>();
	private static final Map<UUID, PlayerView> PLAYERS = new LinkedHashMap<>();
	private static long nextId = 1L;

	private WorldSources() {
	}

	// 推进一 tick 并返回下一位置或销毁
	@FunctionalInterface
	public interface Step {
		@Nullable
		Vec3 advance(int age, Vec3 position);
	}

	// 隔离来源有效性与元数据的绑定
	interface Binding {
		boolean isValid(Object worldKey);

		int actorEntityId();

		UUID actorId();

		@Nullable
		UUID ownerId();
	}

	// 保存单个世界的来源桶与 tick 边界
	static class WorldBucket {
		private final Map<Long, TrackedSource> entries = new LinkedHashMap<>();
		private long tickEpoch;
		private boolean ticking;
	}

	// 保存单个玩家已同步的来源 id
	static class PlayerView {
		private final ResourceKey<Level> dimension;
		private final Set<Long> known = new LinkedHashSet<>();

		// 绑定玩家当前维度与已同步集合
		private PlayerView(ResourceKey<Level> dimension) {
			this.dimension = dimension;
		}
	}

	// 持有来源运行时状态与固定元数据
	static class TrackedSource {
		private final long id;
		private final Binding binding;
		private final boolean projectile;
		private final ResourceLocation type;
		private final int lifetime;
		private final Step step;
		private final int actorEntityId;
		private final UUID actorId;
		private final @Nullable UUID ownerId;
		private final long createdEpoch;
		private Vec3 position;
		private int age;

		// 创建尚未推进的来源记录
		private TrackedSource(long id, Binding binding, boolean projectile, ResourceLocation type, int lifetime,
				Step step, int actorEntityId, UUID actorId, @Nullable UUID ownerId, long createdEpoch,
				Vec3 position) {
			this.id = id;
			this.binding = binding;
			this.projectile = projectile;
			this.type = type;
			this.lifetime = lifetime;
			this.step = step;
			this.actorEntityId = actorEntityId;
			this.actorId = actorId;
			this.ownerId = ownerId;
			this.createdEpoch = createdEpoch;
			this.position = position;
		}

		// 生成当前状态的只读网络快照
		private WorldSourceSnapshot toSnapshot() {
			return new WorldSourceSnapshot(id, type, position, age, lifetime, projectile, actorEntityId, actorId,
					ownerId);
		}
	}

	// 包装间接来源并校验原世界绑定
	static class IndirectBinding implements Binding {
		private final IndirectSource source;
		private final ServerLevel level;
		private final int actorEntityId;
		private final UUID actorId;
		private final @Nullable UUID ownerId;

		// 锁定来源的发起者与负责人标识
		private IndirectBinding(IndirectSource source, ServerLevel level, int actorEntityId, UUID actorId,
				@Nullable UUID ownerId) {
			this.source = source;
			this.level = level;
			this.actorEntityId = actorEntityId;
			this.actorId = actorId;
			this.ownerId = ownerId;
		}

		// 检查来源仍属于原世界且有效
		@Override
		public boolean isValid(Object worldKey) {
			if (worldKey != level) {
				return false;
			}
			try {
				return source.isValid() && source.getLevel() == level;
			} catch (RuntimeException error) {
				return false;
			}
		}

		@Override
		public int actorEntityId() {
			return actorEntityId;
		}

		@Override
		public UUID actorId() {
			return actorId;
		}

		@Override
		public @Nullable UUID ownerId() {
			return ownerId;
		}
	}

	// 添加世界来源并返回唯一正 id
	public static long add(IndirectSource source, boolean projectile, ResourceLocation type, Vec3 position,
			int lifetime, Step step) {
		if (source == null) {
			return 0L;
		}
		try {
			ServerLevel level = source.getLevel();
			LivingEntity actor = source.getActor();
			if (level == null || actor == null) {
				return 0L;
			}
			IndirectBinding binding = new IndirectBinding(source, level, actor.getId(), actor.getUUID(),
					source.getOwnerId());
			return addBinding(level, binding, projectile, type, position, lifetime, step);
		} catch (RuntimeException error) {
			MotionValue.LOGGER.error("Failed to build world source binding", error);
			return 0L;
		}
	}

	// 按内部绑定添加来源并校验参数
	static long addBinding(Object worldKey, Binding binding, boolean projectile, ResourceLocation type,
			Vec3 position, int lifetime, Step step) {
		if (worldKey == null || binding == null || type == null || step == null || lifetime <= 0) {
			return 0L;
		}
		if (!isValidPosition(position)) {
			return 0L;
		}
		try {
			int actorEntityId = binding.actorEntityId();
			UUID actorId = binding.actorId();
			UUID ownerId = binding.ownerId();
			if (actorEntityId <= 0 || actorId == null) {
				return 0L;
			}
			if (!binding.isValid(worldKey)) {
				return 0L;
			}
			synchronized (LOCK) {
				WorldBucket bucket = BUCKETS.get(worldKey);
				if (bucket == null) {
					bucket = new WorldBucket();
					BUCKETS.put(worldKey, bucket);
				}
				if (bucket.entries.size() >= MAX_SOURCES_PER_LEVEL || totalCountLocked() >= MAX_SOURCES_TOTAL) {
					if (bucket.entries.isEmpty()) {
						BUCKETS.remove(worldKey);
					}
					return 0L;
				}
				long id = nextIdLocked();
				TrackedSource entry = new TrackedSource(id, binding, projectile, type, lifetime, step,
						actorEntityId, actorId, ownerId, bucket.tickEpoch, position);
				bucket.entries.put(id, entry);
				return id;
			}
		} catch (RuntimeException error) {
			MotionValue.LOGGER.error("Failed to add world source", error);
			return 0L;
		}
	}

	// 移除指定世界的来源
	public static boolean remove(ServerLevel level, long id, boolean projectile) {
		if (level == null || !level.getServer().isSameThread()) {
			return false;
		}
		synchronized (LOCK) {
			return matches(level, id, projectile) && removeKey(level, id);
		}
	}

	// 按内部世界键移除来源
	static boolean removeKey(Object worldKey, long id) {
		if (worldKey == null || id <= 0L) {
			return false;
		}
		synchronized (LOCK) {
			WorldBucket bucket = BUCKETS.get(worldKey);
			if (bucket == null) {
				return false;
			}
			TrackedSource removed = bucket.entries.remove(id);
			if (removed == null) {
				return false;
			}
			if (bucket.entries.isEmpty()) {
				BUCKETS.remove(worldKey);
			}
			return true;
		}
	}

	// 查询指定世界的来源是否仍活动
	public static boolean active(ServerLevel level, long id, boolean projectile) {
		return matches(level, id, projectile);
	}

	// 两种公共入口不能查询或销毁另一种来源
	static boolean matches(Object worldKey, long id, boolean projectile) {
		synchronized (LOCK) {
			WorldBucket bucket = BUCKETS.get(worldKey);
			TrackedSource source = bucket == null ? null : bucket.entries.get(id);
			return source != null && source.projectile == projectile;
		}
	}

	// 按内部世界键查询来源活动状态
	static boolean activeKey(Object worldKey, long id) {
		if (worldKey == null || id <= 0L) {
			return false;
		}
		synchronized (LOCK) {
			WorldBucket bucket = BUCKETS.get(worldKey);
			return bucket != null && bucket.entries.containsKey(id);
		}
	}

	// 按内部世界键读取来源快照
	@Nullable
	static WorldSourceSnapshot snapshotKey(Object worldKey, long id) {
		if (worldKey == null || id <= 0L) {
			return null;
		}
		synchronized (LOCK) {
			WorldBucket bucket = BUCKETS.get(worldKey);
			if (bucket == null) {
				return null;
			}
			TrackedSource entry = bucket.entries.get(id);
			if (entry == null) {
				return null;
			}
			return entry.toSnapshot();
		}
	}

	// 读取世界内全部来源的只读快照
	static List<WorldSourceSnapshot> snapshotsKey(Object worldKey) {
		if (worldKey == null) {
			return List.of();
		}
		synchronized (LOCK) {
			WorldBucket bucket = BUCKETS.get(worldKey);
			if (bucket == null || bucket.entries.isEmpty()) {
				return List.of();
			}
			List<WorldSourceSnapshot> snapshots = new ArrayList<>(bucket.entries.size());
			for (TrackedSource entry : bucket.entries.values()) {
				snapshots.add(entry.toSnapshot());
			}
			return snapshots;
		}
	}

	// 统计指定世界的来源数量
	static int countKey(Object worldKey) {
		if (worldKey == null) {
			return 0;
		}
		synchronized (LOCK) {
			WorldBucket bucket = BUCKETS.get(worldKey);
			if (bucket == null) {
				return 0;
			}
			return bucket.entries.size();
		}
	}

	// 在服务器世界 tick 开始时推进边界
	public static void beginTick(ServerLevel level) {
		if (level == null) {
			return;
		}
		beginTickKey(level);
	}

	// 按内部世界键开启新的 tick 边界
	static void beginTickKey(Object worldKey) {
		if (worldKey == null) {
			return;
		}
		synchronized (LOCK) {
			WorldBucket bucket = BUCKETS.get(worldKey);
			if (bucket != null) {
				bucket.tickEpoch++;
			}
		}
	}

	// 在服务器世界 tick 末尾推进并同步
	public static void tick(ServerLevel level) {
		if (level == null) {
			return;
		}
		try {
			tickKey(level);
		} catch (RuntimeException error) {
			MotionValue.LOGGER.error("World source tick failed", error);
		}
		try {
			syncLevel(level);
		} catch (RuntimeException error) {
			MotionValue.LOGGER.error("World source sync failed", error);
		}
	}

	// 推进单个世界内此前创建的来源
	static boolean tickKey(Object worldKey) {
		if (worldKey == null) {
			return false;
		}
		List<TrackedSource> snapshot;
		WorldBucket bucket;
		synchronized (LOCK) {
			bucket = BUCKETS.get(worldKey);
			if (bucket == null || bucket.ticking) {
				return false;
			}
			bucket.ticking = true;
			snapshot = new ArrayList<>(bucket.entries.values());
		}
		try {
			for (TrackedSource entry : snapshot) {
				int age;
				Vec3 position;
				synchronized (LOCK) {
					if (BUCKETS.get(worldKey) != bucket || bucket.entries.get(entry.id) != entry) {
						continue;
					}
					if (entry.createdEpoch >= bucket.tickEpoch) {
						continue;
					}
					age = entry.age;
					position = entry.position;
				}
				if (!isBindingValid(entry, worldKey)) {
					removeEntry(worldKey, bucket, entry);
					continue;
				}
				Vec3 next;
				try {
					next = entry.step.advance(age, position);
				} catch (RuntimeException error) {
					MotionValue.LOGGER.error("World source step failed, id={}", Long.valueOf(entry.id), error);
					removeEntry(worldKey, bucket, entry);
					continue;
				}
				synchronized (LOCK) {
					if (BUCKETS.get(worldKey) != bucket || bucket.entries.get(entry.id) != entry) {
						continue;
					}
					if (!isValidPosition(next)) {
						removeEntryLocked(worldKey, bucket, entry);
						continue;
					}
					entry.position = next;
					entry.age = age + 1;
					if (entry.age >= entry.lifetime) {
						removeEntryLocked(worldKey, bucket, entry);
					}
				}
			}
		} finally {
			synchronized (LOCK) {
				bucket.ticking = false;
				if (bucket.entries.isEmpty() && BUCKETS.get(worldKey) == bucket) {
					BUCKETS.remove(worldKey);
				}
			}
		}
		return true;
	}

	// 检查绑定有效性并吞掉来源异常
	private static boolean isBindingValid(TrackedSource entry, Object worldKey) {
		try {
			return entry.binding.isValid(worldKey);
		} catch (RuntimeException error) {
			return false;
		}
	}

	// 在锁内移除来源并清理空桶
	private static void removeEntry(Object worldKey, WorldBucket bucket, TrackedSource entry) {
		synchronized (LOCK) {
			if (BUCKETS.get(worldKey) != bucket) {
				return;
			}
			removeEntryLocked(worldKey, bucket, entry);
		}
	}

	// 按对象身份移除来源并清理空桶
	private static void removeEntryLocked(Object worldKey, WorldBucket bucket, TrackedSource entry) {
		if (bucket.entries.get(entry.id) != entry) {
			return;
		}
		bucket.entries.remove(entry.id);
		if (bucket.entries.isEmpty() && BUCKETS.get(worldKey) == bucket) {
			BUCKETS.remove(worldKey);
		}
	}

	// 校验位置是否有限且在合理范围
	private static boolean isValidPosition(@Nullable Vec3 position) {
		if (position == null) {
			return false;
		}
		return WorldSourceSnapshot.isValidCoordinate(position.x) && WorldSourceSnapshot.isValidCoordinate(position.y)
				&& WorldSourceSnapshot.isValidCoordinate(position.z);
	}

	// 分配单调递增的正整数编号
	private static long nextIdLocked() {
		long id = nextId++;
		if (nextId <= 0L) {
			nextId = 1L;
		}
		if (id <= 0L) {
			id = nextId++;
		}
		return id;
	}

	// 统计全部世界当前来源总数
	private static int totalCountLocked() {
		int total = 0;
		for (WorldBucket bucket : BUCKETS.values()) {
			total += bucket.entries.size();
		}
		return total;
	}

	// 卸载世界时清理来源与玩家跟踪
	public static void unload(ServerLevel level) {
		if (level == null) {
			return;
		}
		synchronized (LOCK) {
			BUCKETS.remove(level);
			Iterator<Map.Entry<UUID, PlayerView>> iterator = PLAYERS.entrySet().iterator();
			while (iterator.hasNext()) {
				Map.Entry<UUID, PlayerView> entry = iterator.next();
				if (entry.getValue().dimension.equals(level.dimension())) {
					iterator.remove();
				}
			}
		}
	}

	// 停服时清理全部来源与跟踪状态
	public static void clearAll() {
		synchronized (LOCK) {
			BUCKETS.clear();
			PLAYERS.clear();
		}
	}

	// 清理指定世界的全部来源
	static void clearKey(Object worldKey) {
		if (worldKey == null) {
			return;
		}
		synchronized (LOCK) {
			BUCKETS.remove(worldKey);
		}
	}

	// 清理指定生物实体 UUID 的来源
	public static void cleanupEntity(LivingEntity entity) {
		if (entity == null) {
			return;
		}
		cleanupById(entity.getUUID());
	}

	// 清理发起者或负责人匹配的来源
	static void cleanupById(UUID uuid) {
		if (uuid == null) {
			return;
		}
		synchronized (LOCK) {
			Iterator<Map.Entry<Object, WorldBucket>> bucketIterator = BUCKETS.entrySet().iterator();
			while (bucketIterator.hasNext()) {
				WorldBucket bucket = bucketIterator.next().getValue();
				Iterator<TrackedSource> entryIterator = bucket.entries.values().iterator();
				while (entryIterator.hasNext()) {
					TrackedSource entry = entryIterator.next();
					if (uuid.equals(entry.actorId) || uuid.equals(entry.ownerId)) {
						entryIterator.remove();
					}
				}
				if (bucket.entries.isEmpty()) {
					bucketIterator.remove();
				}
			}
		}
	}

	// 玩家登录时清理残留并重发附近来源
	public static void handlePlayerLogin(ServerPlayer player) {
		if (player == null) {
			return;
		}
		cleanupById(player.getUUID());
		resyncPlayer(player, true);
	}

	// 玩家退出时移除跟踪并清理其来源
	public static void handlePlayerLogout(ServerPlayer player) {
		if (player == null) {
			return;
		}
		synchronized (LOCK) {
			PLAYERS.remove(player.getUUID());
		}
		cleanupById(player.getUUID());
	}

	// 玩家切维度时清理其来源并重建视图
	public static void handlePlayerChangedDimension(ServerPlayer player) {
		if (player == null) {
			return;
		}
		cleanupById(player.getUUID());
		resyncPlayer(player, true);
	}

	// 玩家重生后清空旧镜像并补发附近来源
	public static void handlePlayerRespawn(ServerPlayer player) {
		if (player == null) {
			return;
		}
		resyncPlayer(player, true);
	}

	// 清空玩家旧镜像并补发当前附近来源
	private static void resyncPlayer(ServerPlayer player, boolean clearClient) {
		synchronized (LOCK) {
			PLAYERS.remove(player.getUUID());
		}
		try {
			if (clearClient) {
				WorldSourceNetwork.sendClear(player);
			}
		} catch (RuntimeException error) {
			MotionValue.LOGGER.error("Failed to clear world source view", error);
		}
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		List<WorldSourceSnapshot> nearby = filterNearby(player, snapshotsKey(level));
		syncPlayerView(player, level.dimension(), nearby);
	}

	// 筛选玩家跟踪范围内的来源快照
	private static List<WorldSourceSnapshot> filterNearby(ServerPlayer player, List<WorldSourceSnapshot> all) {
		Vec3 position = player.position();
		List<WorldSourceSnapshot> nearby = new ArrayList<>();
		for (WorldSourceSnapshot snapshot : all) {
			if (snapshot.getPosition().distanceToSqr(position) <= TRACKING_RANGE_SQUARED) {
				nearby.add(snapshot);
			}
		}
		return nearby;
	}

	// 向世界内玩家同步附近来源与销毁信息
	private static void syncLevel(ServerLevel level) {
		List<WorldSourceSnapshot> all = snapshotsKey(level);
		List<ServerPlayer> players;
		try {
			players = new ArrayList<>(level.players());
		} catch (RuntimeException error) {
			MotionValue.LOGGER.error("Failed to list world players", error);
			return;
		}
		for (ServerPlayer player : players) {
			if (player == null) {
				continue;
			}
			try {
				syncPlayerView(player, level.dimension(), filterNearby(player, all));
			} catch (RuntimeException error) {
				MotionValue.LOGGER.error("Failed to sync world sources to player", error);
			}
		}
	}

	// 计算玩家差异并发送增量来源包
	private static void syncPlayerView(ServerPlayer player, ResourceKey<Level> dimension,
			List<WorldSourceSnapshot> nearby) {
		List<Long> removals = new ArrayList<>();
		boolean clear = false;
		synchronized (LOCK) {
			PlayerView view = PLAYERS.get(player.getUUID());
			if (view != null && !view.dimension.equals(dimension)) {
				clear = true;
				view = null;
			}
			if (view == null) {
				view = new PlayerView(dimension);
				PLAYERS.put(player.getUUID(), view);
			}
			Set<Long> nearbyIds = new LinkedHashSet<>();
			for (WorldSourceSnapshot snapshot : nearby) {
				nearbyIds.add(snapshot.getId());
			}
			for (Long id : view.known) {
				if (!nearbyIds.contains(id)) {
					removals.add(id);
				}
			}
			view.known.clear();
			view.known.addAll(nearbyIds);
		}
		try {
			if (clear) {
				WorldSourceNetwork.sendClear(player);
			}
			if (!removals.isEmpty() || !nearby.isEmpty()) {
				WorldSourceNetwork.sendUpdate(player, removals, nearby);
			}
		} catch (RuntimeException error) {
			MotionValue.LOGGER.error("Failed to send world source update", error);
		}
	}
}