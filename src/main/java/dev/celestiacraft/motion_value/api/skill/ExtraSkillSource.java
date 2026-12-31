package dev.celestiacraft.motion_value.api.skill;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public interface ExtraSkillSource {
	// 返回额外参与技能计点的实际物品栈
	List<ItemStack> getStacks(Player player);
}