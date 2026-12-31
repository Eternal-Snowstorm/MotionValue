package dev.celestiacraft.motion_value.api.reaction;

import dev.celestiacraft.motion_value.api.rule.RuleValues;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

public interface ReactionValueProvider {
	// 返回防守方本次反应求值使用的数值快照
	@Nullable
	RuleValues values(LivingEntity actor);
}