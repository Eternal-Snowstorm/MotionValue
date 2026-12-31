package dev.celestiacraft.motion_value.api.move;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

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
	private final Set<ResourceLocation> modes;
	private final Set<ResourceLocation> enhancements;

	// id 对应武器物品或怪物类型，斩味只保存初始化参数
	AttackerDefinition(ResourceLocation id, JsonObject data) {
		MoveJson.fields(data, "kind", "attack", "multiplier", "affinity", "elements", "accumulation",
				"max_sharpness", "sharpness", "modes", "enhancements");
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
		modes = MoveJson.ids(data, "modes");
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

	public Set<ResourceLocation> getModes() {
		return modes;
	}

	public Set<ResourceLocation> getEnhancements() {
		return enhancements;
	}
}