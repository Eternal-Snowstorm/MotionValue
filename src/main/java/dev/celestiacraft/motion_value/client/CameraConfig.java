package dev.celestiacraft.motion_value.client;

import net.minecraftforge.common.ForgeConfigSpec;

class CameraConfig {
	static ForgeConfigSpec.BooleanValue enabled;
	static ForgeConfigSpec.DoubleValue shake;
	static ForgeConfigSpec.DoubleValue position;
	static ForgeConfigSpec.DoubleValue fov;
	static ForgeConfigSpec.DoubleValue angles;
	static ForgeConfigSpec.DoubleValue recovery;

	private CameraConfig() {
	}

	static void define(ForgeConfigSpec.Builder builder) {
		builder.push("camera");
		enabled = builder.define("enabled", true);
		shake = builder.defineInRange("shake", 1.0, 0.0, 2.0);
		position = builder.defineInRange("position", 1.0, 0.0, 2.0);
		fov = builder.defineInRange("fov", 1.0, 0.0, 2.0);
		angles = builder.defineInRange("angles", 1.0, 0.0, 2.0);
		recovery = builder.defineInRange("recoverySeconds", 0.18, 0.01, 2.0);
		builder.pop();
	}
}