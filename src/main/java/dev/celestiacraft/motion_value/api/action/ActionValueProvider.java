package dev.celestiacraft.motion_value.api.action;

import dev.celestiacraft.motion_value.api.rule.RuleValues;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public interface ActionValueProvider {
	// 提供本次招式变体与条件求值的数值快照
	RuleValues values(@Nullable LivingEntity actor, @Nullable ItemStack weapon);
}