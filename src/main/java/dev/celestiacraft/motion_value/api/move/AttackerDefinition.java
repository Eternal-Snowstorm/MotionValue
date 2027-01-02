package dev.celestiacraft.motion_value.api.move;

import com.google.gson.JsonObject;
import lombok.Getter;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class AttackerDefinition {
	public enum Kind {
		WEAPON, MONSTER
	}

	@Getter
	private final ResourceLocation id;
	@Getter
	private final Kind kind;
	@Getter
	private final float attack;
	@Getter
	private final float multiplier;
	@Getter
	private final float affinity;
	@Getter
	private final Map<ResourceLocation, Double> elements;
	@Getter
	private final Map<ResourceLocation, Double> accumulation;
	@Getter
	private final int maxSharpness;
	@Getter
	private final int initialSharpness;
	@Getter
	private final boolean ranged;
	@Getter
	private final Set<ResourceLocation> modes;
	@Getter
	private final @Nullable ResourceLocation defaultMode;
	@Getter
	private final Set<ResourceLocation> enhancements;

	// id 对应武器物品或怪物类型，斩味只保存初始化参数
	AttackerDefinition(ResourceLocation id, JsonObject data) {
		MoveJson.fields(data, "kind", "attack", "multiplier", "affinity", "elements", "accumulation",
				"max_sharpness", "sharpness", "input_profile", "modes", "default_mode", "enhancements");
		this.id = id;
		kind = Kind.valueOf(MoveJson.string(data.get("kind"), "kind").toUpperCase(Locale.ROOT));
		attack = MoveJson.amount(data, "attack", -1.0F);
		multiplier = MoveJson.amount(data, "multiplier", 1.0F);
		double percent = data.has("affinity") ? MoveJson.number(data.get("affinity"), "affinity") : 0.0D;
		if (attack < 0.0F || multiplier <= 0.0F || Math.abs(percent) > 100.0D) {
			throw new IllegalArgumentException("Invalid attack, multiplier or affinity");
		}
		affinity = (float) percent;
		elements = MoveJson.amounts(data, "elements");
		accumulation = MoveJson.amounts(data, "accumulation");
		maxSharpness = MoveJson.ticks(data, "max_sharpness", 0);
		initialSharpness = MoveJson.ticks(data, "sharpness", maxSharpness);
		if (initialSharpness > maxSharpness) {
			throw new IllegalArgumentException("Initial sharpness exceeds maximum");
		}
		String profile = data.has("input_profile") ? MoveJson.string(data.get("input_profile"), "input_profile") : "melee";
		if (profile.equals("ranged")) {
			ranged = true;
		} else if (profile.equals("melee")) {
			ranged = false;
		} else {
			throw new IllegalArgumentException("Unknown input profile: " + profile);
		}
		modes = MoveJson.ids(data, "modes");
		ResourceLocation declaredMode = MoveJson.optionalId(data, "default_mode");
		if (declaredMode != null && !modes.contains(declaredMode)) {
			throw new IllegalArgumentException("Default mode not declared: " + declaredMode);
		}
		defaultMode = declaredMode;
		enhancements = MoveJson.ids(data, "enhancements");
	}
}