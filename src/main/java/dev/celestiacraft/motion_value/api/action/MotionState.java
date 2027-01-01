package dev.celestiacraft.motion_value.api.action;

import org.jetbrains.annotations.Nullable;

import java.util.UUID;

class MotionState {
	float strafe;
	float forward;
	boolean shift;
	boolean control;
	boolean accepted;
	boolean hasDirection;
	double wishX;
	double wishZ;
	long lastAcceptTick;
	double velocityX;
	double velocityY;
	double velocityZ;
	@Nullable MotionConfig actionConfig;
	long actionInstanceId;
	int actionDuration;
	boolean bound;
	int processedTick = -1;
	int lastAppliedTick = -1;
	double appliedTime;
	float startYaw;
	int actionTick;
	boolean invulnerableNow;
	@Nullable Finalize pending;
	@Nullable UUID attachTarget;
	boolean attachSearchDone;

	// 保存正常结束后待补算的最后一段位移
	static class Finalize {
		final MotionConfig config;
		final double fromTime;
		final double endTime;
		final float startYaw;

		// 固定结束待结算的动作时间区间
		Finalize(MotionConfig config, double fromTime, double endTime, float startYaw) {
			this.config = config;
			this.fromTime = fromTime;
			this.endTime = endTime;
			this.startYaw = startYaw;
		}
	}
}