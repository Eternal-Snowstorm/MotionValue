package dev.celestiacraft.motion_value.api.skill;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import java.util.Objects;
import java.util.UUID;

public class SkillAttributeModifier {
	private final ResourceLocation skillId;
	private final int index;
	private final Attribute attribute;
	private final AttributeModifier.Operation operation;
	private final double amount;
	private final UUID uuid;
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

	public ResourceLocation getSkillId() {
		return skillId;
	}

	public int getIndex() {
		return index;
	}

	public Attribute getAttribute() {
		return attribute;
	}

	public AttributeModifier.Operation getOperation() {
		return operation;
	}

	public double getAmount() {
		return amount;
	}

	public UUID getUuid() {
		return uuid;
	}

	public String getName() {
		return name;
	}
}