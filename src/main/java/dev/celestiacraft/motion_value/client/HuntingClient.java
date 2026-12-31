package dev.celestiacraft.motion_value.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeApi;
import dev.celestiacraft.motion_value.common.curios.HuntingWeaponSlot;
import dev.celestiacraft.motion_value.common.network.HuntingNetwork;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.Set;

@Mod.EventBusSubscriber(modid = MotionValue.MODID, value = Dist.CLIENT)
public class HuntingClient {
	private static final KeyMapping TOGGLE = new KeyMapping("key.motion_value.hunting_mode", KeyConflictContext.IN_GAME,
			InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, "key.categories.motion_value");
	private static boolean pressed;

	private HuntingClient() {
	}

	@Mod.EventBusSubscriber(modid = MotionValue.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
	public static class Keys {
		@SubscribeEvent
		public static void register(RegisterKeyMappingsEvent event) {
			event.register(TOGGLE);
		}
	}

	@SubscribeEvent
	public static void tick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) {
			return;
		}
		Minecraft game = Minecraft.getInstance();
		boolean clicked = false;
		while (TOGGLE.consumeClick()) {
			clicked = true;
		}
		if (clicked && !pressed && game.player != null && game.screen == null) {
			HuntingNetwork.toggle();
		}
		pressed = TOGGLE.isDown();
	}

	@SubscribeEvent
	public static void interaction(InputEvent.InteractionKeyMappingTriggered event) {
		if ((event.isAttack() || event.isUseItem()) && active()) {
			event.setSwingHand(false);
			event.setCanceled(true);
		}
	}

	@SubscribeEvent
	public static void scroll(InputEvent.MouseScrollingEvent event) {
		if (active() && Minecraft.getInstance().screen == null) {
			event.setCanceled(true);
		}
	}

	private static boolean active() {
		Player player = Minecraft.getInstance().player;
		return player != null && HuntingModeApi.isActive(player);
	}

	public static void mode(int entityId, boolean active) {
		Minecraft game = Minecraft.getInstance();
		if (game.level != null && game.level.getEntity(entityId) instanceof Player player) {
			HuntingModeApi.clientMode(player, active);
		}
	}

	public static void state(CompoundTag data) {
		Player player = Minecraft.getInstance().player;
		if (player != null && data != null) {
			HuntingModeApi.clientState(player, data);
		}
	}

	@SubscribeEvent
	public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
		pressed = false;
		HuntingWeaponSlot.updateClient(Set.of());
		if (event.getPlayer() != null) {
			HuntingModeApi.clientState(event.getPlayer(), new CompoundTag());
		}
	}
}
