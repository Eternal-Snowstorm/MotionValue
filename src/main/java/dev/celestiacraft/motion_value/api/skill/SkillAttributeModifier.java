package dev.celestiacraft.motion_value.api.skill;

import lombok.Getter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import java.util.Objects;
import java.util.UUID;

public class SkillAttributeModifier {
	@Getter
	private final ResourceLocation skillId;
	@Getter
	private final int index;
	@Getter
	private final Attribute attribute;
	@Getter
	private final AttributeModifier.Operation operation;
	@Getter
	private final double amount;
	@Getter
	private final UUID uuid;
	@Getter
	private final String name;

	// 为技能条目分配确定性 UUID 并校验数值
	public SkillAttributeModifier(ResourceLocation skillId, int index, Attribute attribute,
			AttributeModifier.Operation operation, double amount) {
		this.skillId = Objects.requireNonNull(skillId, "skillId");
		if (index < 0) {
			throw new IllegalArgumentException("Modifier index must be non-negative");
		}
		this.attribute = Objects.requireNonNull(attribute, "attribute");
		this.operation = Objects.requireNonNull(operation, "operation");
		if (!Double.isFinite(amount)) {
			throw new IllegalArgumentException("Attribute modifier amount must be finite");
		}
		this.amount = amount;
		this.index = index;
		this.uuid = SkillUuids.attribute(skillId, index);
		this.name = SkillUuids.attributeName(skillId, index);
	}
}