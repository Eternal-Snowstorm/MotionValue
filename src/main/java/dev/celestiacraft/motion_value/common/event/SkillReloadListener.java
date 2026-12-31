package dev.celestiacraft.motion_value.common.event;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.skill.SkillApi;
import dev.celestiacraft.motion_value.api.skill.SkillRegistry;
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
public class SkillReloadListener extends SimplePreparableReloadListener<SkillReloadListener.Data> {
	private static final Gson GSON = new Gson();

	@SubscribeEvent
	public static void register(AddReloadListenerEvent event) {
		event.addListener(new SkillReloadListener());
	}

	// 技能数据包使用与招式相同目录约定
	@Override
	protected Data prepare(ResourceManager manager, ProfilerFiller profiler) {
		Data data = new Data();
		SimpleJsonResourceReloadListener.scanDirectory(manager, MotionValue.MODID + "/skills", GSON, data.skills);
		return data;
	}

	// 重载后重建定义并重算在线玩家
	@Override
	protected void apply(Data data, ResourceManager manager, ProfilerFiller profiler) {
		SkillRegistry.reload(data.skills, MotionValue.LOGGER::error);
		SkillApi.refreshAll();
	}

	static class Data {
		private final Map<ResourceLocation, JsonElement> skills = new LinkedHashMap<>();
	}
}