package dev.celestiacraft.motion_value.api.rule;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

public class RuleValues {
	public static final RuleValues EMPTY = new RuleValues(null, 0, Map.of(), Map.of(), Map.of());

	private final @Nullable ResourceLocation mode;
	private final int chargeLevel;
	private final Map<ResourceLocation, Double> resources;
	private final Map<ResourceLocation, Integer> enhancements;
	private final Map<ResourceLocation, Integer> cooldowns;

	// 固定本次条件求值所需的数值，未提供的键不视为零
	public RuleValues(@Nullable ResourceLocation mode, int chargeLevel, Map<ResourceLocation, Double> resources,
			Map<ResourceLocation, Integer> enhancements, Map<ResourceLocation, Integer> cooldowns) {
		this.mode = mode;
		this.chargeLevel = chargeLevel;
		this.resources = Map.copyOf(resources);
		this.enhancements = Map.copyOf(enhancements);
		this.cooldowns = Map.copyOf(cooldowns);
		if (chargeLevel < 0) {
			throw new IllegalArgumentException("chargeLevel must be non-negative");
		}
		for (double value : this.resources.values()) {
			if (!Double.isFinite(value)) {
				throw new IllegalArgumentException("Resource value must be finite");
			}
		}
	}

	@Nullable
	public ResourceLocation getMode() {
		return mode;
	}

	public int getChargeLevel() {
		return chargeLevel;
	}

	@Nullable
	public Double getResource(ResourceLocation id) {
		return resources.get(id);
	}

	@Nullable
	public Integer getEnhancementLevel(ResourceLocation id) {
		return enhancements.get(id);
	}

	@Nullable
	public Integer getCooldownTicks(ResourceLocation id) {
		return cooldowns.get(id);
	}
}