package dev.celestiacraft.motion_value.api.hazard;

import lombok.Getter;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

@Getter
public class HazardDefinition {
	public static final double MAX_RADIUS = 64.0D;
	private final ResourceLocation id;
	private final double radius;
	private final int delayTicks;
	private final int intervalTicks;
	private final int lifetimeTicks;
	private final boolean followCaster;
	private final int segment;

	// 保留默认段下标为零的旧构造方式
	public HazardDefinition(ResourceLocation id, double radius, int delayTicks, int intervalTicks,
			int lifetimeTicks, boolean followCaster) {
		this(id, radius, delayTicks, intervalTicks, lifetimeTicks, followCaster, 0);
	}

	// 校验并保存持续范围伤害定义与命中段下标
	public HazardDefinition(ResourceLocation id, double radius, int delayTicks, int intervalTicks,
			int lifetimeTicks, boolean followCaster, int segment) {
		this.id = Objects.requireNonNull(id, "id");
		if (!validRadius(radius)) {
			throw new IllegalArgumentException("Hazard radius must be finite, positive and at most " + MAX_RADIUS);
		}
		if (delayTicks < 0) {
			throw new IllegalArgumentException("Hazard delay must be non-negative");
		}
		if (intervalTicks <= 0) {
			throw new IllegalArgumentException("Hazard interval must be positive");
		}
		if (lifetimeTicks <= 0) {
			throw new IllegalArgumentException("Hazard lifetime must be positive");
		}
		if (delayTicks >= lifetimeTicks) {
			throw new IllegalArgumentException("Hazard delay must be less than lifetime");
		}
		if (segment < 0) {
			throw new IllegalArgumentException("Hazard segment must be non-negative");
		}
		this.radius = radius;
		this.delayTicks = delayTicks;
		this.intervalTicks = intervalTicks;
		this.lifetimeTicks = lifetimeTicks;
		this.followCaster = followCaster;
		this.segment = segment;
	}

	// 判断半径有限且位于允许范围内
	static boolean validRadius(double radius) {
		return Double.isFinite(radius) && radius > 0.0D && radius <= MAX_RADIUS;
	}
}