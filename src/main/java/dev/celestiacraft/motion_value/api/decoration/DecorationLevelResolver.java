package dev.celestiacraft.motion_value.api.decoration;

import net.minecraft.world.item.ItemStack;

@FunctionalInterface
public interface DecorationLevelResolver {
	// 返回装饰品等级，非 1-4 等级按不接受处理
	int getLevel(ItemStack stack);
}