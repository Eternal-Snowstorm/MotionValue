package dev.celestiacraft.motion_value.api.action;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.api.parts.PartQueryApi;
import top.matcha.somatics.common.parts.BodyPartEntity;

import java.util.List;

class MotionAttachment {
	private MotionAttachment() {
	}

	// 按目标位置朝向与本地偏移计算附着点
	static Vec3 anchor(Vec3 base, float targetYaw, Vec3 offset) {
		return base.add(MotionConfig.toWorld(offset, targetYaw));
	}

	// 判断目标是否位于观察锥内且不超出距离
	static boolean inCone(Vec3 origin, Vec3 look, Vec3 target, double range, double angleDegrees) {
		Vec3 delta = target.subtract(origin);
		double distance = delta.length();
		if (distance > range + 1.0E-6D) {
			return false;
		}
		if (distance <= 1.0E-6D) {
			return true;
		}
		double lookLength = look.length();
		if (lookLength <= 1.0E-9D) {
			return false;
		}
		double cosine = delta.dot(look) / (distance * lookLength);
		cosine = Math.max(-1.0D, Math.min(1.0D, cosine));
		double degrees = Math.toDegrees(Math.acos(cosine));
		return degrees <= angleDegrees + 1.0E-6D;
	}

	// 选取视野内最近的存活可附着实体
	static @Nullable LivingEntity selectTarget(ServerPlayer player, MotionConfig.Attach attach) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		AABB search = player.getBoundingBox().inflate(attach.range);
		List<LivingEntity> nearby = player.level().getEntitiesOfClass(LivingEntity.class, search);
		LivingEntity best = null;
		double bestDistance = Double.MAX_VALUE;
		for (LivingEntity candidate : nearby) {
			if (candidate.getUUID().equals(player.getUUID())) {
				continue;
			}
			if (!candidate.isAlive() || candidate.isRemoved() || candidate.isSpectator()) {
				continue;
			}
			if (candidate.level() != player.level()) {
				continue;
			}
			Vec3 center = candidate.getBoundingBox().getCenter();
			if (!inCone(eye, look, center, attach.range, attach.angle)) {
				continue;
			}
			double distance = eye.distanceToSqr(center);
			if (distance < bestDistance) {
				bestDistance = distance;
				best = candidate;
			}
		}
		return best;
	}

	// 计算目标身体或指定部位上的附着点
	static Vec3 anchorPoint(LivingEntity target, MotionConfig.Attach attach) {
		Vec3 base = target.getBoundingBox().getCenter();
		if (attach.part != null) {
			List<BodyPartEntity> parts = PartQueryApi.getParts(target, attach.part);
			if (!parts.isEmpty()) {
				base = parts.get(0).getBoundingBox().getCenter();
			}
		}
		return anchor(base, target.getYRot(), attach.offset);
	}
}