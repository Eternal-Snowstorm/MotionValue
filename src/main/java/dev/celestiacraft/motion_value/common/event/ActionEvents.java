package dev.celestiacraft.motion_value.common.event;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.action.ActionInterruptReason;
import dev.celestiacraft.motion_value.api.action.ActionRuntimeApi;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeEvent;
import dev.celestiacraft.motion_value.common.network.ActionNetwork;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

@Mod.EventBusSubscriber(modid = MotionValue.MODID)
public class ActionEvents {
	private ActionEvents() {
	}

	// 服务端世界 tick 末尾推进对应世界的动作
	@SubscribeEvent
	public static void tick(TickEvent.LevelTickEvent event) {
		if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level) {
			ActionRuntimeApi.tick(level);
		}
	}

	// 死亡时清理生物或玩家的动作与冷却
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void death(LivingDeathEvent event) {
		if (event.getEntity().level() instanceof ServerLevel) {
			ActionRuntimeApi.clear(event.getEntity(), ActionInterruptReason.DEAD);
		}
	}

	// 退出登录时清理玩家动作状态
	@SubscribeEvent
	public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			ActionRuntimeApi.clear(player, ActionInterruptReason.LOGOUT);
		}
	}

	// 登录时清除可能残留的旧状态
	@SubscribeEvent
	public static void login(PlayerEvent.PlayerLoggedInEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			ActionRuntimeApi.clear(player, ActionInterruptReason.LOGOUT);
		}
	}

	// 复制玩家数据时清理旧实体状态
	@SubscribeEvent
	public static void clone(PlayerEvent.Clone event) {
		if (event.getOriginal() instanceof ServerPlayer player) {
			ActionRuntimeApi.clear(player, ActionInterruptReason.LOGOUT);
		}
	}

	// 重生时清理玩家动作状态
	@SubscribeEvent
	public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			ActionRuntimeApi.clear(player, ActionInterruptReason.RESPAWN);
		}
	}

	// 切换维度时清理玩家动作状态
	@SubscribeEvent
	public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			ActionRuntimeApi.clear(player, ActionInterruptReason.DIMENSION);
		}
	}

	// 狩猎模式退出时取消动作, 手动退出保留冷却
	@SubscribeEvent
	public static void hunting(HuntingModeEvent.Deactivated event) {
		if (!(event.getEntity() instanceof ServerPlayer player)) {
			return;
		}
		if (event.getReason() == HuntingModeEvent.Exit.MANUAL) {
			ActionRuntimeApi.interrupt(player, ActionInterruptReason.HUNTING_DEACTIVATED);
			return;
		}
		ActionRuntimeApi.clear(player, exitReason(event.getReason()));
	}

	// 停服时清理全部动作与冷却
	@SubscribeEvent
	public static void stopping(ServerStoppingEvent event) {
		ActionRuntimeApi.clearAll(ActionInterruptReason.SERVER_STOPPING);
	}

	// 将狩猎模式退出原因转换为动作中断原因
	private static ActionInterruptReason exitReason(HuntingModeEvent.Exit reason) {
		switch (reason) {
			case WEAPON_CHANGED:
			case INVALID_WEAPON:
				return ActionInterruptReason.INVALID_WEAPON;
			case DEATH:
				return ActionInterruptReason.DEAD;
			case RESPAWN:
				return ActionInterruptReason.RESPAWN;
			case DIMENSION:
				return ActionInterruptReason.DIMENSION;
			case LOGOUT:
				return ActionInterruptReason.LOGOUT;
			default:
				return ActionInterruptReason.CLEARED;
		}
	}

	@Mod.EventBusSubscriber(modid = MotionValue.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
	public static class ModBus {
		// 公共初始化阶段注册动作网络通道
		@SubscribeEvent
		public static void setup(FMLCommonSetupEvent event) {
			event.enqueueWork(ActionNetwork::register);
		}
	}
}