package dev.celestiacraft.motion_value.common.event;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.action.QuickUse;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = MotionValue.MODID)
public class QuickUseEvents {
	private QuickUseEvents() {
	}

	// 世界 tick 末尾推进快捷持续使用倒计时
	@SubscribeEvent
	public static void tick(TickEvent.PlayerTickEvent event) {
		if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer player) {
			QuickUse.tick(player);
		}
	}

	// 狩猎模式退出时停止快捷持续使用
	@SubscribeEvent
	public static void deactivated(HuntingModeEvent.Deactivated event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			QuickUse.clear(player);
		}
	}

	// 死亡时清理快捷持续使用状态
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void death(LivingDeathEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			QuickUse.clear(player);
		}
	}

	// 退出登录时停止快捷持续使用
	@SubscribeEvent
	public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			QuickUse.clear(player);
		}
	}

	// 登录时清理可能残留的快捷使用状态
	@SubscribeEvent
	public static void login(PlayerEvent.PlayerLoggedInEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			QuickUse.clear(player);
		}
	}

	// 玩家数据复制时清理旧实例的快捷使用状态
	@SubscribeEvent
	public static void clone(PlayerEvent.Clone event) {
		if (event.getOriginal() instanceof ServerPlayer player) {
			QuickUse.clear(player);
		}
	}

	// 重生时停止快捷持续使用
	@SubscribeEvent
	public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			QuickUse.clear(player);
		}
	}

	// 切换维度时停止快捷持续使用
	@SubscribeEvent
	public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			QuickUse.clear(player);
		}
	}

	// 停服前停止所有在线玩家的快捷持续使用
	@SubscribeEvent
	public static void stopping(ServerStoppingEvent event) {
		for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
			QuickUse.clear(player);
		}
	}
}