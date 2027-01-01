package dev.celestiacraft.motion_value.api.attack;

import net.minecraft.resources.ResourceLocation;

public class DamageStats {
	public static final String ATTACK = "motion_value:attack";
	public static final String MULTIPLIER = "motion_value:multiplier";
	public static final String MOTION_VALUE = "motion_value:motion_value";
	public static final String ELEMENT_MODIFIER = "motion_value:element_modifier";
	public static final String STATUS_MODIFIER = "motion_value:status_modifier";
	public static final String AFFINITY = "motion_value:affinity";
	public static final String CRITICAL_MULTIPLIER = "motion_value:critical_multiplier";
	public static final String ELEMENT_CRITICAL_MULTIPLIER = "motion_value:element_critical_multiplier";
	public static final String STAGGER_TIME = "motion_value:stagger_time";
	public static final String SHARPNESS_COST = "motion_value:sharpness_cost";

	private DamageStats() {
	}

	public static String element(ResourceLocation id) {
		return "motion_value:element/" + id.getNamespace() + "/" + id.getPath();
	}

	public static String accumulation(ResourceLocation id) {
		return "motion_value:accumulation/" + id.getNamespace() + "/" + id.getPath();
	}

	public static String channel(ResourceLocation id) {
		return "motion_value:channel/" + id.getNamespace() + "/" + id.getPath();
	}
}