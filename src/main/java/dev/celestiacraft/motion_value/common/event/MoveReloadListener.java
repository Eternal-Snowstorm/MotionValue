package dev.celestiacraft.motion_value.common.event;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.move.MoveRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.LinkedHashMap;
import java.util.Map;

@Mod.EventBusSubscriber(modid = MotionValue.MODID)
public class MoveReloadListener extends SimplePreparableReloadListener<MoveReloadListener.Data> {
	private static final Gson GSON = new Gson();

	@SubscribeEvent
	public static void register(AddReloadListenerEvent event) {
		event.addListener(new MoveReloadListener());
	}

	// 一次重载读取两个目录，命名空间与相对路径共同确定 id
	@Override
	protected Data prepare(ResourceManager manager, ProfilerFiller profiler) {
		Data data = new Data();
		SimpleJsonResourceReloadListener.scanDirectory(manager, MotionValue.MODID + "/attackers", GSON, data.attackers);
		SimpleJsonResourceReloadListener.scanDirectory(manager, MotionValue.MODID + "/moves", GSON, data.moves);
		return data;
	}

	@Override
	protected void apply(Data data, ResourceManager manager, ProfilerFiller profiler) {
		MoveRegistry.INSTANCE.reload(data.attackers, data.moves, MotionValue.LOGGER::error);
	}

	static class Data {
		private final Map<ResourceLocation, JsonElement> attackers = new LinkedHashMap<>();
		private final Map<ResourceLocation, JsonElement> moves = new LinkedHashMap<>();
	}
}