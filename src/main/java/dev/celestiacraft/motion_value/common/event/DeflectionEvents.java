package dev.celestiacraft.motion_value.common.event;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.attack.DeflectionControl;
import dev.celestiacraft.motion_value.api.attack.SharpnessRuntime;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = MotionValue.MODID)
public class DeflectionEvents {
	private DeflectionEvents() {
	}

	// 手动退出仅结束反震，避免切换模式回满斩味
	@SubscribeEvent
	public static void deactivated(HuntingModeEvent.Deactivated event) {
		DeflectionControl.clear(event.getEntity());
	}

	// 卸载服务端实体后回收会话数据
	@SubscribeEvent
	public static void leave(EntityLeaveLevelEvent event) {
		if (!event.getLevel().isClientSide() && event.getEntity() instanceof LivingEntity actor) {
			DeflectionControl.clear(actor);
			SharpnessRuntime.clear(actor);
		}
	}

	// 生物死亡时清除其反震锁定
	@SubscribeEvent
	public static void onLivingDeath(LivingDeathEvent event) {
		if (!event.getEntity().level().isClientSide()) {
			DeflectionControl.clear(event.getEntity());
		}
	}

	// 玩家退出时清除其反震锁定
	@SubscribeEvent
	public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
		DeflectionControl.clear(event.getEntity());
	}

	// 玩家重生时清除其反震锁定
	@SubscribeEvent
	public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
		DeflectionControl.clear(event.getEntity());
	}

	// 玩家切换维度时清除其反震锁定
	@SubscribeEvent
	public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
		DeflectionControl.clear(event.getEntity());
	}

	// 服务器停止时清空全部反震状态
	@SubscribeEvent
	public static void onServerStopping(ServerStoppingEvent event) {
		DeflectionControl.clearAll();
		SharpnessRuntime.clearAll();
	}
}