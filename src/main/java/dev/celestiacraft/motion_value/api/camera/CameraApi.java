package dev.celestiacraft.motion_value.api.camera;

import dev.celestiacraft.motion_value.api.action.ActionSnapshot;
import dev.celestiacraft.motion_value.common.network.CameraNetwork;
import lombok.Getter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public class CameraApi {
	private static final CameraRuntime RUNTIME = new CameraRuntime();

	private CameraApi() {
	}

	// 查询当前动作或本地效果是否需要采样
	public static boolean active(@Nullable ActionSnapshot action) {
		return RUNTIME.active(action);
	}

	// 只覆盖指定动作实例，传入空引用恢复招式声明
	public static boolean bindAction(ActionSnapshot action, @Nullable ResourceLocation track, double strength) {
		return RUNTIME.bindAction(action, track, strength);
	}

	// 返回最近一次合成的只读样本
	public static CameraSample snapshot() {
		return RUNTIME.snapshot();
	}

	// 合成当前帧相机贡献, 不修改任何游戏状态
	public static CameraSample frame(@Nullable CameraContext context, double nowSeconds, double dtSeconds,
			double shakeStrength) {
		return RUNTIME.frame(context, nowSeconds, dtSeconds, shakeStrength);
	}

	// 清空所有瞬态相机效果与句柄
	public static void clear() {
		RUNTIME.clear();
	}

	// 接收服务端语义提示的震动或命中冲击
	public static void receive(@Nullable ResourceLocation source, @Nullable ResourceLocation preset,
			@Nullable Vec3 origin, double strength, boolean impact) {
		RUNTIME.receive(source, preset, origin, strength, impact);
	}

	// 返回当前未包含暂停时长的真实秒
	public static double now() {
		return RUNTIME.nowSeconds();
	}

	// 暂停或恢复相机真实时钟与积分
	public static void pause(boolean paused) {
		RUNTIME.pause(paused);
	}

	// 查询相机是否处于暂停状态
	public static boolean isPaused() {
		return RUNTIME.isPaused();
	}

	// 在本地显式触发一次震动预设
	public static void shake(@Nullable ResourceLocation source, @Nullable ResourceLocation preset,
			@Nullable Vec3 origin, double strength) {
		RUNTIME.triggerShake(source, preset, origin, strength, false);
	}

	// 以预设 id 同时作为来源触发震动
	public static void shake(ResourceLocation preset, double strength) {
		shake(preset, preset, null, strength);
	}

	// 在本地显式触发一次命中冲击
	public static void impact(@Nullable ResourceLocation source, @Nullable ResourceLocation preset,
			@Nullable Vec3 origin, double strength) {
		RUNTIME.triggerShake(source, preset, origin, strength, true);
	}

	// 以预设 id 同时作为来源触发命中冲击
	public static void impact(ResourceLocation preset, double strength) {
		impact(preset, preset, null, strength);
	}

	// 播放一次性镜头轨道并获得令牌句柄
	public static TrackHandle playTrack(@Nullable ResourceLocation trackId, double strength) {
		return RUNTIME.playTrack(trackId, strength, RUNTIME.nowSeconds());
	}

	// 以中性强度播放一次性镜头轨道
	public static TrackHandle playTrack(@Nullable ResourceLocation trackId) {
		return playTrack(trackId, 1.0D);
	}

	// 取消一次性轨道句柄, 返回是否成功移除
	public static boolean stopTrack(@Nullable TrackHandle handle) {
		return RUNTIME.stopTrack(handle);
	}

	// 按轨道 id 停止全部一次性实例
	public static boolean stopTrack(@Nullable ResourceLocation trackId) {
		return RUNTIME.stopTrack(trackId);
	}

	// 查询指定一次性轨道是否仍在活动
	public static boolean isTrackActive(@Nullable ResourceLocation trackId) {
		return RUNTIME.isTrackActive(trackId);
	}

	// 查询是否存在任何活动一次性轨道
	public static boolean hasActiveTracks() {
		return RUNTIME.hasActiveTracks();
	}

	// 查询是否存在活动震动实例
	public static boolean shaking() {
		return RUNTIME.hasActiveShakes();
	}

	// 添加带令牌的焦点绑定句柄
	public static FocusHandle focus(@Nullable Vec3 target, double weight) {
		return RUNTIME.focus(target, weight);
	}

	// 取消焦点绑定, 返回是否成功移除
	public static boolean clearFocus(@Nullable FocusHandle handle) {
		return RUNTIME.clearFocus(handle);
	}

	// 添加带令牌的视角偏移约束句柄
	public static AngleHandle limitAngles(double minYaw, double maxYaw, double minPitch, double maxPitch) {
		return RUNTIME.limitAngles(minYaw, maxYaw, minPitch, maxPitch);
	}

	// limitAngles 的语义别名
	public static AngleHandle constrainAngles(double minYaw, double maxYaw, double minPitch, double maxPitch) {
		return limitAngles(minYaw, maxYaw, minPitch, maxPitch);
	}

	// 取消视角偏移约束, 返回是否成功移除
	public static boolean clearAngleLimit(@Nullable AngleHandle handle) {
		return RUNTIME.clearAngleLimit(handle);
	}

	// 向世界范围内玩家发送语义相机提示
	public static void send(ServerLevel level, Vec3 origin, double radius, ResourceLocation source,
			ResourceLocation preset, double strength, boolean impact) {
		CameraNetwork.send(level, origin, radius, source, preset, strength, impact);
	}

	// 向指定玩家发送语义相机提示
	public static void send(ServerPlayer player, Vec3 origin, ResourceLocation source,
			ResourceLocation preset, double strength, boolean impact) {
		CameraNetwork.send(player, origin, source, preset, strength, impact);
	}

	public static class TrackHandle {
		final CameraRuntime owner;
		@Getter
		private final long token;
		@Getter
		private final @Nullable ResourceLocation trackId;

		// 保存一次性轨道令牌与轨道引用
		TrackHandle(CameraRuntime owner, long token, @Nullable ResourceLocation trackId) {
			this.owner = owner;
			this.token = token;
			this.trackId = trackId;
		}

		// 判断句柄当前是否仍可操作
		public boolean isValid() {
			return token != 0L && owner.isTrackHandleValid(token);
		}

		// 取消该句柄对应的一次性轨道
		public boolean cancel() {
			return owner.stopTrack(this);
		}
	}

	public static class FocusHandle {
		final CameraRuntime owner;
		@Getter
		private final long token;

		// 保存焦点绑定令牌
		FocusHandle(CameraRuntime owner, long token) {
			this.owner = owner;
			this.token = token;
		}

		// 判断焦点句柄是否仍然有效
		public boolean isValid() {
			return token != 0L && owner.isFocusHandleValid(token);
		}

		// 取消该焦点绑定
		public boolean cancel() {
			return owner.clearFocus(this);
		}
	}

	public static class AngleHandle {
		final CameraRuntime owner;
		@Getter
		private final long token;

		// 保存角度约束令牌
		AngleHandle(CameraRuntime owner, long token) {
			this.owner = owner;
			this.token = token;
		}

		// 判断角度约束句柄是否仍然有效
		public boolean isValid() {
			return token != 0L && owner.isAngleHandleValid(token);
		}

		// 取消该角度约束绑定
		public boolean cancel() {
			return owner.clearAngleLimit(this);
		}
	}
}