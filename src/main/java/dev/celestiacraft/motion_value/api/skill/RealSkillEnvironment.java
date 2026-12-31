package dev.celestiacraft.motion_value.api.skill;

import dev.celestiacraft.motion_value.MotionValue;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import top.matcha.somatics.api.modifier.DefenseModifierApi;
import top.matcha.somatics.api.modifier.ModifierKeys;
import top.matcha.somatics.api.playerstate.PlayerStateValueApi;
import top.matcha.somatics.api.playerstate.PlayerStateValueRegistry;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

class RealSkillEnvironment implements SkillEnvironment<ServerPlayer> {
	@Override
	public void addAttribute(ServerPlayer player, SkillAttributeModifier modifier) {
		try {
			AttributeInstance instance = player.getAttribute(modifier.getAttribute());
			if (instance == null) {
				return;
			}
			if (instance.getModifier(modifier.getUuid()) != null) {
				instance.removeModifier(modifier.getUuid());
			}
			AttributeModifier vanilla = new AttributeModifier(modifier.getUuid(), modifier.getName(),
					modifier.getAmount(), modifier.getOperation());
			instance.addTransientModifier(vanilla);
		} catch (RuntimeException exception) {
			MotionValue.LOGGER.warn("Failed to apply skill attribute {}: {}", modifier.getSkillId(),
					exception.getMessage());
		}
	}

	@Override
	public void removeAttribute(ServerPlayer player, SkillAttributeModifier modifier) {
		try {
			AttributeInstance instance = player.getAttribute(modifier.getAttribute());
			if (instance != null) {
				instance.removeModifier(modifier.getUuid());
			}
		} catch (RuntimeException exception) {
			MotionValue.LOGGER.warn("Failed to remove skill attribute {}: {}", modifier.getSkillId(),
					exception.getMessage());
		}
	}

	// SC 同键同来源直接覆写并调和上限，避免先移除造成截断
	@Override
	public void addStateLimit(ServerPlayer player, SkillStateLimitModifier modifier) {
		try {
			PlayerStateValueApi.addMaxModifier(player, modifier.getValueId(), modifier.getSourceId(),
					modifier.getOperation(), modifier.getValue(), modifier.getPriority(), -1);
		} catch (RuntimeException exception) {
			MotionValue.LOGGER.warn("Failed to apply skill state limit {}: {}", modifier.getSkillId(),
					exception.getMessage());
		}
	}

	@Override
	public void removeStateLimit(ServerPlayer player, SkillStateLimitModifier modifier) {
		try {
			PlayerStateValueApi.removeMaxModifier(player, modifier.getValueId(), modifier.getSourceId());
		} catch (RuntimeException exception) {
			MotionValue.LOGGER.warn("Failed to remove skill state limit {}: {}", modifier.getSkillId(),
					exception.getMessage());
		}
	}

	// 清理本库技能遗留的 SC 上限修正，避免崩溃后持久化残留
	static void removeStaleStateLimits(ServerPlayer player) {
		List<top.matcha.somatics.api.modifier.ModifierEntry> entries;
		try {
			entries = DefenseModifierApi.getModifiers(player);
		} catch (RuntimeException exception) {
			MotionValue.LOGGER.warn("Failed to inspect skill state limit modifiers: {}", exception.getMessage());
			return;
		}
		Map<ResourceLocation, ResourceLocation> keys = new LinkedHashMap<>();
		for (ResourceLocation valueId : PlayerStateValueRegistry.getAll().keySet()) {
			keys.put(ModifierKeys.playerStateMaxKey(valueId), valueId);
		}
		for (top.matcha.somatics.api.modifier.ModifierEntry entry : entries) {
			if (!SkillUuids.isStateLimitSource(entry.sourceId())) {
				continue;
			}
			ResourceLocation valueId = keys.get(entry.key());
			if (valueId == null) {
				continue;
			}
			try {
				PlayerStateValueApi.removeMaxModifier(player, valueId, entry.sourceId());
			} catch (RuntimeException exception) {
				MotionValue.LOGGER.warn("Failed to clean skill state limit {}: {}", entry.sourceId(),
						exception.getMessage());
			}
		}
	}
}