package dev.celestiacraft.motion_value.common.network;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;

public class CombatInputTest {
	private static int checks;

	public static void main(String[] args) {
		for (int strafe = -1; strafe <= 1; strafe++) {
			for (int forward = -1; forward <= 1; forward++) {
				for (int mask = 0; mask < 4; mask++) {
					roundTrip(CombatInput.direction(strafe, forward, (mask & 1) != 0, (mask & 2) != 0));
				}
			}
		}
		for (int slot = 0; slot < 9; slot++) {
			roundTrip(CombatInput.quickUse(slot));
		}
		for (int mask = 0; mask < 64; mask++) {
			roundTrip(CombatInput.buttons(mask));
		}
		CombatInput.State state = new CombatInput.State();
		check(state.quick(1));
		check(!state.quick(1));
		check(state.quick(2));
		reject(255, 0);
		reject(1, 9);
		reject(2, 3);
		reject(2, 12);
		reject(2, 64);
		reject(0, 64);
		testKeys(false, new String[]{"attack", "secondary", "special", "combo", "aim", "roll"});
		testKeys(true, new String[]{"shoot", "aim", "special", "reload", "combo", "roll"});
		testChord(false, CombatInput.PRIMARY, CombatInput.SECONDARY, CombatInput.RELOAD);
		testChord(true, CombatInput.SPECIAL, CombatInput.RELOAD, CombatInput.FOCUS);
		List<String> calls = new ArrayList<>();
		CombatInput.Receiver receiver = capture(calls);
		state.update(3, true, 3, receiver);
		check(calls.equals(List.of("+aim", "+shoot")));
		state.update(2, true, 4, receiver);
		state.update(0, true, 5, receiver);
		check(calls.equals(List.of("+aim", "+shoot", "-shoot", "-aim")));
		calls.clear();
		state.update(CombatInput.SPECIAL, false, 6, (id, down) -> {
			return false;
		});
		state.update(0, false, 6, receiver);
		check(calls.isEmpty());
		state.update(3, true, 7, receiver);
		state.update(3, false, 8, receiver);
		state.update(0, false, 9, receiver);
		check(calls.equals(List.of("+aim", "+shoot", "-shoot", "-aim")));
		calls.clear();
		state.update(CombatInput.FOCUS, false, 10, receiver);
		state.update(0, false, 10, receiver);
		state.update(CombatInput.FOCUS, false, 10, receiver);
		check(calls.equals(List.of("+aim", "-aim", "+aim")));
		System.out.println("Combat input checks passed: " + checks);
	}

	private static CombatInput.Receiver capture(List<String> calls) {
		return (id, down) -> {
			calls.add((down ? "+" : "-") + id.getPath());
			return true;
		};
	}

	private static void testKeys(boolean ranged, String[] names) {
		for (int index = 0; index < names.length; index++) {
			CombatInput.State state = new CombatInput.State();
			List<String> calls = new ArrayList<>();
			CombatInput.Receiver receiver = capture(calls);
			state.update(1 << index, ranged, 0, receiver);
			state.update(1 << index, ranged, 1, receiver);
			state.update(0, ranged, 1, receiver);
			check(calls.equals(List.of("+" + names[index], "-" + names[index])));
		}
	}

	// 组合与别名同帧按下也只触发一次，分开松键不补发
	private static void testChord(boolean ranged, int first, int second, int alias) {
		for (int extra : new int[]{0, alias}) {
			CombatInput.State state = new CombatInput.State();
			List<String> calls = new ArrayList<>();
			CombatInput.Receiver receiver = capture(calls);
			state.update(first | second | extra, ranged, 1, receiver);
			state.update(second | extra, ranged, 2, receiver);
			state.update(second, ranged, 3, receiver);
			state.update(0, ranged, 4, receiver);
			check(calls.equals(List.of("+combo", "-combo")));
		}
	}
	private static CombatInput roundTrip(CombatInput input) {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			input.write(buffer);
			check(buffer.readableBytes() == 2);
			int bytes = buffer.getUnsignedShort(0);
			CombatInput decoded = CombatInput.read(buffer);
			buffer.clear();
			decoded.write(buffer);
			check(bytes == buffer.readUnsignedShort());
			return decoded;
		} finally {
			buffer.release();
		}
	}

	private static void reject(int key, int value) {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			buffer.writeByte(key);
			buffer.writeByte(value);
			CombatInput.read(buffer);
			throw new AssertionError("Invalid input accepted");
		} catch (IllegalArgumentException expected) {
			checks++;
		} finally {
			buffer.release();
		}
	}

	private static void check(boolean success) {
		if (!success) {
			throw new AssertionError("Combat input check " + checks);
		}
		checks++;
	}
}