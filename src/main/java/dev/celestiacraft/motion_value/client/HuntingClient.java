package dev.celestiacraft.motion_value.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeApi;
import dev.celestiacraft.motion_value.common.curios.HuntingWeaponSlot;
import dev.celestiacraft.motion_value.common.network.CombatInput;
import dev.celestiacraft.motion_value.common.network.HuntingNetwork;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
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
	private static final KeyMapping SPECIAL = new KeyMapping("key.motion_value.special", KeyConflictContext.IN_GAME,
			InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F, "key.categories.motion_value");
	private static final KeyMapping RELOAD = new KeyMapping("key.motion_value.reload", KeyConflictContext.IN_GAME,
			InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.motion_value");
	private static final KeyMapping FOCUS = new KeyMapping("key.motion_value.focus", KeyConflictContext.IN_GAME,
			InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_C, "key.categories.motion_value");
	private static int held;
	private static int lastDirection = -1;
	private static int heartbeat;
	private static boolean pressed;
	private static CompoundTag pending;

	private HuntingClient() {
	}

	@Mod.EventBusSubscriber(modid = MotionValue.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
	public static class Keys {
		@SubscribeEvent
		public static void register(RegisterKeyMappingsEvent event) {
			event.register(TOGGLE);
			event.register(SPECIAL);
			event.register(RELOAD);
			event.register(FOCUS);
		}
	}

	@SubscribeEvent
	public static void tick(TickEvent.ClientTickEvent event) {
		if (event.phase == TickEvent.Phase.START) {
			combatKeys(Minecraft.getInstance());
			return;
		}
		Minecraft game = Minecraft.getInstance();
		if (pending != null && game.player != null && HuntingModeApi.clientState(game.player, pending)) {
			pending = null;
		}
		boolean clicked = false;
		while (TOGGLE.consumeClick()) {
			clicked = true;
		}
		if (clicked && !pressed && game.player != null && game.screen == null) {
			HuntingNetwork.toggle();
		}
		pressed = TOGGLE.isDown();
	}

	// 在原版处理快捷栏按键之前读取意图
	private static void combatKeys(Minecraft game) {
		int clicked = drain(SPECIAL) ? CombatInput.SPECIAL : 0;
		clicked |= drain(RELOAD) ? CombatInput.RELOAD : 0;
		clicked |= drain(FOCUS) ? CombatInput.FOCUS : 0;
		if (!active()) {
			resetInput();
			return;
		}
		if (game.screen != null || game.getOverlay() != null || !game.isWindowActive()) {
			if (held != 0) {
				HuntingNetwork.input(CombatInput.buttons(0));
			}
			if (lastDirection != -1) {
				HuntingNetwork.input(CombatInput.direction(0, 0, false, false));
			}
			resetInput();
			return;
		}
		boolean shift = game.options.keyShift.isDown();
		boolean control = game.options.keySprint.isDown();
		int strafe = Boolean.compare(game.options.keyLeft.isDown(), game.options.keyRight.isDown());
		int forward = Boolean.compare(game.options.keyUp.isDown(), game.options.keyDown.isDown());
		int direction = (strafe + 1) + 3 * (forward + 1) + (shift ? 9 : 0) + (control ? 18 : 0);
		if (direction != lastDirection || ++heartbeat >= 5) {
			HuntingNetwork.input(CombatInput.direction(strafe, forward, shift, control));
			lastDirection = direction;
			heartbeat = 0;
		}
		if (SPECIAL.same(game.options.keySwapOffhand)) {
			drain(game.options.keySwapOffhand);
		}
		clicked |= drain(game.options.keyJump) ? CombatInput.ROLL : 0;
		clicked |= drain(game.options.keyAttack) ? CombatInput.PRIMARY : 0;
		clicked |= drain(game.options.keyUse) ? CombatInput.SECONDARY : 0;
		int down = SPECIAL.isDown() ? CombatInput.SPECIAL : 0;
		down |= RELOAD.isDown() ? CombatInput.RELOAD : 0;
		down |= FOCUS.isDown() ? CombatInput.FOCUS : 0;
		down |= game.options.keyJump.isDown() ? CombatInput.ROLL : 0;
		down |= game.options.keyAttack.isDown() ? CombatInput.PRIMARY : 0;
		down |= game.options.keyUse.isDown() ? CombatInput.SECONDARY : 0;
		int frame = (held & down) | clicked;
		if (frame != held) {
			HuntingNetwork.input(CombatInput.buttons(frame));
		}
		held = frame & down;
		if (frame != held) {
			HuntingNetwork.input(CombatInput.buttons(held));
		}
		for (int slot = 0; slot < game.options.keyHotbarSlots.length; slot++) {
			if (drain(game.options.keyHotbarSlots[slot])) {
				HuntingNetwork.input(CombatInput.quickUse(slot));
			}
		}
	}

	private static boolean drain(KeyMapping mapping) {
		boolean clicked = false;
		while (mapping.consumeClick()) {
			clicked = true;
		}
		return clicked;
	}

	private static void resetInput() {
		held = 0;
		lastDirection = -1;
		heartbeat = 0;
	}

	@SubscribeEvent
	public static void movement(MovementInputUpdateEvent event) {
		if (event.getEntity() != Minecraft.getInstance().player || !active()) {
			return;
		}
		Input input = event.getInput();
		input.forwardImpulse = 0.0F;
		input.leftImpulse = 0.0F;
		input.up = false;
		input.down = false;
		input.left = false;
		input.right = false;
		input.jumping = false;
		input.shiftKeyDown = false;
		event.getEntity().setSprinting(false);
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

	// 槽位由 Curios 独立同步，先到的快照留到对应武器可用
	public static void state(CompoundTag data) {
		Player player = Minecraft.getInstance().player;
		if (data != null) {
			pending = player != null && HuntingModeApi.clientState(player, data) ? null : data;
		}
	}

	@SubscribeEvent
	public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
		resetInput();
		pressed = false;
		pending = null;
		HuntingWeaponSlot.updateClient(Set.of());
		if (event.getPlayer() != null) {
			HuntingModeApi.clientState(event.getPlayer(), new CompoundTag());
		}
	}
}