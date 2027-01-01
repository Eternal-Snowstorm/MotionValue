package dev.celestiacraft.motion_value.api.event;

import dev.celestiacraft.motion_value.MotionValue;
import net.minecraft.resources.ResourceLocation;

import java.util.Locale;

public enum CombatStage {
	ACTION_START,
	ACTION_END,
	ROLL_START,
	ROLL_END,
	BRANCH,
	MODE_SWITCH,
	HIT_PRE,
	SPECIAL_SUCCESS,
	SPECIAL_FAILURE,
	DAMAGE_PRE,
	DAMAGE_POST,
	CRITICAL,
	WEAKNESS,
	HIT_POST;

	private final ResourceLocation id;

	CombatStage() {
		id = ResourceLocation.fromNamespaceAndPath(MotionValue.MODID, name().toLowerCase(Locale.ROOT));
	}

	public ResourceLocation getId() {
		return id;
	}
}