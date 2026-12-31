package dev.celestiacraft.motion_value.common.curios;

import dev.celestiacraft.motion_value.api.decoration.DecorationSlotRules;
import net.minecraft.world.entity.EquipmentSlot;

import java.util.Set;

public class DecorationEventRules {
	private DecorationEventRules() {
	}

	// 武器槽变化会改变提供的槽位数
	public static boolean reconcileOnCurioChange(String identifier) {
		return HuntingWeaponSlot.SLOT.equals(identifier);
	}

	// 任意 Curios 装备变化都可能改变技能来源
	public static boolean skillRefreshOnCurioChange(String identifier) {
		return identifier != null;
	}

	// 装饰品槽位数量变化后对账并刷新技能
	public static boolean reconcileOnSlotModifiers(Set<String> types) {
		if (types == null) {
			return false;
		}
		for (String type : types) {
			if (DecorationSlotRules.isDecorationSlot(type)) {
				return true;
			}
		}
		return false;
	}

	// 仅四件护甲槽的变化影响槽位数
	public static boolean reconcileOnArmorChange(EquipmentSlot slot) {
		return slot != null && slot.getType() == EquipmentSlot.Type.ARMOR;
	}
}