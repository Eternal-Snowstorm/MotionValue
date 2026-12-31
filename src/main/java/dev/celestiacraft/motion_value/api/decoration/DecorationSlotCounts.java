package dev.celestiacraft.motion_value.api.decoration;

import java.util.Arrays;

public class DecorationSlotCounts {
	private final int[] counts;

	private DecorationSlotCounts(int[] counts) {
		this.counts = counts;
	}

	public static DecorationSlotCounts empty() {
		return new DecorationSlotCounts(new int[DecorationSlotRules.MAX_LEVEL]);
	}

	public static DecorationSlotCounts of(int level1, int level2, int level3, int level4) {
		int[] values = new int[]{sanitize(level1), sanitize(level2), sanitize(level3), sanitize(level4)};
		return new DecorationSlotCounts(values);
	}

	// 指定单个等级建立计数，其余等级为零
	public static DecorationSlotCounts ofLevel(int level, int count) {
		DecorationSlotRules.requireLevel(level);
		int[] values = new int[DecorationSlotRules.MAX_LEVEL];
		values[level - DecorationSlotRules.MIN_LEVEL] = sanitize(count);
		return new DecorationSlotCounts(values);
	}

	// 累加多件装备的贡献，空项忽略并饱和到整数上限
	public static DecorationSlotCounts sum(Iterable<DecorationSlotCounts> values) {
		DecorationSlotCounts total = empty();
		for (DecorationSlotCounts value : values) {
			if (value != null) {
				total = total.add(value);
			}
		}
		return total;
	}

	public int get(int level) {
		DecorationSlotRules.requireLevel(level);
		return counts[level - DecorationSlotRules.MIN_LEVEL];
	}

	public DecorationSlotCounts add(DecorationSlotCounts other) {
		if (other == null) {
			return this;
		}
		int[] values = new int[DecorationSlotRules.MAX_LEVEL];
		for (int index = 0; index < values.length; index++) {
			long sum = (long) counts[index] + other.counts[index];
			values[index] = (int) Math.min(Integer.MAX_VALUE, sum);
		}
		return new DecorationSlotCounts(values);
	}

	public int total() {
		long total = 0L;
		for (int count : counts) {
			total += count;
		}
		return (int) Math.min(Integer.MAX_VALUE, total);
	}

	public boolean isEmpty() {
		for (int count : counts) {
			if (count > 0) {
				return false;
			}
		}
		return true;
	}

	public int[] toArray() {
		return counts.clone();
	}

	private static int sanitize(int value) {
		return Math.max(0, value);
	}

	@Override
	public boolean equals(Object other) {
		if (this == other) {
			return true;
		}
		if (!(other instanceof DecorationSlotCounts)) {
			return false;
		}
		DecorationSlotCounts otherCounts = (DecorationSlotCounts) other;
		return Arrays.equals(counts, otherCounts.counts);
	}

	@Override
	public int hashCode() {
		return Arrays.hashCode(counts);
	}

	@Override
	public String toString() {
		return "DecorationSlotCounts" + Arrays.toString(counts);
	}
}