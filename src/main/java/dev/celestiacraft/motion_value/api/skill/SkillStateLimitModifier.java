package dev.celestiacraft.motion_value.api.skill;

import lombok.Getter;
import net.minecraft.resources.ResourceLocation;
import top.matcha.somatics.api.modifier.ModifierOperation;

import java.util.Objects;

public class SkillStateLimitModifier {
	@Getter
	private final ResourceLocation skillId;
	@Getter
	private final int index;
	@Getter
	private final ResourceLocation valueId;
	@Getter
	private final ModifierOperation operation;
	@Getter
	private final double value;
	@Getter
	private final int priority;
	@Getter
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
}