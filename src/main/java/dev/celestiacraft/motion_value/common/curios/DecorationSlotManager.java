package dev.celestiacraft.motion_value.common.curios;

import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import dev.celestiacraft.motion_value.api.decoration.DecorationSlotApi;
import dev.celestiacraft.motion_value.api.decoration.DecorationSlotCounts;
import dev.celestiacraft.motion_value.api.decoration.DecorationSlotReconciler;
import dev.celestiacraft.motion_value.api.decoration.DecorationSlotRules;
import dev.celestiacraft.motion_value.api.skill.SkillApi;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class DecorationSlotManager {
	private static final Set<UUID> RECONCILING = ConcurrentHashMap.newKeySet();

	private DecorationSlotManager() {
	}

	// 使用方显式刷新入口
	public static void refresh(ServerPlayer player) {
		reconcile(player);
	}

	// 重算并以绝对数量幂等施加临时槽位修饰器
	public static boolean reconcile(ServerPlayer player) {
		requireServer(player);
		UUID playerId = player.getUUID();
		if (!begin(playerId)) {
			return false;
		}
		try {
			DecorationSlotCounts desired = DecorationSlotApi.getCounts(player);
			boolean changed = false;
			ICuriosItemHandler inventory = CuriosApi.getCuriosInventory(player).resolve().orElse(null);
			if (inventory != null) {
				changed = apply(desired, new CuriosAccess(inventory));
			}
			SkillApi.refresh(player);
			return changed;
		} finally {
			end(playerId);
		}
	}

	// 对账槽位修饰并触发 Curios 按需缩容
	static boolean apply(DecorationSlotCounts desired, DecorationCuriosAccess access) {
		CuriosTarget target = new CuriosTarget(access);
		DecorationSlotReconciler.Result result = DecorationSlotReconciler.reconcile(desired, target);
		if (result.changed()) {
			target.realize(result.changedLevels());
		}
		return result.changed();
	}

	// 进入玩家对账，阻止同步事件重入
	static boolean begin(UUID playerId) {
		if (playerId == null) {
			return false;
		}
		return RECONCILING.add(playerId);
	}

	static void end(UUID playerId) {
		if (playerId != null) {
			RECONCILING.remove(playerId);
		}
	}

	static boolean isReconciling(UUID playerId) {
		if (playerId == null) {
			return false;
		}
		return RECONCILING.contains(playerId);
	}

	private static void requireServer(ServerPlayer player) {
		if (player == null) {
			throw new IllegalArgumentException("player");
		}
		if (!player.serverLevel().getServer().isSameThread()) {
			throw new IllegalStateException("Decoration slots require the server thread");
		}
	}

	private static class CuriosTarget implements DecorationSlotReconciler.Target {
		private final DecorationCuriosAccess access;

		private CuriosTarget(DecorationCuriosAccess access) {
			this.access = access;
		}

		@Override
		public Double getAmount(int level) {
			Map<UUID, AttributeModifier> modifiers = access.getModifiers(level);
			if (modifiers == null) {
				return null;
			}
			UUID uuid = DecorationSlotApi.uuid(level);
			evictCached(access.getCachedModifiers(level), uuid);
			AttributeModifier modifier = modifiers.get(uuid);
			if (modifier == null) {
				return null;
			}
			if (modifier.getOperation() != AttributeModifier.Operation.ADDITION) {
				return Double.NaN;
			}
			return modifier.getAmount();
		}

		@Override
		public void set(int level, int amount) {
			Map<UUID, AttributeModifier> modifiers = access.getModifiers(level);
			if (modifiers == null) {
				return;
			}
			UUID uuid = DecorationSlotApi.uuid(level);
			evictCached(access.getCachedModifiers(level), uuid);
			if (modifiers.containsKey(uuid)) {
				remove(level);
			}
			AttributeModifier modifier = new AttributeModifier(uuid, DecorationSlotApi.modifierName(level), amount, AttributeModifier.Operation.ADDITION);
			access.addModifier(level, modifier);
		}

		@Override
		public void remove(int level) {
			Map<UUID, AttributeModifier> modifiers = access.getModifiers(level);
			if (modifiers == null) {
				return;
			}
			UUID uuid = DecorationSlotApi.uuid(level);
			evictCached(access.getCachedModifiers(level), uuid);
			if (!modifiers.containsKey(uuid)) {
				return;
			}
			access.removeModifier(level, uuid);
		}

		private void realize(Set<Integer> levels) {
			for (int level : levels) {
				access.realize(level);
			}
		}

		// 仅从缓存集合剔除本级本库 UUID
		private static void evictCached(Set<AttributeModifier> cached, UUID uuid) {
			if (cached == null || cached.isEmpty()) {
				return;
			}
			AttributeModifier own = null;
			for (AttributeModifier modifier : cached) {
				if (uuid.equals(modifier.getId())) {
					own = modifier;
					break;
				}
			}
			if (own != null) {
				cached.remove(own);
			}
		}
	}

	private static class CuriosAccess implements DecorationCuriosAccess {
		private final ICuriosItemHandler inventory;

		private CuriosAccess(ICuriosItemHandler inventory) {
			this.inventory = inventory;
		}

		@Override
		public Map<UUID, AttributeModifier> getModifiers(int level) {
			ICurioStacksHandler handler = handler(level);
			if (handler == null) {
				return null;
			}
			return handler.getModifiers();
		}

		@Override
		public Set<AttributeModifier> getCachedModifiers(int level) {
			ICurioStacksHandler handler = handler(level);
			if (handler == null) {
				return Collections.emptySet();
			}
			return handler.getCachedModifiers();
		}

		@Override
		public void addModifier(int level, AttributeModifier modifier) {
			Multimap<String, AttributeModifier> modifiers = LinkedHashMultimap.create();
			modifiers.put(DecorationSlotRules.slotName(level), modifier);
			inventory.addTransientSlotModifiers(modifiers);
		}

		@Override
		public void removeModifier(int level, UUID uuid) {
			Multimap<String, AttributeModifier> modifiers = LinkedHashMultimap.create();
			modifiers.put(DecorationSlotRules.slotName(level), new AttributeModifier(uuid, DecorationSlotApi.modifierName(level), 0.0D, AttributeModifier.Operation.ADDITION));
			inventory.removeSlotModifiers(modifiers);
		}

		@Override
		public void realize(int level) {
			ICurioStacksHandler handler = handler(level);
			if (handler != null) {
				handler.getSlots();
			}
		}

		private ICurioStacksHandler handler(int level) {
			return inventory.getStacksHandler(DecorationSlotRules.slotName(level)).orElse(null);
		}
	}
}