package dev.celestiacraft.motion_value.api.skill;

import net.minecraft.resources.ResourceLocation;
import top.matcha.somatics.api.modifier.ModifierOperation;

import java.util.Objects;

public class SkillStateLimitModifier {
	private final ResourceLocation skillId;
	private final int index;
	private final ResourceLocation valueId;
	private final ModifierOperation operation;
	private final double value;
	private final int priority;
	private final ResourceLocation sourceId;

	// 为技能条目分配确定来源标识并校验上限数值
	public SkillStateLimitModifier(ResourceLocation skillId, int index, ResourceLocation valueId,
			ModifierOperation operation, double value, int priority) {
		this.skillId = Objects.requireNonNull(skillId, "skillId");
		if (index < 0) {
			throw new IllegalArgumentException("Modifier index must be non-negative");
		}
		this.valueId = Objects.requireNonNull(valueId, "valueId");
		this.operation = Objects.requireNonNull(operation, "operation");
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException("State limit modifier value must be finite");
		}
		this.value = value;
		this.priority = priority;
		this.index = index;
		this.sourceId = SkillUuids.stateLimitSource(skillId, index);
	}

	public ResourceLocation getSkillId() {
		return skillId;
	}

	public int getIndex() {
		return index;
	}

	public ResourceLocation getValueId() {
		return valueId;
	}

	public ModifierOperation getOperation() {
		return operation;
	}

	public double getValue() {
		return value;
	}

	public int getPriority() {
		return priority;
	}

	public ResourceLocation getSourceId() {
		return sourceId;
	}
}