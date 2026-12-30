package dev.celestiacraft.motion_value.api.modifier;

public enum ModifierStage {
	FLAT,
	// 比例相加后统一生效，0.10 表示增加 10%
	PERCENT,
	// 各项依次相乘，1.10 表示乘以 1.10
	FINAL_MULTIPLIER
}