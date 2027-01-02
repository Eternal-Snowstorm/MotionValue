package dev.celestiacraft.motion_value.client;

import net.minecraft.util.Mth;

class CameraRecovery {
	private double distance = Double.NaN;
	private boolean obstructed;

	// 收近立即生效，只有此前受阻时才渐进放开
	double clip(double requested, double safe, double dt, double seconds) {
		double limit = Mth.clamp(safe, 0.0, requested);
		if (obstructed && distance < limit) {
			double alpha = -Math.expm1(-Mth.clamp(dt, 0.0, 0.1) / seconds);
			distance = Mth.lerp(alpha, distance, limit);
			if (limit - distance < 0.0001) {
				distance = limit;
			}
		} else {
			distance = limit;
		}
		obstructed = distance < requested;
		return distance;
	}

	void reset() {
		distance = Double.NaN;
		obstructed = false;
	}
}