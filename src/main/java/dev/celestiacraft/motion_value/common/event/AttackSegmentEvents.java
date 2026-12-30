package dev.celestiacraft.motion_value.common.event;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.attack.AttackSegmentRuntime;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = MotionValue.MODID)
public class AttackSegmentEvents {
	// 玩家死亡时清除其在所有活动攻击段中的记录
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onLivingDeath(LivingDeathEvent event) {
		clearServerPlayer(event.getEntity());
	}

	// 死亡后重生时再次清理，跳过通关返回主世界
	@SubscribeEvent
	public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
		if (!event.isEndConquered()) {
			clearServerPlayer(event.getEntity());
		}
	}

	// 玩家退出时清除其在所有活动攻击段中的记录
	@SubscribeEvent
	public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
		clearServerPlayer(event.getEntity());
	}

	// 玩家登录或重连时清除其在所有活动攻击段中的残留记录
	@SubscribeEvent
	public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
		clearServerPlayer(event.getEntity());
	}

	// 仅处理逻辑服务端玩家, 调用运行时清除目标记录
	private static void clearServerPlayer(Entity entity) {
		if (!(entity instanceof ServerPlayer)) {
			return;
		}
		AttackSegmentRuntime.clearTargetFromAllActiveSegments(entity.getUUID());
	}
}