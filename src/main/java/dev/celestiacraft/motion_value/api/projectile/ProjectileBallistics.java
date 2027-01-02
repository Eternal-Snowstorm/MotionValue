package dev.celestiacraft.motion_value.api.projectile;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

public class ProjectileBallistics {
	private ProjectileBallistics() {
	}

	// 计算一 tick 后的速度, 先衰减再施加重力
	public static Vec3 nextVelocity(Vec3 velocity, ProjectileDefinition definition) {
		Objects.requireNonNull(velocity, "velocity");
		Objects.requireNonNull(definition, "definition");
		Vec3 damped = velocity.scale(1.0D - definition.getDrag());
		return damped.add(0.0D, -definition.getGravity(), 0.0D);
	}

	// 按方向和速度生成初始飞行速度
	@Nullable
	public static Vec3 launchVelocity(Vec3 direction, double speed) {
		Objects.requireNonNull(direction, "direction");
		if (!isFinite(direction)) {
			return null;
		}
		if (direction.lengthSqr() == 0.0D) {
			return null;
		}
		return direction.normalize().scale(speed);
	}

	// 计算两点间距
	public static double distance(Vec3 from, Vec3 to) {
		Objects.requireNonNull(from, "from");
		Objects.requireNonNull(to, "to");
		return Math.sqrt(from.distanceToSqr(to));
	}

	// 判断向量各分量均为有限数
	public static boolean isFinite(Vec3 vector) {
		Objects.requireNonNull(vector, "vector");
		return Double.isFinite(vector.x) && Double.isFinite(vector.y) && Double.isFinite(vector.z);
	}

	// 校验定义使用的段下标均在招式范围内
	public static boolean segmentRangeValid(ProjectileDefinition definition, int segmentCount) {
		Objects.requireNonNull(definition, "definition");
		if (segmentCount <= 0) {
			return false;
		}
		if (definition.getImpactSegment() >= segmentCount) {
			return false;
		}
		if (definition.getExplosionRadius() != null && definition.getExplosionSegment() >= segmentCount) {
			return false;
		}
		return true;
	}
}