package dev.celestiacraft.motion_value.api.action;

class MotionOutput {
	final double deltaX;
	final double deltaY;
	final double deltaZ;
	final float yaw;
	final boolean rotated;
	final boolean frozen;
	final double velocityX;
	final double velocityY;
	final double velocityZ;
	final boolean invulnerable;

	// 保存本次 tick 的位移 朝向与速度结果
	MotionOutput(double deltaX, double deltaY, double deltaZ, float yaw, boolean rotated, boolean frozen,
			double velocityX, double velocityY, double velocityZ, boolean invulnerable) {
		this.deltaX = deltaX;
		this.deltaY = deltaY;
		this.deltaZ = deltaZ;
		this.yaw = yaw;
		this.rotated = rotated;
		this.frozen = frozen;
		this.velocityX = velocityX;
		this.velocityY = velocityY;
		this.velocityZ = velocityZ;
		this.invulnerable = invulnerable;
	}

	// 判断本 tick 是否需要移动或转向
	boolean changed() {
		return Math.abs(deltaX) > 1.0E-6D || Math.abs(deltaY) > 1.0E-6D || Math.abs(deltaZ) > 1.0E-6D || rotated;
	}
}