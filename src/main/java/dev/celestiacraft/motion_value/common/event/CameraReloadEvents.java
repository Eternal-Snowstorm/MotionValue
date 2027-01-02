package dev.celestiacraft.motion_value.common.event;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.common.network.CameraNetwork;
import lombok.Getter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

@Mod.EventBusSubscriber(modid = MotionValue.MODID)
public class CameraReloadEvents extends SimplePreparableReloadListener<CameraReloadEvents.Data> {
	static final String TRACKS_PATH = MotionValue.MODID + "/camera/tracks";
	static final String SHAKES_PATH = MotionValue.MODID + "/camera/shakes";
	private static final Gson GSON = new Gson();

	// 数据包重载时注册相机原始数据监听器
	@SubscribeEvent
	public static void register(AddReloadListenerEvent event) {
		event.addListener(new CameraReloadEvents());
	}

	// 数据包同步时向目标玩家补发相机原始数据
	@SubscribeEvent
	public static void sync(OnDatapackSyncEvent event) {
		for (ServerPlayer player : event.getPlayers()) {
			CameraNetwork.sendServerData(player);
		}
	}

	// 停服时清空服务端相机原始数据状态
	@SubscribeEvent
	public static void stopping(ServerStoppingEvent event) {
		CameraNetwork.resetServer();
	}

	// 扫描轨道与震动目录的原始 JSON 元素
	@Override
	protected Data prepare(ResourceManager manager, ProfilerFiller profiler) {
		Map<ResourceLocation, JsonElement> rawTracks = new LinkedHashMap<>();
		Map<ResourceLocation, JsonElement> rawShakes = new LinkedHashMap<>();
		SimpleJsonResourceReloadListener.scanDirectory(manager, TRACKS_PATH, GSON, rawTracks);
		SimpleJsonResourceReloadListener.scanDirectory(manager, SHAKES_PATH, GSON, rawShakes);
		return buildData(rawTracks, rawShakes);
	}

	// 只保存定义，统一在数据包同步事件下发
	@Override
	protected void apply(Data data, ResourceManager manager, ProfilerFiller profiler) {
		CameraNetwork.replaceServerData(data.getTracks(), data.getShakes());
	}

	// 构建只含 JSON 对象的原始数据容器
	static Data buildData(Map<ResourceLocation, JsonElement> rawTracks,
			Map<ResourceLocation, JsonElement> rawShakes) {
		return new Data(objectsOnly(rawTracks, "tracks"), objectsOnly(rawShakes, "shakes"));
	}

	// 仅保留 JSON 对象条目并跳过非对象
	static Map<ResourceLocation, JsonObject> objectsOnly(Map<ResourceLocation, JsonElement> raw, String label) {
		Map<ResourceLocation, JsonObject> result = new LinkedHashMap<>();
		if (raw == null) {
			return Collections.unmodifiableMap(result);
		}
		for (Map.Entry<ResourceLocation, JsonElement> entry : raw.entrySet()) {
			ResourceLocation id = entry.getKey();
			JsonElement element = entry.getValue();
			if (id == null) {
				MotionValue.LOGGER.error("Skipping camera {} entry with null id", label);
				continue;
			}
			if (element == null || !element.isJsonObject()) {
				MotionValue.LOGGER.error("Skipping camera {} entry {}: expected JSON object", label, id);
				continue;
			}
			result.put(id, element.getAsJsonObject());
		}
		return Collections.unmodifiableMap(result);
	}

	@Getter
	static class Data {
		private final Map<ResourceLocation, JsonObject> tracks;
		private final Map<ResourceLocation, JsonObject> shakes;

		// 保存轨道与震动原始对象映射
		private Data(Map<ResourceLocation, JsonObject> tracks, Map<ResourceLocation, JsonObject> shakes) {
			this.tracks = tracks;
			this.shakes = shakes;
		}
	}
}