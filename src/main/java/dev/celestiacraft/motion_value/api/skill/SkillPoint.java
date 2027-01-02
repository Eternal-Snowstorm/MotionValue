package dev.celestiacraft.motion_value.api.skill;

import lombok.Getter;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

public class SkillPoint {
	@Getter
	private final ResourceLocation skillId;
	@Getter
	private final int amount;

	// 表示单件装备对某技能的技能点贡献
	public SkillPoint(ResourceLocation skillId, int amount) {
		this.skillId = Objects.requireNonNull(skillId, "skillId");
		if (amount < 0) {
			throw new IllegalArgumentException("Skill point amount must be non-negative");
		}
		this.amount = amount;
	}
}