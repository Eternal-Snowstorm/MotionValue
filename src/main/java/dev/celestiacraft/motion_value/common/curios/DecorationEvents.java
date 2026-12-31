package dev.celestiacraft.motion_value.common.curios;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.skill.SkillApi;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import top.theillusivec4.curios.api.event.CurioChangeEvent;
import top.theillusivec4.curios.api.event.SlotModifiersUpdatedEvent;

@Mod.EventBusSubscriber(modid = MotionValue.MODID)
public class DecorationEvents {
	private DecorationEvents() {
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void login(PlayerEvent.PlayerLoggedInEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			DecorationSlotManager.reconcile(player);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			DecorationSlotManager.reconcile(player);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			DecorationSlotManager.reconcile(player);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void reload(OnDatapackSyncEvent event) {
		if (event.getPlayer() != null) {
			return;
		}
		for (ServerPlayer player : event.getPlayers()) {
			DecorationSlotManager.reconcile(player);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void armor(LivingEquipmentChangeEvent event) {
		if (event.getEntity() instanceof ServerPlayer player && DecorationEventRules.reconcileOnArmorChange(event.getSlot())) {
			DecorationSlotManager.reconcile(player);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void curio(CurioChangeEvent event) {
		if (!(event.getEntity() instanceof ServerPlayer player)) {
			return;
		}
		String identifier = event.getIdentifier();
		if (DecorationEventRules.reconcileOnCurioChange(identifier)) {
			DecorationSlotManager.reconcile(player);
		} else if (DecorationEventRules.skillRefreshOnCurioChange(identifier)) {
			SkillApi.refresh(player);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void slots(SlotModifiersUpdatedEvent event) {
		if (event.getEntity() instanceof ServerPlayer player && DecorationEventRules.reconcileOnSlotModifiers(event.getTypes())) {
			DecorationSlotManager.reconcile(player);
		}
	}
}