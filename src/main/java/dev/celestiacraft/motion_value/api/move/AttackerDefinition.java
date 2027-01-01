package dev.celestiacraft.motion_value.api.move;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class AttackerDefinition {
	public enum Kind {
		WEAPON, MONSTER
	}

	private final ResourceLocation id;
	private final Kind kind;
	private final float attack;
	private final float multiplier;
	private final float affinity;
	private final Map<ResourceLocation, Double> elements;
	private final Map<ResourceLocation, Double> accumulation;
	private final int maxSharpness;
	private final int initialSharpness;
	private final boolean ranged;
	private final Set<ResourceLocation> modes;
	private final @Nullable ResourceLocation defaultMode;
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

	public ResourceLocation getId() {
		return id;
	}

	public Kind getKind() {
		return kind;
	}

	public float getAttack() {
		return attack;
	}

	public float getMultiplier() {
		return multiplier;
	}

	public float getAffinity() {
		return affinity;
	}

	public Map<ResourceLocation, Double> getElements() {
		return elements;
	}

	public Map<ResourceLocation, Double> getAccumulation() {
		return accumulation;
	}

	public int getMaxSharpness() {
		return maxSharpness;
	}

	public int getInitialSharpness() {
		return initialSharpness;
	}

	public boolean isRanged() {
		return ranged;
	}

	public Set<ResourceLocation> getModes() {
		return modes;
	}

	@Nullable
	public ResourceLocation getDefaultMode() {
		return defaultMode;
	}

	public Set<ResourceLocation> getEnhancements() {
		return enhancements;
	}
}