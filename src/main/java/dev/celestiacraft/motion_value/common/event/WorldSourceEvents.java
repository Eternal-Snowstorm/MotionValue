package dev.celestiacraft.motion_value.common.event;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.common.attack.WorldSources;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = MotionValue.MODID)
public class WorldSourceEvents {
	private WorldSourceEvents() {
	}

	// 世界 tick 开始时记录推进边界
	@SubscribeEvent
	public static void levelTickStart(TickEvent.LevelTickEvent event) {
		if (event.phase != TickEvent.Phase.START) {
			return;
		}
		if (event.level instanceof ServerLevel level) {
			WorldSources.beginTick(level);
		}
	}

	// 世界 tick 结束时推进来源并同步
	@SubscribeEvent
	public static void levelTickEnd(TickEvent.LevelTickEvent event) {
		if (event.phase != TickEvent.Phase.END) {
			return;
		}
		if (event.level instanceof ServerLevel level) {
			WorldSources.tick(level);
		}
	}

	// 世界卸载时清理该世界的来源
	@SubscribeEvent
	public static void unload(LevelEvent.Unload event) {
		if (event.getLevel() instanceof ServerLevel level) {
			WorldSources.unload(level);
		}
	}

	// 停服时清理全部来源与跟踪状态
	@SubscribeEvent
	public static void serverStopping(ServerStoppingEvent event) {
		WorldSources.clearAll();
	}

	// 玩家登录后清理残留并补发附近来源
	@SubscribeEvent
	public static void login(PlayerEvent.PlayerLoggedInEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			WorldSources.handlePlayerLogin(player);
		}
	}

	// 玩家退出时清理其来源与跟踪状态
	@SubscribeEvent
	public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			WorldSources.handlePlayerLogout(player);
		}
	}

	// 玩家切维度时清理旧来源并重建同步
	@SubscribeEvent
	public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			WorldSources.handlePlayerChangedDimension(player);
		}
	}

	// 玩家重生后清空旧镜像并补发附近来源
	@SubscribeEvent
	public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			WorldSources.handlePlayerRespawn(player);
		}
	}

	// 仅清理离开世界的生物实体来源
	@SubscribeEvent
	public static void entityLeave(EntityLeaveLevelEvent event) {
		if (!(event.getLevel() instanceof ServerLevel)) {
			return;
		}
		if (event.getEntity() instanceof LivingEntity living) {
			WorldSources.cleanupEntity(living);
		}
	}
}