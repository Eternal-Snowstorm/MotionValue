package dev.celestiacraft.motion_value.api.camera;

import lombok.AllArgsConstructor;
import lombok.Getter;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

@Getter
@AllArgsConstructor
public class CameraSample {
	public static final CameraSample NEUTRAL = new CameraSample(Vec3.ZERO, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0);
	private final Vec3 pivot;
	private final double boom;
	private final double fovOffset;
	private final double fovTarget;
	private final double fovWeight;
	private final double roll;
	private final double yaw;
	private final double pitch;
	private final double damping;

	public boolean finite() {
		return pivot != null && Double.isFinite(pivot.x) && Double.isFinite(pivot.y) && Double.isFinite(pivot.z)
				&& Double.isFinite(boom) && Double.isFinite(fovOffset) && Double.isFinite(fovTarget)
				&& Double.isFinite(fovWeight) && Double.isFinite(roll) && Double.isFinite(yaw)
				&& Double.isFinite(pitch) && Double.isFinite(damping);
	}

	// 先累加目标权重，最终混合时才限制在一以内
	public CameraSample plus(CameraSample other) {
		if (other == null || !other.finite()) {
			return this;
		}
		double left = Math.max(0.0, fovWeight);
		double right = Math.max(0.0, other.fovWeight);
		double weight = left + right;
		double target = weight > 0.0 ? fovTarget * (left / weight) + other.fovTarget * (right / weight) : 0.0;
		CameraSample sum = new CameraSample(pivot.add(other.pivot), boom + other.boom, fovOffset + other.fovOffset,
				target, weight, roll + other.roll, yaw + other.yaw, pitch + other.pitch, damping * other.damping);
		return sum.finite() ? sum : this;
	}

	public CameraSample scale(double factor) {
		if (!finite() || !Double.isFinite(factor) || factor <= 0.0) {
			return NEUTRAL;
		}
		CameraSample scaled = new CameraSample(pivot.scale(factor), boom * factor, fovOffset * factor, fovTarget,
				fovWeight * factor, roll * factor, yaw * factor, pitch * factor, 1.0 + (damping - 1.0) * factor);
		return scaled.finite() ? scaled : NEUTRAL;
	}

	public CameraSample clamp(CameraContext context) {
		if (!finite()) {
			return NEUTRAL;
		}
		if (context.getMode() == CameraContext.Mode.FIRST_PERSON) {
			return new CameraSample(Vec3.ZERO, 0.0, 0.0, 0.0, 0.0, limit(roll, 2.0), limit(yaw, 2.0),
					Mth.clamp(limit(pitch, 2.0), -90.0 - context.getPitch(), 90.0 - context.getPitch()), 1.0);
		}
		Vec3 bounded = new Vec3(limit(pivot.x, 8.0), limit(pivot.y, 8.0), limit(pivot.z, 8.0));
		return new CameraSample(bounded, limit(boom, 16.0), limit(fovOffset, 178.0),
				fovWeight > 0.0 ? Mth.clamp(fovTarget, 1.0, 179.0) : 0.0, Mth.clamp(fovWeight, 0.0, 1.0),
				limit(roll, 90.0), limit(yaw, 180.0), Mth.clamp(pitch, -90.0 - context.getPitch(), 90.0 - context.getPitch()),
				Mth.clamp(damping, 0.05, 20.0));
	}

	public double resolveFov(double base) {
		double value = Mth.lerp(Mth.clamp(fovWeight, 0.0, 1.0), base + fovOffset, fovTarget);
		return Mth.clamp(value, 1.0, 179.0);
	}

	private static double limit(double value, double bound) {
		return Mth.clamp(value, -bound, bound);
	}
}