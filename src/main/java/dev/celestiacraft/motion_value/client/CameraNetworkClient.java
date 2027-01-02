package dev.celestiacraft.motion_value.client;

import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.camera.CameraApi;
import dev.celestiacraft.motion_value.api.camera.CameraRegistry;
import dev.celestiacraft.motion_value.common.network.CameraSyncState;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

@Mod.EventBusSubscriber(modid = MotionValue.MODID, value = Dist.CLIENT)
public class CameraNetworkClient {
	private static final CameraSyncState STATE = new CameraSyncState();

	private CameraNetworkClient() {
	}

	// 按独立序号接受相机语义提示
	public static synchronized void acceptCue(long sequence, @Nullable ResourceLocation source,
			@Nullable ResourceLocation preset, @Nullable Vec3 origin, double strength, boolean impact) {
		if (source == null || preset == null || !isFinite(origin)) {
			return;
		}
		if (!Double.isFinite(strength)) {
			return;
		}
		if (!STATE.acceptCue(sequence)) {
			return;
		}
		try {
			CameraApi.receive(source, preset, origin, strength, impact);
		} catch (RuntimeException error) {
			MotionValue.LOGGER.warn("Failed to apply camera cue", error);
		}
	}

	// 按版本接受客户端相机数据覆盖
	public static synchronized void acceptData(long revision, @Nullable Map<ResourceLocation, JsonObject> tracks,
			@Nullable Map<ResourceLocation, JsonObject> shakes) {
		if (tracks == null || shakes == null) {
			return;
		}
		if (!STATE.acceptData(revision)) {
			return;
		}
		try {
			CameraRegistry.reload(tracks, shakes);
		} catch (RuntimeException error) {
			MotionValue.LOGGER.warn("Failed to apply camera data", error);
		}
	}

	// 清理连接级序号、版本与客户端数据覆盖
	public static synchronized void resetConnection() {
		STATE.reset();
		try {
			CameraRegistry.reload(Map.of(), Map.of());
		} catch (RuntimeException error) {
			MotionValue.LOGGER.warn("Failed to clear camera data", error);
		}
	}

	// 退出服务器时清理连接状态与覆盖
	@SubscribeEvent
	public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
		resetConnection();
	}

	// 登录新服务器前清理旧连接状态与覆盖
	@SubscribeEvent
	public static void login(ClientPlayerNetworkEvent.LoggingIn event) {
		resetConnection();
	}

	// 判断位置是否为有限坐标
	private static boolean isFinite(@Nullable Vec3 position) {
		if (position == null) {
			return false;
		}
		return Double.isFinite(position.x) && Double.isFinite(position.y) && Double.isFinite(position.z);
	}
}