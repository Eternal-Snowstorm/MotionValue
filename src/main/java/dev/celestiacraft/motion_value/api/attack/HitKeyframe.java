package dev.celestiacraft.motion_value.api.attack;

import lombok.Getter;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;

public class HitKeyframe {
	@Getter
	private final int tick;
	@Getter
	private final Vec3 offset;

	// 绑定关键帧时刻与该时刻的局部偏移
	public HitKeyframe(int tick, Vec3 offset) {
		if (tick < 0) {
			throw new IllegalArgumentException("Keyframe tick must be non-negative");
		}
		this.tick = tick;
		this.offset = Objects.requireNonNull(offset, "offset");
		requireFinite(offset);
	}

	static void requireFinite(Vec3 value) {
		if (!Double.isFinite(value.x) || !Double.isFinite(value.y) || !Double.isFinite(value.z)) {
			throw new IllegalArgumentException("Vector must be finite: " + value);
		}
	}
}