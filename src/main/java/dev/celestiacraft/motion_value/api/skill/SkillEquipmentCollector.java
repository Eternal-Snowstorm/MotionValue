package dev.celestiacraft.motion_value.api.skill;

import dev.celestiacraft.motion_value.MotionValue;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

class SkillEquipmentCollector {
	private SkillEquipmentCollector() {
	}

	// 枚举护甲、Curios 非外观槽与显式附加来源并汇总技能点
	static Map<ResourceLocation, Integer> collectPoints(ServerPlayer player) {
		Map<ResourceLocation, Long> totals = new LinkedHashMap<>();
		NonNullList<ItemStack> armor = player.getInventory().armor;
		for (int index = 0; index < armor.size() && index < 4; index++) {
			collect(player, armor.get(index), SkillEquipmentSource.armor(index), totals);
		}
		Optional<ICuriosItemHandler> resolved = CuriosApi.getCuriosInventory(player).resolve();
		if (resolved.isPresent()) {
			Map<String, ICurioStacksHandler> curios = resolved.get().getCurios();
			List<String> identifiers = new ArrayList<>(curios.keySet());
			Collections.sort(identifiers);
			for (String identifier : identifiers) {
				ICurioStacksHandler handler = curios.get(identifier);
				if (handler == null || handler.getStacks() == null) {
					continue;
				}
				IDynamicStackHandler stacks = handler.getStacks();
				for (int slot = 0; slot < stacks.getSlots(); slot++) {
					ItemStack stack = stacks.getStackInSlot(slot);
					collect(player, stack, SkillEquipmentSource.curios(identifier, slot), totals);
				}
			}
		}
		for (Map.Entry<ResourceLocation, ExtraSkillSource> entry : SkillRegistry.getExtraSources().entrySet()) {
			List<ItemStack> stacks;
			try {
				stacks = entry.getValue().getStacks(player);
			} catch (RuntimeException exception) {
				MotionValue.LOGGER.warn("Failed to collect extra skill source {}: {}", entry.getKey(),
						exception.getMessage());
				continue;
			}
			if (stacks == null) {
				continue;
			}
			for (int index = 0; index < stacks.size(); index++) {
				collect(player, stacks.get(index), SkillEquipmentSource.extra(entry.getKey(), index), totals);
			}
		}
		Map<ResourceLocation, Integer> points = new LinkedHashMap<>();
		for (Map.Entry<ResourceLocation, Long> entry : totals.entrySet()) {
			points.put(entry.getKey(), entry.getValue().intValue());
		}
		return points;
	}

	private static void collect(ServerPlayer player, ItemStack stack, SkillEquipmentSource source,
			Map<ResourceLocation, Long> totals) {
		if (stack == null || stack.isEmpty()) {
			return;
		}
		EquipmentSkillProvider provider = SkillRegistry.getProvider(stack.getItem());
		if (provider == null) {
			return;
		}
		List<SkillPoint> points;
		try {
			points = provider.getSkillPoints(player, stack, source);
		} catch (RuntimeException exception) {
			MotionValue.LOGGER.warn("Failed to resolve skill points for {}: {}", source, exception.getMessage());
			return;
		}
		if (points == null) {
			return;
		}
		for (SkillPoint point : points) {
			if (point == null || point.getAmount() <= 0) {
				continue;
			}
			ResourceLocation skillId = point.getSkillId();
			long current = totals.getOrDefault(skillId, 0L);
			long next = current + point.getAmount();
			if (next > Integer.MAX_VALUE) {
				next = Integer.MAX_VALUE;
			}
			totals.put(skillId, next);
		}
	}
}