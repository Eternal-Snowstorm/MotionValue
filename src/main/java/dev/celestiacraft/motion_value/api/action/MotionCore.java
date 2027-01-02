package dev.celestiacraft.motion_value.api.action;

import lombok.AccessLevel;
import lombok.Getter;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

class MotionCore {
	private static final double GRAVITY = 0.08D;
	private static final double VERTICAL_DRAG = 0.98D;
	private static final double EPSILON = 1.0E-6D;

	private final Map<UUID, MotionState> states = new LinkedHashMap<>();
	@Getter(AccessLevel.PACKAGE)
	private MotionConfig defaultConfig = MotionConfig.defaults();

	// 替换默认自由移动配置
	void setDefaultConfig(MotionConfig config) {
		defaultConfig = config;
	}

	// 查询玩家运行状态
	MotionState state(UUID id) {
		return states.get(id);
	}

	// 判断玩家当前是否处于无敌帧窗口
	boolean isInvulnerable(UUID id) {
		MotionState state = states.get(id);
		return state != null && state.invulnerableNow;
	}

	// 清理单个玩家的全部运动状态
	void clear(UUID id) {
		states.remove(id);
	}

	// 清理全部玩家的运动状态
	void clearAll() {
		states.clear();
	}

	// 校验并记录一次移动输入
	boolean accept(UUID id, float strafe, float forward, boolean shift, boolean control, float playerYaw,
			long gameTime) {
		MotionState state = states.get(id);
		if (state == null) {
			state = new MotionState();
			states.put(id, state);
		}
		double localStrafe = clamp(strafe, -1.0D, 1.0D);
		double localForward = clamp(forward, -1.0D, 1.0D);
		double length = Math.sqrt(localStrafe * localStrafe + localForward * localForward);
		if (length > 1.0D) {
			localStrafe /= length;
			localForward /= length;
			length = 1.0D;
		}
		state.strafe = (float) localStrafe;
		state.forward = (float) localForward;
		state.shift = shift;
		state.control = control;
		state.hasDirection = length > EPSILON;
		state.wishX = 0.0D;
		state.wishZ = 0.0D;
		if (state.hasDirection) {
			double radians = Math.toRadians(playerYaw);
			double sin = Math.sin(radians);
			double cos = Math.cos(radians);
			double forwardX = -sin;
			double forwardZ = cos;
			double leftX = cos;
			double leftZ = sin;
			double wishX = localForward * forwardX + localStrafe * leftX;
			double wishZ = localForward * forwardZ + localStrafe * leftZ;
			double wishLength = Math.sqrt(wishX * wishX + wishZ * wishZ);
			if (wishLength > EPSILON) {
				state.wishX = wishX / wishLength;
				state.wishZ = wishZ / wishLength;
			}
		}
		state.accepted = true;
		state.lastAcceptTick = gameTime;
		return true;
	}

	// 绑定新动作的运动配置与初始朝向
	void startAction(UUID id, long instanceId, int duration, MotionConfig config, float startYaw) {
		MotionState state = states.get(id);
		if (state == null) {
			state = new MotionState();
			states.put(id, state);
		}
		state.bound = true;
		state.actionConfig = config;
		state.actionInstanceId = instanceId;
		state.actionDuration = duration;
		state.processedTick = -1;
		state.lastAppliedTick = -1;
		state.appliedTime = 0.0D;
		state.startYaw = startYaw;
		state.actionTick = 0;
		state.invulnerableNow = config.invulnerable != null && config.invulnerable.contains(0);
		state.attachTarget = null;
		state.attachSearchDone = false;
		state.velocityX = 0.0D;
		state.velocityZ = 0.0D;
	}

	// 解除动作移动绑定并按最终 tick 保留末段位移
	void endAction(UUID id, long instanceId, int finalTick) {
		MotionState state = states.get(id);
		if (state == null || !state.bound || state.actionInstanceId != instanceId) {
			return;
		}
		MotionConfig config = state.actionConfig;
		if (finalTick > 0 && config != null) {
			double endTime = Math.min(finalTick, state.actionDuration);
			boolean moves = config.rootMotion != null || config.displacement != null || config.hasYawKeys();
			if (moves && endTime > state.appliedTime + EPSILON) {
				state.pending = new MotionState.Finalize(config, state.appliedTime, endTime, state.startYaw);
			}
		}
		dropActionBinding(state);
	}

	// 推进一个服务端 tick 并返回位移与朝向结果
	MotionOutput tick(UUID id, long gameTime, float currentYaw, boolean snapshotActive, long snapshotInstanceId,
			ActionPhase snapshotPhase, int snapshotTick, boolean onGround) {
		MotionState state = states.get(id);
		if (state == null) {
			return new MotionOutput(0.0D, 0.0D, 0.0D, currentYaw, false, false, 0.0D, 0.0D, 0.0D, false);
		}
		refreshInput(state, gameTime);
		if (state.bound && (!snapshotActive || snapshotInstanceId != state.actionInstanceId)) {
			dropActionBinding(state);
		}
		float yaw = currentYaw;
		boolean rotated = false;
		double dx = 0.0D;
		double dy = 0.0D;
		double dz = 0.0D;
		if (state.pending != null) {
			MotionState.Finalize pending = state.pending;
			state.pending = null;
			MotionConfig pendingConfig = pending.config;
			float pendingYaw = pendingConfig.lockTurn ? pending.startYaw : yaw;
			if (pendingConfig.rootMotion != null && pendingConfig.rootMotion.hasYaw) {
				pendingYaw = MotionConfig.wrapDegrees(pending.startYaw
						+ pendingConfig.rootMotion.yawAt(pending.endTime));
			} else if (!pendingConfig.lockTurn && pendingConfig.faceInput && state.hasDirection) {
				pendingYaw = MotionConfig.rotateToward(yaw, wishYaw(state), pendingConfig.turnRate);
			}
			Vec3 local = pendingConfig.offsetAt(pending.endTime).subtract(pendingConfig.offsetAt(pending.fromTime));
			Vec3 world = MotionConfig.toWorld(local, pendingYaw);
			dx += world.x;
			dy += world.y;
			dz += world.z;
			if (Math.abs(MotionConfig.wrapDegrees(pendingYaw - yaw)) > EPSILON) {
				yaw = pendingYaw;
				rotated = true;
			}
		}
		boolean actionNow = state.bound && snapshotActive && snapshotInstanceId == state.actionInstanceId;
		if (actionNow && snapshotPhase == ActionPhase.HIT_STOP) {
			return new MotionOutput(dx, dy, dz, yaw, rotated, true, state.velocityX, state.velocityY,
					state.velocityZ, state.invulnerableNow);
		}
		MotionConfig config = actionNow ? state.actionConfig : defaultConfig;
		if (actionNow) {
			int processedTick = snapshotTick > 0 ? snapshotTick - 1 : -1;
			boolean advance = processedTick > state.lastAppliedTick;
			double newTime = advance ? processedTick + 1.0D : state.appliedTime;
			float actionYaw = config.lockTurn ? state.startYaw : yaw;
			if (config.rootMotion != null && config.rootMotion.hasYaw) {
				actionYaw = MotionConfig.wrapDegrees(state.startYaw + config.rootMotion.yawAt(newTime));
			} else if (!config.lockTurn && config.faceInput && state.hasDirection) {
				actionYaw = MotionConfig.rotateToward(yaw, wishYaw(state), config.turnRate);
			}
			if (advance) {
				Vec3 local = config.offsetAt(newTime).subtract(config.offsetAt(state.appliedTime));
				Vec3 world = MotionConfig.toWorld(local, actionYaw);
				dx += world.x;
				dy += world.y;
				dz += world.z;
				state.appliedTime = newTime;
				state.lastAppliedTick = processedTick;
			}
			yaw = actionYaw;
			state.processedTick = processedTick;
			state.actionTick = Math.max(0, snapshotTick);
			state.invulnerableNow = config.invulnerable != null && config.invulnerable.contains(state.actionTick);
		} else {
			if (!defaultConfig.lockTurn && defaultConfig.faceInput && state.hasDirection) {
				yaw = MotionConfig.rotateToward(yaw, wishYaw(state), defaultConfig.turnRate);
			}
			state.invulnerableNow = false;
			state.processedTick = -1;
		}
		double targetX = 0.0D;
		double targetZ = 0.0D;
		if (!config.lockMove && state.hasDirection) {
			double multiplier = 1.0D;
			if (state.shift) {
				multiplier *= config.shiftMultiplier;
			}
			if (state.control) {
				multiplier *= config.controlMultiplier;
			}
			double speed = config.speed * multiplier;
			targetX = state.wishX * speed;
			targetZ = state.wishZ * speed;
		}
		boolean accelerating = targetX != 0.0D || targetZ != 0.0D;
		double change = accelerating ? config.acceleration : config.deceleration;
		approachVelocity(state, targetX, targetZ, change);
		dx += state.velocityX;
		dz += state.velocityZ;
		if (config.gravity) {
			if (onGround && state.velocityY <= 0.0D) {
				state.velocityY = 0.0D;
			} else {
				state.velocityY = (state.velocityY - GRAVITY) * VERTICAL_DRAG;
			}
			dy += state.velocityY;
		} else {
			state.velocityY = 0.0D;
		}
		if (!rotated) {
			rotated = Math.abs(MotionConfig.wrapDegrees(yaw - currentYaw)) > EPSILON;
		}
		return new MotionOutput(dx, dy, dz, yaw, rotated, false, state.velocityX, state.velocityY,
				state.velocityZ, state.invulnerableNow);
	}

	// 超时未收到输入时清零方向与修饰键
	private static void refreshInput(MotionState state, long gameTime) {
		if (!state.accepted) {
			return;
		}
		if (gameTime - state.lastAcceptTick >= MotionControl.INPUT_TIMEOUT_TICKS) {
			state.strafe = 0.0F;
			state.forward = 0.0F;
			state.shift = false;
			state.control = false;
			state.accepted = false;
			state.hasDirection = false;
			state.wishX = 0.0D;
			state.wishZ = 0.0D;
		}
	}

	// 清除动作绑定但保留最近的完成待结算状态
	private static void dropActionBinding(MotionState state) {
		state.actionConfig = null;
		state.actionInstanceId = 0L;
		state.actionDuration = 0;
		state.bound = false;
		state.processedTick = -1;
		state.lastAppliedTick = -1;
		state.appliedTime = 0.0D;
		state.startYaw = 0.0F;
		state.actionTick = 0;
		state.invulnerableNow = false;
		state.attachTarget = null;
		state.attachSearchDone = false;
	}

	// 按配置加速度或减速度逼近目标速度
	private static void approachVelocity(MotionState state, double targetX, double targetZ, double change) {
		double deltaX = targetX - state.velocityX;
		double deltaZ = targetZ - state.velocityZ;
		double length = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
		if (length <= change || length <= EPSILON) {
			state.velocityX = targetX;
			state.velocityZ = targetZ;
			return;
		}
		double scale = change / length;
		state.velocityX += deltaX * scale;
		state.velocityZ += deltaZ * scale;
	}

	// 计算期望移动方向的朝向角
	private static float wishYaw(MotionState state) {
		return MotionConfig.yawFromDirection(state.wishX, state.wishZ);
	}

	// 将数值限制在指定区间
	private static double clamp(double value, double min, double max) {
		return Math.max(min, Math.min(max, value));
	}
}