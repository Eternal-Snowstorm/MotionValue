package dev.celestiacraft.motion_value.api.resource;

import java.util.Arrays;

public class MeterDefinition {
	private final int min;
	private final int max;
	private final int initial;
	private final int[] thresholds;

	private MeterDefinition(Builder builder) {
		this.min = builder.min;
		this.max = builder.max;
		this.initial = builder.initial;
		this.thresholds = builder.thresholds.clone();
	}

	public static Builder builder(int min, int max) {
		return new Builder(min, max);
	}

	public int getMin() {
		return min;
	}

	public int getMax() {
		return max;
	}

	public int getInitial() {
		return initial;
	}

	public int[] getThresholds() {
		return thresholds.clone();
	}

	public int getStageCount() {
		return thresholds.length + 1;
	}

	public int clamp(int value) {
		if (value <= min) {
			return min;
		}
		if (value >= max) {
			return max;
		}
		return value;
	}

	public int getStage(int value) {
		int stage = 0;
		for (int threshold : thresholds) {
			if (clamp(value) >= threshold) {
				stage++;
			}
		}
		return stage;
	}

	public static class Builder {
		private final int min;
		private final int max;
		private int initial;
		private int[] thresholds = new int[0];

		private Builder(int min, int max) {
			if (min > max) {
				throw new IllegalArgumentException("Meter min cannot exceed max");
			}
			this.min = min;
			this.max = max;
			this.initial = min;
		}

		public Builder initial(int value) {
			if (value < min || value > max) {
				throw new IllegalArgumentException("Meter initial out of range: " + value);
			}
			this.initial = value;
			return this;
		}

		public Builder thresholds(int... values) {
			this.thresholds = Arrays.copyOf(values, values.length);
			return this;
		}

		public MeterDefinition build() {
			int previous = Integer.MIN_VALUE;
			for (int threshold : thresholds) {
				if (threshold <= previous || threshold < min || threshold > max) {
					throw new IllegalArgumentException("Meter thresholds must be strictly ascending within bounds");
				}
				previous = threshold;
			}
			return new MeterDefinition(this);
		}
	}
}