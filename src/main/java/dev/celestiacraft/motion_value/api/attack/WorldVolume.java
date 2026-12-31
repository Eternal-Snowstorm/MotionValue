package dev.celestiacraft.motion_value.api.attack;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;

public class WorldVolume {
	private final HitShapeType type;
	private final Vec3 center;
	private final Vec3 a;
	private final Vec3 b;
	private final double radius;
	private final Vec3 halfExtents;

	private WorldVolume(HitShapeType type, Vec3 center, Vec3 a, Vec3 b, double radius, Vec3 halfExtents) {
		this.type = Objects.requireNonNull(type, "type");
		this.center = Objects.requireNonNull(center, "center");
		this.a = a;
		this.b = b;
		this.radius = radius;
		this.halfExtents = halfExtents;
	}

	// 创建世界空间球体
	public static WorldVolume sphere(Vec3 center, double radius) {
		Objects.requireNonNull(center, "center");
		HitKeyframe.requireFinite(center);
		if (!Double.isFinite(radius) || radius <= 0.0D) {
			throw new IllegalArgumentException("Sphere radius must be positive");
		}
		return new WorldVolume(HitShapeType.SPHERE, center, null, null, radius, null);
	}

	// 创建世界空间轴对齐盒体, size 为完整边长
	public static WorldVolume box(Vec3 center, Vec3 size) {
		Objects.requireNonNull(center, "center");
		Objects.requireNonNull(size, "size");
		HitKeyframe.requireFinite(center);
		HitKeyframe.requireFinite(size);
		if (size.x <= 0.0D || size.y <= 0.0D || size.z <= 0.0D) {
			throw new IllegalArgumentException("Box size must be positive");
		}
		return new WorldVolume(HitShapeType.BOX, center, null, null, 0.0D,
				new Vec3(size.x * 0.5D, size.y * 0.5D, size.z * 0.5D));
	}

	// 创建世界空间胶囊体, a 与 b 为轴线端点
	public static WorldVolume capsule(Vec3 a, Vec3 b, double radius) {
		Objects.requireNonNull(a, "a");
		Objects.requireNonNull(b, "b");
		HitKeyframe.requireFinite(a);
		HitKeyframe.requireFinite(b);
		if (!Double.isFinite(radius) || radius <= 0.0D) {
			throw new IllegalArgumentException("Capsule radius must be positive");
		}
		return new WorldVolume(HitShapeType.CAPSULE, a.add(b).scale(0.5D), a, b, radius, null);
	}

	public HitShapeType getType() {
		return type;
	}

	public Vec3 getCenter() {
		return center;
	}

	public Vec3 getA() {
		return a;
	}

	public Vec3 getB() {
		return b;
	}

	public double getRadius() {
		return radius;
	}

	public Vec3 getHalfExtents() {
		return halfExtents;
	}

	// 返回能包围本形状的轴对齐包围盒
	public AABB boundingBox() {
		if (type == HitShapeType.SPHERE) {
			return new AABB(center.x - radius, center.y - radius, center.z - radius,
					center.x + radius, center.y + radius, center.z + radius);
		}
		if (type == HitShapeType.BOX) {
			return new AABB(center.x - halfExtents.x, center.y - halfExtents.y, center.z - halfExtents.z,
					center.x + halfExtents.x, center.y + halfExtents.y, center.z + halfExtents.z);
		}
		double minX = Math.min(a.x, b.x) - radius;
		double minY = Math.min(a.y, b.y) - radius;
		double minZ = Math.min(a.z, b.z) - radius;
		double maxX = Math.max(a.x, b.x) + radius;
		double maxY = Math.max(a.y, b.y) + radius;
		double maxZ = Math.max(a.z, b.z) + radius;
		return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
	}
}