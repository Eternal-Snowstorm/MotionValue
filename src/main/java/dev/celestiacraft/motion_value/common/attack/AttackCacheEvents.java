package dev.celestiacraft.motion_value.common.attack;

import dev.celestiacraft.motion_value.MotionValue;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = MotionValue.MODID)
public class AttackCacheEvents {
	private AttackCacheEvents() {
	}

	// 世界 tick 推进结束后释放本 tick 的候选实体缓存
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onLevelTick(TickEvent.LevelTickEvent event) {
		if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level) {
			AttackDispatcher.clearEntityCacheFor(level);
		}
	}

	// 服务端停止时清空全部缓存
	@SubscribeEvent
	public static void onServerStopping(ServerStoppingEvent event) {
		AttackDispatcher.clearEntityCache();
	}
}