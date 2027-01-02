package dev.celestiacraft.motion_value.api.hazard;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

public enum HazardPlacement {
	HIT,
	TARGET,
	CASTER;

	// 按名称解析生成位置, 未知值报错
	public static HazardPlacement parse(String value) {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException("Expected hazard placement: hit, target or caster");
		}
		return HazardPlacement.valueOf(value.trim().toUpperCase(Locale.ROOT));
	}

	// 按放置模式选取中心, 缺失时依次回退
	@Nullable
	public Vec3 select(@Nullable Vec3 hit, @Nullable Vec3 target, @Nullable Vec3 caster) {
		if (this == HIT) {
			return firstNonNull(hit, target, caster);
		}
		if (this == TARGET) {
			return firstNonNull(target, hit, caster);
		}
		return firstNonNull(caster, target, hit);
	}

	// 返回首个非空向量
	@Nullable
	private static Vec3 firstNonNull(@Nullable Vec3 first, @Nullable Vec3 second, @Nullable Vec3 third) {
		if (first != null) {
			return first;
		}
		if (second != null) {
			return second;
		}
		return third;
	}
}