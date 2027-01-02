package dev.celestiacraft.motion_value.api.projectile;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

class ProjectileFlight {
	private static final double CORNER_EPSILON = 0.000000000001D;
	private final ProjectileDefinition definition;
	private final ProjectileWorld world;
	private Vec3 velocity;
	private boolean finished;

	// 保存投射物定义、初始速度与世界视图
	ProjectileFlight(ProjectileDefinition definition, Vec3 initialVelocity, ProjectileWorld world) {
		this.definition = Objects.requireNonNull(definition, "definition");
		this.velocity = Objects.requireNonNull(initialVelocity, "initialVelocity");
		this.world = Objects.requireNonNull(world, "world");
	}

	// 推进一 tick 并返回下一位置或 null 销毁
	@Nullable
	public Vec3 advance(int age, Vec3 position) {
		Objects.requireNonNull(position, "position");
		if (finished) {
			return null;
		}
		if (age < 0 || age >= definition.getLifetime()) {
			finished = true;
			return null;
		}
		if (!world.sourceValid()) {
			finished = true;
			return null;
		}
		if (!pathLoaded(position, position)) {
			finished = true;
			return null;
		}
		ProjectileWorld.EntityContact overlap = world.traceEntity(position, position, definition.getHitRadius());
		if (overlap != null) {
			return finishOnEntity(overlap);
		}
		if (world.insideBlock(position)) {
			return finishOnBlock(position);
		}
		Vec3 nextVelocity = ProjectileBallistics.nextVelocity(velocity, definition);
		double stepLength = nextVelocity.length();
		if (!Double.isFinite(stepLength) || stepLength > ProjectileDefinition.MAX_STEP_DISTANCE) {
			finished = true;
			return null;
		}
		Vec3 next = position.add(nextVelocity);
		if (!ProjectileBallistics.isFinite(next)) {
			finished = true;
			return null;
		}
		if (!pathLoaded(position, next)) {
			finished = true;
			return null;
		}
		Vec3 blockHit = world.clipBlock(position, next);
		double blockDistance = Double.POSITIVE_INFINITY;
		if (blockHit != null) {
			blockDistance = ProjectileBallistics.distance(position, blockHit);
		}
		ProjectileWorld.EntityContact sweep = world.traceEntity(position, next, definition.getHitRadius());
		double entityDistance = Double.POSITIVE_INFINITY;
		if (sweep != null) {
			entityDistance = ProjectileBallistics.distance(position, sweep.getPosition());
		}
		if (sweep != null && entityDistance <= blockDistance) {
			return finishOnEntity(sweep);
		}
		if (blockHit != null) {
			return finishOnBlock(blockHit);
		}
		velocity = nextVelocity;
		if (age >= definition.getLifetime() - 1) {
			finished = true;
			return null;
		}
		return next;
	}

	// 按逐区块 DDA 检查线段经过的区块均已加载
	private boolean pathLoaded(Vec3 start, Vec3 end) {
		int startChunkX = chunkCoordinate(start.x);
		int startChunkZ = chunkCoordinate(start.z);
		int endChunkX = chunkCoordinate(end.x);
		int endChunkZ = chunkCoordinate(end.z);
		if (!world.isChunkLoaded(startChunkX, startChunkZ)) {
			return false;
		}
		if (startChunkX == endChunkX && startChunkZ == endChunkZ) {
			return true;
		}
		double dx = end.x - start.x;
		double dz = end.z - start.z;
		int stepX = Integer.compare(endChunkX, startChunkX);
		int stepZ = Integer.compare(endChunkZ, startChunkZ);
		double deltaX = stepX == 0 ? Double.POSITIVE_INFINITY : 16.0D / Math.abs(dx);
		double deltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : 16.0D / Math.abs(dz);
		double maxX = stepX == 0 ? Double.POSITIVE_INFINITY
				: ((double) (stepX > 0 ? startChunkX + 1 : startChunkX) * 16.0D - start.x) / dx;
		double maxZ = stepZ == 0 ? Double.POSITIVE_INFINITY
				: ((double) (stepZ > 0 ? startChunkZ + 1 : startChunkZ) * 16.0D - start.z) / dz;
		int currentX = startChunkX;
		int currentZ = startChunkZ;
		int maxSteps = Math.abs(endChunkX - startChunkX) + Math.abs(endChunkZ - startChunkZ) + 2;
		int steps = 0;
		while ((currentX != endChunkX || currentZ != endChunkZ) && steps < maxSteps) {
			if (maxX < maxZ - CORNER_EPSILON) {
				currentX += stepX;
				maxX += deltaX;
			} else if (maxZ < maxX - CORNER_EPSILON) {
				currentZ += stepZ;
				maxZ += deltaZ;
			} else {
				int nextX = currentX + stepX;
				int nextZ = currentZ + stepZ;
				if (!world.isChunkLoaded(nextX, currentZ)) {
					return false;
				}
				if (!world.isChunkLoaded(currentX, nextZ)) {
					return false;
				}
				currentX = nextX;
				currentZ = nextZ;
				maxX += deltaX;
				maxZ += deltaZ;
			}
			if (!world.isChunkLoaded(currentX, currentZ)) {
				return false;
			}
			steps++;
		}
		return currentX == endChunkX && currentZ == endChunkZ && world.isChunkLoaded(currentX, currentZ);
	}

	// 将世界坐标换算为所在区块下标
	private static int chunkCoordinate(double coordinate) {
		return ((int) Math.floor(coordinate)) >> 4;
	}

	// 结算实体碰撞并处理可选爆炸
	@Nullable
	private Vec3 finishOnEntity(ProjectileWorld.EntityContact contact) {
		finished = true;
		world.impact(definition.getImpactSegment(), contact);
		if (!world.sourceValid()) {
			return null;
		}
		Double explosionRadius = definition.getExplosionRadius();
		if (explosionRadius != null) {
			world.area(definition.getExplosionSegment(), contact.getPosition(), explosionRadius.doubleValue());
		}
		return null;
	}

	// 结算方块碰撞并处理可选爆炸, 无实体 Contact
	@Nullable
	private Vec3 finishOnBlock(Vec3 location) {
		finished = true;
		Double explosionRadius = definition.getExplosionRadius();
		if (explosionRadius != null) {
			world.area(definition.getExplosionSegment(), location, explosionRadius.doubleValue());
		}
		return null;
	}
}