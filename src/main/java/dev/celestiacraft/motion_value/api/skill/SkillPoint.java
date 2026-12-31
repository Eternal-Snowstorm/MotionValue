package dev.celestiacraft.motion_value.api.skill;

import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

public class SkillPoint {
	private final ResourceLocation skillId;
	private final int amount;

	// 表示单件装备对某技能的技能点贡献
	public SkillPoint(ResourceLocation skillId, int amount) {
		this.skillId = Objects.requireNonNull(skillId, "skillId");
		if (amount < 0) {
			throw new IllegalArgumentException("Skill point amount must be non-negative");
		}
		this.amount = amount;
	}

	public ResourceLocation getSkillId() {
		return skillId;
	}

	public int getAmount() {
		return amount;
	}
}