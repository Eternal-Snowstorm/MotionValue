package dev.celestiacraft.motion_value.common.event;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.action.QuickUse;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeApi;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeEvent;
import dev.celestiacraft.motion_value.common.curios.HuntingWeaponSlot;
import dev.celestiacraft.motion_value.common.network.HuntingNetwork;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import top.theillusivec4.curios.api.event.CurioChangeEvent;

@Mod.EventBusSubscriber(modid = MotionValue.MODID)
public class HuntingEvents {
	private HuntingEvents() {
	}

	@SubscribeEvent
	public static void tick(TickEvent.PlayerTickEvent event) {
		if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer player) {
			HuntingModeApi.tick(player);
		}
	}

	@SubscribeEvent
	public static void change(CurioChangeEvent event) {
		if (HuntingWeaponSlot.SLOT.equals(event.getIdentifier()) && event.getEntity() instanceof ServerPlayer player) {
			HuntingModeApi.validateWeapon(player);
		}
	}

	@SubscribeEvent
	public static void reload(OnDatapackSyncEvent event) {
		for (ServerPlayer player : event.getPlayers()) {
			HuntingNetwork.weapons(player);
			if (event.getPlayer() == null) {
				HuntingModeApi.validateWeapon(player);
				HuntingModeApi.sync(player);
			}
		}
	}

	@SubscribeEvent
	public static void tracking(PlayerEvent.StartTracking event) {
		if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof ServerPlayer target) {
			HuntingNetwork.tracking(viewer, target);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void death(LivingDeathEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			HuntingModeApi.reset(player, HuntingModeEvent.Exit.DEATH);
		}
	}

	@SubscribeEvent
	public static void login(PlayerEvent.PlayerLoggedInEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			HuntingModeApi.reset(player, HuntingModeEvent.Exit.LOGOUT);
		}
	}

	@SubscribeEvent
	public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			HuntingModeApi.reset(player, HuntingModeEvent.Exit.LOGOUT);
		}
	}

	@SubscribeEvent
	public static void clone(PlayerEvent.Clone event) {
		if (event.getOriginal() instanceof ServerPlayer player) {
			HuntingModeApi.reset(player, HuntingModeEvent.Exit.LOGOUT);
		}
	}

	@SubscribeEvent
	public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			HuntingModeApi.reset(player, HuntingModeEvent.Exit.RESPAWN);
		}
	}

	@SubscribeEvent
	public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			HuntingModeApi.reset(player, HuntingModeEvent.Exit.DIMENSION);
		}
	}

	@SubscribeEvent
	public static void attack(AttackEntityEvent event) {
		if (HuntingModeApi.isActive(event.getEntity())) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent
	public static void use(LivingEntityUseItemEvent.Start event) {
		if (event.getEntity() instanceof Player player && HuntingModeApi.isActive(player)
				&& !QuickUse.isQuickUseStart(player, event.getItem())) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent
	public static void interact(PlayerInteractEvent event) {
		if (event.isCancelable() && HuntingModeApi.isActive(event.getEntity())) {
			event.setCanceled(true);
		}
	}
}