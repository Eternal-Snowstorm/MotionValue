package dev.celestiacraft.motion_value.common.event;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.action.PerformanceControl;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = MotionValue.MODID)
public class PerformanceEvents {
	private PerformanceEvents() {
	}

	// 动作启动成功后记录世界模式普通攻击的音符
	@SubscribeEvent
	public static void started(ActionStartedEvent event) {
		if (event.getContext().getActor() instanceof ServerPlayer player) {
			PerformanceControl.onActionStarted(player, event.getContext().getMoveId(),
					event.getContext().getInstanceId(), event.getContext().getInputId());
		}
	}

	// 动作正常结束时退出演奏状态
	@SubscribeEvent
	public static void ended(ActionEndedEvent event) {
		if (event.getContext().getActor() instanceof ServerPlayer player) {
			PerformanceControl.onActionEnded(player, event.getContext().getMoveId(),
					event.getContext().getInstanceId());
		}
	}

	// 动作被打断时退出演奏状态
	@SubscribeEvent
	public static void interrupted(ActionInterruptedEvent event) {
		if (event.getContext().getActor() instanceof ServerPlayer player) {
			PerformanceControl.onActionInterrupted(player, event.getContext().getMoveId(),
					event.getContext().getInstanceId());
		}
	}

	// 狩猎模式退出时清除演奏会话
	@SubscribeEvent
	public static void deactivated(HuntingModeEvent.Deactivated event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			PerformanceControl.clear(player);
		}
	}

	// 死亡时清除演奏会话
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void death(LivingDeathEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			PerformanceControl.clear(player);
		}
	}

	// 退出登录时清除演奏会话
	@SubscribeEvent
	public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			PerformanceControl.clear(player);
		}
	}

	// 登录时清理可能残留的演奏会话
	@SubscribeEvent
	public static void login(PlayerEvent.PlayerLoggedInEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			PerformanceControl.clear(player);
		}
	}

	// 玩家数据复制时清理旧实例的演奏会话
	@SubscribeEvent
	public static void clone(PlayerEvent.Clone event) {
		if (event.getOriginal() instanceof ServerPlayer player) {
			PerformanceControl.clear(player);
		}
	}

	// 重生时清除演奏会话
	@SubscribeEvent
	public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			PerformanceControl.clear(player);
		}
	}

	// 切换维度时清除演奏会话
	@SubscribeEvent
	public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			PerformanceControl.clear(player);
		}
	}

	// 停服前清除全部在线玩家的演奏会话
	@SubscribeEvent
	public static void stopping(ServerStoppingEvent event) {
		for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
			PerformanceControl.clear(player);
		}
	}
}