package dev.celestiacraft.motion_value.common.event;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.feedback.FeedbackService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = MotionValue.MODID)
public class FeedbackEvents {
	private FeedbackEvents() {
	}

	// 登录或重连时开启新的反馈 epoch
	@SubscribeEvent
	public static void login(PlayerEvent.PlayerLoggedInEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			FeedbackService.onLogin(player);
		}
	}

	// 退出时丢弃状态, 断线期间不补发
	@SubscribeEvent
	public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			FeedbackService.onLogout(player);
		}
	}

	// 停服时清空全部玩家的反馈状态
	@SubscribeEvent
	public static void stopping(ServerStoppingEvent event) {
		FeedbackService.clearAll();
	}
}