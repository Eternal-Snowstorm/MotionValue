package dev.celestiacraft.motion_value.api.attack;

import lombok.Getter;
import net.minecraft.resources.ResourceLocation;
import top.matcha.somatics.api.damage.AttackForm;

import java.util.Objects;
import java.util.Set;

public class DamageInput {
	@Getter
	private final SharpnessTier sharpness;
	@Getter
	private final AttackForm form;
	@Getter
	private final Set<ResourceLocation> traits;
	@Getter
	private final Set<ResourceLocation> weaknessTags;
	@Getter
	private final int threshold;
	@Getter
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
}