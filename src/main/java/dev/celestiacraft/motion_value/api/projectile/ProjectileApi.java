package dev.celestiacraft.motion_value.api.projectile;

import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.common.attack.IndirectDispatcher;
import dev.celestiacraft.motion_value.common.attack.IndirectSource;
import dev.celestiacraft.motion_value.common.attack.WorldSources;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

public class ProjectileApi {
	private ProjectileApi() {
	}

	// 按 id 注册或替换投射物定义
	public static void registerDefinition(ResourceLocation id, ProjectileDefinition definition) {
		ProjectileRegistry.register(id, definition);
	}

	// 按 id 解析并注册投射物定义
	public static void registerDefinition(ResourceLocation id, JsonObject arguments) {
		ProjectileRegistry.register(id, arguments);
	}

	// 按 id 查询投射物定义
	@Nullable
	public static ProjectileDefinition getDefinition(ResourceLocation id) {
		return ProjectileRegistry.get(id);
	}

	// 使用来源实体的眼睛位置与朝向生成投射物
	public static long spawn(IndirectSource source, ResourceLocation type) {
		Objects.requireNonNull(source, "source");
		Objects.requireNonNull(type, "type");
		if (!source.isValid()) {
			return 0L;
		}
		LivingEntity actor = source.getActor();
		if (actor == null) {
			return 0L;
		}
		return spawn(source, type, actor.getEyePosition(), actor.getLookAngle());
	}

	// 使用指定起点与方向生成投射物
	public static long spawn(IndirectSource source, ResourceLocation type, Vec3 origin, Vec3 direction) {
		Objects.requireNonNull(source, "source");
		Objects.requireNonNull(type, "type");
		Objects.requireNonNull(origin, "origin");
		Objects.requireNonNull(direction, "direction");
		if (!source.isValid()) {
			return 0L;
		}
		ProjectileDefinition definition = ProjectileRegistry.get(type);
		if (definition == null) {
			return 0L;
		}
		if (!ProjectileBallistics.isFinite(origin)) {
			return 0L;
		}
		MoveDefinition move = source.getMove();
		if (move == null || !ProjectileBallistics.segmentRangeValid(definition, move.getSegments().size())) {
			return 0L;
		}
		Vec3 initialVelocity = ProjectileBallistics.launchVelocity(direction, definition.getSpeed());
		if (initialVelocity == null) {
			return 0L;
		}
		ServerLevel level = source.getLevel();
		if (level == null) {
			return 0L;
		}
		ServerWorld world = new ServerWorld(source, level);
		ProjectileFlight flight = new ProjectileFlight(definition, initialVelocity, world);
		return WorldSources.add(source, true, type, origin, definition.getLifetime(), flight::advance);
	}

	// 委托世界容器销毁投射物
	public static boolean remove(ServerLevel level, long id) {
		Objects.requireNonNull(level, "level");
		return WorldSources.remove(level, id, true);
	}

	// 按来源维度委托销毁投射物
	public static boolean remove(IndirectSource source, long id) {
		Objects.requireNonNull(source, "source");
		ServerLevel level = source.getLevel();
		if (level == null) {
			return false;
		}
		return WorldSources.remove(level, id, true);
	}

	// 查询投射物是否有效
	public static boolean active(ServerLevel level, long id) {
		return WorldSources.active(level, id, true);
	}

	public static boolean active(IndirectSource source, long id) {
		return active(source.getLevel(), id);
	}

	private static class ServerWorld implements ProjectileWorld {
		private final IndirectSource source;
		private final ServerLevel level;

		// 绑定来源与来源所在服务端世界
		private ServerWorld(IndirectSource source, ServerLevel level) {
			this.source = source;
			this.level = level;
		}

		// 查询间接来源当前是否有效
		@Override
		public boolean sourceValid() {
			return source.isValid();
		}

		// 查询指定区块是否已加载
		@Override
		public boolean isChunkLoaded(int chunkX, int chunkZ) {
			return level.isLoaded(new BlockPos(chunkX << 4, level.getMinBuildHeight(), chunkZ << 4));
		}

		// 判断位置是否处于方块碰撞形状内
		@Override
		public boolean insideBlock(Vec3 position) {
			BlockPos pos = BlockPos.containing(position);
			if (!level.isLoaded(pos)) {
				return false;
			}
			VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
			if (shape.isEmpty()) {
				return false;
			}
			VoxelShape moved = shape.move((double) pos.getX(), (double) pos.getY(), (double) pos.getZ());
			for (AABB box : moved.toAabbs()) {
				if (box.contains(position)) {
					return true;
				}
			}
			return false;
		}

		// 通过碰撞方块射线取得最近方块命中位置
		@Override
		@Nullable
		public Vec3 clipBlock(Vec3 start, Vec3 end) {
			ClipContext context = new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
					source.getActor());
			BlockHitResult result = level.clip(context);
			if (result.getType() != HitResult.Type.BLOCK) {
				return null;
			}
			return result.getLocation();
		}

		// 委托间接命中入口探测最近实体
		@Override
		@Nullable
		public EntityContact traceEntity(Vec3 start, Vec3 end, double radius) {
			IndirectDispatcher.Contact contact = IndirectDispatcher.trace(source, start, end, radius);
			if (contact == null) {
				return null;
			}
			return new EntityContact(contact.getPosition(), contact);
		}

		// 委托间接命中入口结算单次碰撞
		@Override
		public void impact(int segmentIndex, EntityContact contact) {
			Object payload = contact.getPayload();
			if (payload instanceof IndirectDispatcher.Contact) {
				IndirectDispatcher.impact(source, segmentIndex, (IndirectDispatcher.Contact) payload);
			}
		}

		// 委托间接命中入口结算独立爆炸分段
		@Override
		public void area(int segmentIndex, Vec3 center, double radius) {
			IndirectDispatcher.area(source, segmentIndex, center, radius);
		}
	}
}