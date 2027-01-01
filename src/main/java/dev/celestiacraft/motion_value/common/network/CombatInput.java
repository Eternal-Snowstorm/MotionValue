package dev.celestiacraft.motion_value.common.network;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.action.ActionRuntimeApi;
import dev.celestiacraft.motion_value.api.action.MotionControl;
import dev.celestiacraft.motion_value.api.action.PerformanceControl;
import dev.celestiacraft.motion_value.api.action.QuickUse;
import dev.celestiacraft.motion_value.api.attack.DeflectionControl;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeApi;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeEvent;
import dev.celestiacraft.motion_value.api.move.AttackerDefinition;
import dev.celestiacraft.motion_value.api.move.MoveRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = MotionValue.MODID)
public class CombatInput {
	public static final int PRIMARY = 1;
	public static final int SECONDARY = 2;
	public static final int SPECIAL = 4;
	public static final int RELOAD = 8;
	public static final int FOCUS = 16;
	public static final int ROLL = 32;
	private static final int BUTTONS = 0;
	private static final int QUICK_USE = 1;
	private static final int DIRECTION = 2;
	private static final Map<ServerPlayer, State> STATES = new WeakHashMap<>();
	private final int kind;
	private final int value;

	private CombatInput(int kind, int value) {
		if (value < 0 || value >= 64 || kind < BUTTONS || kind > DIRECTION
				|| (kind == QUICK_USE && value > 8)
				|| (kind == DIRECTION && ((value & 3) == 3 || ((value >> 2) & 3) == 3))) {
			throw new IllegalArgumentException("Invalid combat input");
		}
		this.kind = kind;
		this.value = value;
	}

	public static CombatInput buttons(int mask) {
		return new CombatInput(BUTTONS, mask);
	}

	public static CombatInput quickUse(int slot) {
		return new CombatInput(QUICK_USE, slot);
	}

	public static CombatInput direction(int strafe, int forward, boolean shift, boolean control) {
		if (strafe < -1 || strafe > 1 || forward < -1 || forward > 1) {
			throw new IllegalArgumentException("Invalid movement axis");
		}
		return new CombatInput(DIRECTION, strafe + 1 | (forward + 1) << 2 | (shift ? 16 : 0) | (control ? 32 : 0));
	}

	void write(FriendlyByteBuf buffer) {
		buffer.writeByte(kind);
		buffer.writeByte(value);
	}

	static CombatInput read(FriendlyByteBuf buffer) {
		if (buffer.readableBytes() != 2) {
			throw new IllegalArgumentException("Expected two bytes");
		}
		return new CombatInput(buffer.readUnsignedByte(), buffer.readUnsignedByte());
	}

	// 仅按服务端当前槽内武器选择映射，不接受客户端指定招式或目标
	void handle(ServerPlayer player) {
		if (player == null || !player.isAlive() || player.isRemoved() || player.isSpectator()) {
			return;
		}
		ItemStack weapon = HuntingModeApi.getActiveWeapon(player);
		if (weapon.isEmpty()) {
			return;
		}
		if (kind == DIRECTION) {
			MotionControl.accept(player, (value & 3) - 1, ((value >> 2) & 3) - 1, (value & 16) != 0, (value & 32) != 0);
			return;
		}
		State state = STATES.computeIfAbsent(player, (owner) -> {
			return new State();
		});
		if (kind == QUICK_USE) {
			if (state.quick(player.tickCount) && !DeflectionControl.locked(player)) {
				QuickUse.use(player, value);
			}
			return;
		}
		AttackerDefinition owner = MoveRegistry.INSTANCE.snapshot().weapon(weapon.getItem()).orElse(null);
		if (owner == null) {
			return;
		}
		state.update(value, owner.isRanged(), player.tickCount, (key, pressed) -> {
			if (STATES.get(player) != state || (pressed && DeflectionControl.locked(player))) {
				return false;
			}
			if (pressed && !owner.isRanged() && performance(player, key)) {
				return false;
			}
			ActionRuntimeApi.input(player, key, pressed);
			return true;
		});
	}

	private static boolean performance(ServerPlayer player, ResourceLocation key) {
		if (key.equals(ActionRuntimeApi.SPECIAL_INPUT)) {
			return PerformanceControl.perform(player);
		}
		if (key.equals(ActionRuntimeApi.COMBO_INPUT)) {
			return PerformanceControl.attackCombined(player);
		}
		if (key.equals(ActionRuntimeApi.ATTACK_INPUT) || key.equals(ActionRuntimeApi.SECONDARY_INPUT)) {
			return PerformanceControl.attack(player, key.equals(ActionRuntimeApi.SECONDARY_INPUT));
		}
		return false;
	}

	@SubscribeEvent
	public static void clear(HuntingModeEvent.Deactivated event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			STATES.remove(player);
		}
	}

	interface Receiver {
		boolean input(ResourceLocation key, boolean pressed);
	}

	static class State {
		private static final ResourceLocation[] MELEE = {ActionRuntimeApi.ATTACK_INPUT, ActionRuntimeApi.SECONDARY_INPUT,
				ActionRuntimeApi.SPECIAL_INPUT, ActionRuntimeApi.COMBO_INPUT, ActionRuntimeApi.AIM_INPUT, ActionRuntimeApi.ROLL_INPUT};
		private static final ResourceLocation[] RANGED = {ActionRuntimeApi.SHOOT_INPUT, ActionRuntimeApi.AIM_INPUT,
				ActionRuntimeApi.SPECIAL_INPUT, ActionRuntimeApi.RELOAD_INPUT, ActionRuntimeApi.COMBO_INPUT, ActionRuntimeApi.ROLL_INPUT};
		private int held;
		private int suppressed;
		private boolean chord;
		private int logical;
		private int routed;
		private int used;
		private int tick;
		private boolean ranged;

		private void advance(int now) {
			if (now != tick) {
				tick = now;
				used = 0;
			}
		}

		boolean quick(int now) {
			advance(now);
			if ((used & 64) != 0) {
				return false;
			}
			used |= 64;
			return true;
		}

		// 只有同帧按下才构成组合，松开其中一键不补发单键
		void update(int mask, boolean nextRanged, int now, Receiver receiver) {
			advance(now);
			if (ranged != nextRanged) {
				release(logical, receiver);
				logical = 0;
				suppressed = held;
				chord = false;
				ranged = nextRanged;
			}
			int pair = ranged ? SPECIAL | RELOAD : PRIMARY | SECONDARY;
			int alias = ranged ? FOCUS : RELOAD;
			suppressed &= mask;
			chord &= (mask & pair) == pair;
			if ((mask & ~held & pair) == pair) {
				suppressed |= pair;
				chord = true;
			}
			held = mask;
			int next = mask & ~suppressed;
			if (chord) {
				next |= alias;
			}
			release(logical & ~next, receiver);
			int aim = ranged ? SECONDARY : FOCUS;
			int pressed = next & ~logical & (~used | aim);
			logical = next;
			used |= pressed;
			// 同帧先瞄准再射击
			if ((pressed & aim) != 0) {
				press(aim, receiver);
				pressed &= ~aim;
			}
			while (pressed != 0) {
				int bit = Integer.lowestOneBit(pressed);
				press(bit, receiver);
				pressed &= ~bit;
			}
		}

		private void press(int bit, Receiver receiver) {
			if (receiver.input(key(bit), true)) {
				routed |= bit;
			}
		}

		private void release(int bits, Receiver receiver) {
			bits &= routed;
			while (bits != 0) {
				int bit = Integer.lowestOneBit(bits);
				receiver.input(key(bit), false);
				routed &= ~bit;
				bits &= ~bit;
			}
		}

		private ResourceLocation key(int bit) {
			return (ranged ? RANGED : MELEE)[Integer.numberOfTrailingZeros(bit)];
		}
	}
}