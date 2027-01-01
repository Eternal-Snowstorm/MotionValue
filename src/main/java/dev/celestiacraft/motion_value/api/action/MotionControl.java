package dev.celestiacraft.motion_value.api.action;

import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeApi;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.UUID;

public class MotionControl {
	// 客户端方向心跳为 5 tick, 允许一次缺失
	public static final int INPUT_TIMEOUT_TICKS = 10;
	private static final MotionCore CORE = new MotionCore();

	private MotionControl() {
	}

	// 校验并记录一次服务端移动输入, 非法输入返回 false
	public static boolean accept(ServerPlayer player, float strafe, float forward, boolean shift, boolean control) {
		Objects.requireNonNull(player, "player");
		if (!(player.level() instanceof ServerLevel level)) {
			return false;
		}
		if (!level.getServer().isSameThread()) {
			return false;
		}
		if (!Float.isFinite(strafe) || !Float.isFinite(forward)) {
			return false;
		}
		if (!eligible(player)) {
			CORE.clear(player.getUUID());
			return false;
		}
		return CORE.accept(player.getUUID(), strafe, forward, shift, control, player.getYRot(), level.getGameTime());
	}

	// 校验动作数据中的 motion 字段
	public static void validate(JsonObject motion, int duration) {
		Objects.requireNonNull(motion, "motion");
		if (duration <= 0) {
			throw new IllegalArgumentException("Action duration must be positive");
		}
		MotionConfig.parse(motion.deepCopy(), duration, MotionConfig.defaults());
	}

	// 配置动作外自由移动的默认参数
	public static void configure(JsonObject motion) {
		Objects.requireNonNull(motion, "motion");
		CORE.setDefaultConfig(MotionConfig.parse(motion.deepCopy(), Integer.MAX_VALUE, CORE.getDefaultConfig()));
	}

	// 动作启动时绑定 motion 段配置
	public static void bindAction(ServerPlayer player, long instanceId, int duration, JsonObject motion) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(motion, "motion");
		if (!(player.level() instanceof ServerLevel level) || !level.getServer().isSameThread()) {
			return;
		}
		MotionConfig config;
		try {
			config = MotionConfig.parse(motion.deepCopy(), duration, CORE.getDefaultConfig());
		} catch (RuntimeException exception) {
			MotionValue.LOGGER.error("Invalid motion data for action {}", instanceId, exception);
			CORE.endAction(player.getUUID(), instanceId, 0);
			return;
		}
		CORE.startAction(player.getUUID(), instanceId, duration, config, player.getYRot());
	}

	// 动作结束时解除绑定并按最终 tick 结算末段
	public static void unbindAction(ServerPlayer player, long instanceId, int finalTick) {
		Objects.requireNonNull(player, "player");
		CORE.endAction(player.getUUID(), instanceId, finalTick);
	}

	// 在世界 tick 末尾推进本世界现有运动状态
	public static void tick(ServerLevel level) {
		Objects.requireNonNull(level, "level");
		if (!level.getServer().isSameThread()) {
			return;
		}
		long gameTime = level.getGameTime();
		for (ServerPlayer player : level.players()) {
			UUID id = player.getUUID();
			MotionState state = CORE.state(id);
			if (state == null) {
				continue;
			}
			if (!eligible(player)) {
				CORE.clear(id);
				continue;
			}
			ActionSnapshot snapshot = ActionRuntimeApi.getSnapshot(player);
			MotionOutput output = CORE.tick(id, gameTime, player.getYRot(), snapshot.isActive(),
					snapshot.getInstanceId(), snapshot.getPhase(), snapshot.getTick(), player.onGround());
			AttachmentResult attached = updateAttachment(player, state);
			if (attached != null) {
				state.velocityX = 0.0D;
				state.velocityY = 0.0D;
				state.velocityZ = 0.0D;
				float yaw = attached.faceTarget ? attached.yaw
						: output.rotated ? output.yaw : player.getYRot();
				teleportPlayer(player, attached.position.x, attached.position.y, attached.position.z, yaw,
						player.getXRot());
				continue;
			}
			if (output.changed()) {
				applyMovement(player, output);
			}
		}
	}

	// 清理指定玩家的全部运动状态
	public static void clear(ServerPlayer player) {
		Objects.requireNonNull(player, "player");
		CORE.clear(player.getUUID());
	}

	// 清理全部玩家的运动状态
	public static void clearAll() {
		CORE.clearAll();
	}

	// 查询玩家当前是否受无敌帧保护
	public static boolean isInvulnerable(UUID playerId) {
		Objects.requireNonNull(playerId, "playerId");
		return CORE.isInvulnerable(playerId);
	}

	// 按服务端玩家查询无敌帧状态
	public static boolean isInvulnerable(ServerPlayer player) {
		Objects.requireNonNull(player, "player");
		return CORE.isInvulnerable(player.getUUID());
	}

	// 返回玩家当前附着的目标 UUID
	@Nullable
	public static UUID getAttachTarget(ServerPlayer player) {
		Objects.requireNonNull(player, "player");
		MotionState state = CORE.state(player.getUUID());
		if (state == null) {
			return null;
		}
		return state.attachTarget;
	}

	// 判断玩家当前是否附着于目标
	public static boolean isAttached(ServerPlayer player) {
		return getAttachTarget(player) != null;
	}

	// 检查玩家是否允许接受运动控制
	private static boolean eligible(ServerPlayer player) {
		if (!player.isAlive() || player.isRemoved() || player.isSpectator()) {
			return false;
		}
		if (!HuntingModeApi.isActive(player)) {
			return false;
		}
		if (player.isPassenger() || player.isSleeping()) {
			return false;
		}
		if (player.getAbilities().flying || player.isFallFlying() || player.isSwimming()) {
			return false;
		}
		return true;
	}

	// 更新附着目标并在有效时返回锚点
	private static @Nullable AttachmentResult updateAttachment(ServerPlayer player, MotionState state) {
		MotionConfig config = state.bound ? state.actionConfig : null;
		if (config == null || config.attach == null) {
			state.attachTarget = null;
			state.attachSearchDone = false;
			return null;
		}
		MotionConfig.Attach spec = config.attach;
		if (state.processedTick < 0 || !spec.contains(state.processedTick)) {
			state.attachTarget = null;
			state.attachSearchDone = false;
			return null;
		}
		if (state.attachTarget == null && !state.attachSearchDone) {
			LivingEntity selected = MotionAttachment.selectTarget(player, spec);
			if (selected == null) {
				state.attachSearchDone = true;
				return null;
			}
			state.attachTarget = selected.getUUID();
		}
		if (state.attachTarget == null) {
			return null;
		}
		Entity target = player.serverLevel().getEntity(state.attachTarget);
		if (!(target instanceof LivingEntity living) || !living.isAlive() || living.isRemoved()
				|| living.level() != player.level()) {
			state.attachTarget = null;
			state.attachSearchDone = true;
			return null;
		}
		if (player.distanceToSqr(living) > spec.maxDistance * spec.maxDistance) {
			state.attachTarget = null;
			state.attachSearchDone = true;
			return null;
		}
		Vec3 position = MotionAttachment.anchorPoint(living, spec);
		return new AttachmentResult(position, spec.faceTarget, yawToward(player, living));
	}

	// 计算玩家面向目标实体的水平朝向
	private static float yawToward(ServerPlayer player, LivingEntity target) {
		double dx = target.getX() - player.getX();
		double dz = target.getZ() - player.getZ();
		if (Math.abs(dx) <= 1.0E-6D && Math.abs(dz) <= 1.0E-6D) {
			return player.getYRot();
		}
		return MotionConfig.yawFromDirection(dx, dz);
	}

	// 按运动结果移动玩家并同步位置朝向
	private static void applyMovement(ServerPlayer player, MotionOutput output) {
		double beforeX = player.getX();
		double beforeY = player.getY();
		double beforeZ = player.getZ();
		boolean moved = Math.abs(output.deltaX) > 1.0E-6D || Math.abs(output.deltaY) > 1.0E-6D
				|| Math.abs(output.deltaZ) > 1.0E-6D;
		if (moved) {
			player.move(MoverType.SELF, new Vec3(output.deltaX, output.deltaY, output.deltaZ));
		}
		boolean changed = Math.abs(player.getX() - beforeX) > 1.0E-6D
				|| Math.abs(player.getY() - beforeY) > 1.0E-6D
				|| Math.abs(player.getZ() - beforeZ) > 1.0E-6D;
		if (changed || output.rotated) {
			teleportPlayer(player, player.getX(), player.getY(), player.getZ(), output.yaw, player.getXRot());
		}
	}

	// 将服务端位置与朝向同步给客户端
	private static void teleportPlayer(ServerPlayer player, double x, double y, double z, float yaw, float pitch) {
		if (player.hasDisconnected() || player.connection == null) {
			return;
		}
		player.setYRot(yaw);
		player.setYHeadRot(yaw);
		player.connection.teleport(x, y, z, yaw, pitch);
	}

	// 保存本次附着的世界位置与朝向
	private static class AttachmentResult {
		final Vec3 position;
		final boolean faceTarget;
		final float yaw;

		// 固定附着点及朝向模式
		private AttachmentResult(Vec3 position, boolean faceTarget, float yaw) {
			this.position = position;
			this.faceTarget = faceTarget;
			this.yaw = yaw;
		}
	}
}