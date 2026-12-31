package dev.celestiacraft.motion_value.api.decoration;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

public interface EquipmentDecorationProvider {
	// 返回当前装备提供的各等级槽位数，空值按零处理
	DecorationSlotCounts getSlots(ServerPlayer player, ItemStack stack, DecorationEquipment equipment);
}