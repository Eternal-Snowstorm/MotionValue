package dev.celestiacraft.motion_value.api.modifier;

public class ModifierBounds {
	public static final ModifierBounds UNBOUNDED = new ModifierBounds(Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);

	private final double minInclusive;
	private final double maxInclusive;

	// 校验并保存闭区间上下限
	public ModifierBounds(double minInclusive, double maxInclusive) {
		if (Double.isNaN(minInclusive) || Double.isNaN(maxInclusive)) {
			throw new IllegalArgumentException("Bounds must not be NaN");
		}
		if (minInclusive > maxInclusive || minInclusive == Double.POSITIVE_INFINITY || maxInclusive == Double.NEGATIVE_INFINITY) {
			throw new IllegalArgumentException("Bounds must contain a finite value");
		}
		this.minInclusive = minInclusive;
		this.maxInclusive = maxInclusive;
	}

	// 构造闭区间上下限
	public static ModifierBounds of(double minInclusive, double maxInclusive) {
		return new ModifierBounds(minInclusive, maxInclusive);
	}

	public double getMinInclusive() {
		return minInclusive;
	}

	public double getMaxInclusive() {
		return maxInclusive;
	}

	// 把结果钳制到闭区间内
	public double clamp(double value) {
		if (value < minInclusive) {
			return minInclusive;
		}
		if (value > maxInclusive) {
			return maxInclusive;
		}
		return value;
	}
}