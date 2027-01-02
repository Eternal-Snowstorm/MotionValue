package dev.celestiacraft.motion_value.client;

import net.minecraftforge.common.ForgeConfigSpec;

public class FeedbackConfig {
	public enum Display {
		TOTAL,
		CHANNELS,
		BOTH
	}

	public static final ForgeConfigSpec SPEC;
	static final ForgeConfigSpec.BooleanValue ENABLED;
	static final ForgeConfigSpec.EnumValue<Display> DISPLAY;
	static final ForgeConfigSpec.BooleanValue HIDE_ZERO;
	static final ForgeConfigSpec.BooleanValue MERGE;

	static {
		ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
		builder.push("hitFeedback");
		ENABLED = builder.define("enabled", true);
		DISPLAY = builder.defineEnum("display", Display.TOTAL);
		HIDE_ZERO = builder.define("hideZero", false);
		MERGE = builder.define("merge", false);
		builder.pop();
		CameraConfig.define(builder);
		SPEC = builder.build();
	}

	private FeedbackConfig() {
	}
}