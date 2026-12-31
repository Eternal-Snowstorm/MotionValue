package dev.celestiacraft.motion_value.api.attack;

import net.minecraft.resources.ResourceLocation;
import top.matcha.somatics.api.damage.AttackForm;

import java.util.Objects;
import java.util.Set;

public class DamageInput {
	private final SharpnessTier sharpness;
	private final AttackForm form;
	private final Set<ResourceLocation> traits;
	private final Set<ResourceLocation> weaknessTags;
	private final int threshold;
	private final double affinityBonus;

	public DamageInput(SharpnessTier sharpness, AttackForm form, Set<ResourceLocation> traits) {
		this(sharpness, form, traits, Set.of(), 0, 0.0D);
	}

	// 阈值为有效肉质百分数，会心加成按百分点传入
	public DamageInput(SharpnessTier sharpness, AttackForm form, Set<ResourceLocation> traits,
			Set<ResourceLocation> weaknessTags, int threshold, double affinityBonus) {
		this.sharpness = Objects.requireNonNull(sharpness, "sharpness");
		this.form = Objects.requireNonNull(form, "form");
		this.traits = Set.copyOf(traits);
		this.weaknessTags = Set.copyOf(weaknessTags);
		if (threshold < 0 || threshold > 100 || !Double.isFinite(affinityBonus) || affinityBonus < 0.0D) {
			throw new IllegalArgumentException("Invalid weakness threshold or affinity bonus");
		}
		this.threshold = threshold;
		this.affinityBonus = affinityBonus;
	}

	public SharpnessTier getSharpness() {
		return sharpness;
	}

	public AttackForm getForm() {
		return form;
	}

	public Set<ResourceLocation> getTraits() {
		return traits;
	}

	public Set<ResourceLocation> getWeaknessTags() {
		return weaknessTags;
	}

	public int getThreshold() {
		return threshold;
	}

	public double getAffinityBonus() {
		return affinityBonus;
	}
}