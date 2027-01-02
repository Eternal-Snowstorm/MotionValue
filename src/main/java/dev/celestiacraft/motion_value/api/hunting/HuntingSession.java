package dev.celestiacraft.motion_value.api.hunting;

import lombok.AccessLevel;
import lombok.Getter;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

class HuntingSession<T> {
	private T weapon;
	@Getter(AccessLevel.PACKAGE)
	private boolean active;
	private boolean requesting;
	private boolean dirty = true;

	T weapon() {
		return weapon;
	}

	// 栈身份决定上下文，同物品的新栈也要清除旧资源
	boolean replace(T next) {
		if (weapon == next) {
			return false;
		}
		weapon = next;
		active = false;
		dirty = true;
		return true;
	}

	HuntingModeEvent.Failure activate(BooleanSupplier alive, BooleanSupplier canceled, Supplier<T> current) {
		if (active || requesting) {
			return HuntingModeEvent.Failure.ALREADY_ACTIVE;
		}
		if (!alive.getAsBoolean()) {
			return HuntingModeEvent.Failure.NOT_ALIVE;
		}
		if (weapon == null) {
			return HuntingModeEvent.Failure.NO_WEAPON;
		}
		T original = weapon;
		requesting = true;
		try {
			if (canceled.getAsBoolean()) {
				return HuntingModeEvent.Failure.CANCELED;
			}
			if (!alive.getAsBoolean()) {
				return HuntingModeEvent.Failure.NOT_ALIVE;
			}
			if (weapon != original || current.get() != original) {
				return HuntingModeEvent.Failure.WEAPON_CHANGED;
			}
			active = true;
			dirty = true;
			return null;
		} finally {
			requesting = false;
		}
	}

	boolean deactivate() {
		if (!active) {
			return false;
		}
		active = false;
		dirty = true;
		return true;
	}

	void markDirty() {
		dirty = true;
	}

	boolean takeDirty() {
		boolean send = dirty;
		dirty = false;
		return send;
	}
}