package dev.celestiacraft.motion_value.common.event;

import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.action.MotionControl;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = MotionValue.MODID)
public class MotionEvents {
	private MotionEvents() {
	}

	// 动作启动时读取定义中的 motion 配置
	@SubscribeEvent
	public static void started(ActionStartedEvent event) {
		if (!(event.getContext().getActor() instanceof ServerPlayer player)) {
			return;
		}
		JsonObject data = event.getContext().getDefinition().getAction().getData();
		if (!data.has("motion") || !data.get("motion").isJsonObject()) {
			return;
		}
		int duration = event.getContext().getDefinition().getAction().getDuration();
		MotionControl.bindAction(player, event.getContext().getInstanceId(), duration,
				data.getAsJsonObject("motion"));
	}

	// 动作正常完成时结算剩余位移并解除绑定
	@SubscribeEvent
	public static void ended(ActionEndedEvent event) {
		if (event.getContext().getActor() instanceof ServerPlayer player) {
			MotionControl.unbindAction(player, event.getContext().getInstanceId(), event.getSnapshot().getTick());
		}
	}

	// 动作被打断时丢弃剩余位移并解除绑定
	@SubscribeEvent
	public static void interrupted(ActionInterruptedEvent event) {
		if (event.getContext().getActor() instanceof ServerPlayer player) {
			MotionControl.unbindAction(player, event.getContext().getInstanceId(), 0);
		}
	}

	// 在动作推进之后执行本世界的运动 tick
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void tick(TickEvent.LevelTickEvent event) {
		if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level) {
			MotionControl.tick(level);
		}
	}

	// 退出狩猎模式时清理全部运动状态
	@SubscribeEvent
	public static void hunting(HuntingModeEvent.Deactivated event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			MotionControl.clear(player);
		}
	}

	// 玩家死亡时清理运动状态
	@SubscribeEvent
	public static void death(LivingDeathEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			MotionControl.clear(player);
		}
	}

	// 退出登录时清理运动状态
	@SubscribeEvent
	public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			MotionControl.clear(player);
		}
	}

	// 登录时清除可能残留的运动状态
	@SubscribeEvent
	public static void login(PlayerEvent.PlayerLoggedInEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			MotionControl.clear(player);
		}
	}

	// 复制玩家数据时清理旧实例状态
	@SubscribeEvent
	public static void clone(PlayerEvent.Clone event) {
		if (event.getOriginal() instanceof ServerPlayer original) {
			MotionControl.clear(original);
		}
		if (event.getEntity() instanceof ServerPlayer player) {
			MotionControl.clear(player);
		}
	}

	// 重生时清理运动状态
	@SubscribeEvent
	public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			MotionControl.clear(player);
		}
	}

	// 切换维度时清理运动状态
	@SubscribeEvent
	public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			MotionControl.clear(player);
		}
	}

	// 停服时清理全部运动状态
	@SubscribeEvent
	public static void stopping(ServerStoppingEvent event) {
		MotionControl.clearAll();
	}
}