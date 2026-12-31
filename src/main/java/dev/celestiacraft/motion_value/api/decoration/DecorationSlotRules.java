package dev.celestiacraft.motion_value.api.decoration;

public class DecorationSlotRules {
	public static final int MIN_LEVEL = 1;
	public static final int MAX_LEVEL = 4;
	public static final String SLOT_PREFIX = "decoration_";

	private DecorationSlotRules() {
	}

	public static boolean validLevel(int level) {
		return level >= MIN_LEVEL && level <= MAX_LEVEL;
	}

	public static void requireLevel(int level) {
		if (!validLevel(level)) {
			throw new IllegalArgumentException("Invalid decoration slot level: " + level);
		}
	}

	// N 级槽位仅接受不高于 N 级的装饰品
	public static boolean accepts(int slotLevel, int decorationLevel) {
		if (!validLevel(slotLevel) || !validLevel(decorationLevel)) {
			return false;
		}
		return decorationLevel <= slotLevel;
	}

	public static String slotName(int level) {
		requireLevel(level);
		return SLOT_PREFIX + level;
	}

	public static int slotLevel(String identifier) {
		if (identifier == null) {
			return 0;
		}
		for (int level = MIN_LEVEL; level <= MAX_LEVEL; level++) {
			if (slotName(level).equals(identifier)) {
				return level;
			}
		}
		return 0;
	}

	public static boolean isDecorationSlot(String identifier) {
		return slotLevel(identifier) > 0;
	}
}