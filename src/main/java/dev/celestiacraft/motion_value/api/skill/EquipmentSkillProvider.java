package dev.celestiacraft.motion_value.api.skill;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public interface EquipmentSkillProvider {
	// 按玩家、实际物品栈与来源返回技能点贡献
	List<SkillPoint> getSkillPoints(Player player, ItemStack stack, SkillEquipmentSource source);
}