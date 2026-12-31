package dev.celestiacraft.motion_value.common.curios;

import dev.celestiacraft.motion_value.api.decoration.DecorationSlotApi;
import dev.celestiacraft.motion_value.api.decoration.DecorationSlotCounts;
import dev.celestiacraft.motion_value.api.decoration.DecorationSlotReconciler;
import dev.celestiacraft.motion_value.api.decoration.DecorationSlotRules;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class DecorationCuriosTest {
	private static int checks;

	public static void main(String[] args) {
		testEventRules();
		testStoreReconcile();
		testCachedModifierEviction();
		testGetSlotsRealization();
		testLifecycle();
		testReentrancyGuard();
		System.out.println("Decoration Curios checks passed: " + checks);
	}

	private static void testEventRules() {
		check(DecorationEventRules.reconcileOnCurioChange("hunting_weapon"), "weapon change reconciles");
		check(!DecorationEventRules.reconcileOnCurioChange("decoration_1"), "decoration change keeps counts");
		check(!DecorationEventRules.reconcileOnCurioChange("ring"), "other curio keeps counts");
		check(!DecorationEventRules.reconcileOnCurioChange(null), "null curio ignored");
		check(DecorationEventRules.skillRefreshOnCurioChange("hunting_weapon"), "weapon change refreshes skills");
		check(DecorationEventRules.skillRefreshOnCurioChange("decoration_2"), "decoration change refreshes skills");
		check(DecorationEventRules.skillRefreshOnCurioChange("ring"), "other curio refreshes skills");
		check(!DecorationEventRules.skillRefreshOnCurioChange(null), "null curio no refresh");
		check(DecorationEventRules.reconcileOnSlotModifiers(Set.of("decoration_1")), "slot modifier update reconciles");
		check(DecorationEventRules.reconcileOnSlotModifiers(Set.of("hunting_weapon", "decoration_4")), "mixed slot modifier update reconciles");
		check(!DecorationEventRules.reconcileOnSlotModifiers(Set.of("hunting_weapon")), "weapon slot modifier update ignored");
		check(!DecorationEventRules.reconcileOnSlotModifiers(Set.of()), "empty slot modifier update ignored");
		check(!DecorationEventRules.reconcileOnSlotModifiers(null), "null slot modifier update ignored");
		check(DecorationEventRules.reconcileOnArmorChange(EquipmentSlot.HEAD), "head change reconciles");
		check(DecorationEventRules.reconcileOnArmorChange(EquipmentSlot.CHEST), "chest change reconciles");
		check(DecorationEventRules.reconcileOnArmorChange(EquipmentSlot.LEGS), "legs change reconciles");
		check(DecorationEventRules.reconcileOnArmorChange(EquipmentSlot.FEET), "feet change reconciles");
		check(!DecorationEventRules.reconcileOnArmorChange(EquipmentSlot.MAINHAND), "mainhand change ignored");
		check(!DecorationEventRules.reconcileOnArmorChange(EquipmentSlot.OFFHAND), "offhand change ignored");
		check(!DecorationEventRules.reconcileOnArmorChange(null), "null armor slot ignored");
		for (int level = 1; level <= 4; level++) {
			check(DecorationSlotRules.slotName(level).equals("decoration_" + level), "curio query name");
		}
	}

	private static void testStoreReconcile() {
		FakeTarget target = new FakeTarget();
		check(target.foreignIntact(), "initial foreign modifiers");
		check(target.itemsIntact(), "initial items");
		DecorationSlotReconciler.Result first = DecorationSlotReconciler.reconcile(DecorationSlotCounts.of(2, 0, 1, 0), target);
		check(first.changed() && target.ownAmount(1) == 2.0D && target.ownAmount(3) == 1.0D, "absolute apply");
		check(target.sets == 2 && target.removes == 0, "apply calls");
		check(target.foreignIntact() && target.itemsIntact(), "foreign preserved after apply");
		DecorationSlotReconciler.Result repeat = DecorationSlotReconciler.reconcile(DecorationSlotCounts.of(2, 0, 1, 0), target);
		check(!repeat.changed() && target.sets == 2 && target.removes == 0, "idempotent apply");
		DecorationSlotReconciler.Result update = DecorationSlotReconciler.reconcile(DecorationSlotCounts.of(1, 0, 1, 3), target);
		check(update.changed(1) && !update.changed(2) && !update.changed(3) && update.changed(4), "absolute delta");
		check(target.ownAmount(1) == 1.0D && target.ownAmount(4) == 3.0D, "delta values");
		check(target.foreignIntact() && target.itemsIntact(), "foreign preserved after delta");
		DecorationSlotReconciler.Result shrink = DecorationSlotReconciler.reconcile(DecorationSlotCounts.empty(), target);
		check(shrink.changed() && target.ownAmount(1) == null && target.ownAmount(3) == null && target.ownAmount(4) == null, "shrink removes own only");
		check(target.foreignIntact() && target.itemsIntact(), "shrink leaves items to Curios");
		DecorationSlotReconciler.reconcile(DecorationSlotCounts.of(2, 0, 0, 1), target);
		target.clearOwn();
		DecorationSlotReconciler.Result reset = DecorationSlotReconciler.reconcile(DecorationSlotCounts.of(2, 0, 0, 1), target);
		check(reset.changed(1) && !reset.changed(2) && !reset.changed(3) && reset.changed(4), "reset reapplies own");
		check(target.ownAmount(1) == 2.0D && target.ownAmount(4) == 1.0D, "reset values");
		check(target.foreignIntact() && target.itemsIntact(), "reset preserves foreign");
	}

	private static void testCachedModifierEviction() {
		FakeAccess access = new FakeAccess();
		access.addOwnCached(1, 2.0D);
		check(access.cachedHasOwn(1), "cached own seeded");
		check(access.cachedHasForeign(1), "cached foreign seeded");
		boolean matched = DecorationSlotManager.apply(DecorationSlotCounts.of(2, 0, 0, 0), access);
		check(!matched, "matching cached modifier no change");
		check(!access.cachedHasOwn(1), "cached own evicted");
		check(access.cachedHasForeign(1), "cached foreign preserved");
		check(access.ownAmount(1) == 2.0D, "own modifier remains");
		check(access.foreignIntact(), "foreign modifiers preserved");
		access.simulateCuriosCachedClear();
		check(access.ownAmount(1) == 2.0D, "own survives curios cache clear");
		check(access.normalForeignIntact(), "foreign survives curios cache clear");
		access.clearAllOwn();
		access.addOwnCached(2, 1.0D);
		boolean replaced = DecorationSlotManager.apply(DecorationSlotCounts.of(0, 3, 0, 0), access);
		check(replaced, "cached own replacement changes");
		check(!access.cachedHasOwn(2), "cached own evicted on replace");
		check(access.ownAmount(2) == 3.0D, "replaced amount");
		access.simulateCuriosCachedClear();
		check(access.ownAmount(2) == 3.0D, "replaced own survives cache clear");
		check(access.normalForeignIntact(), "foreign preserved after replace");
		check(access.itemsIntact(), "items untouched after replace");
	}

	private static void testGetSlotsRealization() {
		FakeAccess access = new FakeAccess();
		boolean grown = DecorationSlotManager.apply(DecorationSlotCounts.of(2, 0, 0, 0), access);
		check(grown && access.ownAmount(1) == 2.0D, "slot grow applied");
		check(access.getSlotsCalls(1) == 1, "grow realized via getSlots");
		check(access.realizedSlots(1) == 2, "grow slot count");
		check(access.getSlotsCalls(2) == 0, "unchanged level not realized");
		check(access.itemsIntact(), "grow leaves items to Curios");
		access.resetGetSlotsCalls();
		boolean shrunk = DecorationSlotManager.apply(DecorationSlotCounts.of(1, 0, 0, 0), access);
		check(shrunk && access.ownAmount(1) == 1.0D, "slot shrink applied");
		check(access.getSlotsCalls(1) == 1, "shrink realized via getSlots");
		check(access.realizedSlots(1) == 1, "shrink slot count");
		check(access.itemsIntact(), "shrink leaves items to Curios");
		access.resetGetSlotsCalls();
		boolean empty = DecorationSlotManager.apply(DecorationSlotCounts.empty(), access);
		check(empty && access.ownAmount(1) == null, "full shrink removes own");
		check(access.getSlotsCalls(1) == 1 && access.realizedSlots(1) == 0, "full shrink realized");
		check(access.itemsIntact() && access.foreignIntact(), "full shrink preserves foreign and items");
	}

	private static void testLifecycle() {
		FakeAccess access = new FakeAccess();
		DecorationSlotCounts login = DecorationSlotCounts.of(1, 0, 1, 0);
		access.addOwnCached(1, 1.0D);
		access.addOwnCached(3, 1.0D);
		DecorationSlotManager.apply(login, access);
		check(!access.cachedHasOwn(1) && !access.cachedHasOwn(3), "login evicts cached own");
		access.simulateCuriosCachedClear();
		check(access.ownAmount(1) == 1.0D && access.ownAmount(3) == 1.0D, "login own survives tick cache clear");
		int sets = access.sets();
		DecorationSlotManager.apply(login, access);
		check(access.sets() == sets && access.normalForeignIntact(), "dimension idempotent");
		boolean shrunk = DecorationSlotManager.apply(DecorationSlotCounts.of(1, 0, 0, 0), access);
		check(shrunk && access.ownAmount(3) == null, "equipment shrink removes level 3");
		check(access.realizedSlots(3) == 0, "equipment shrink realized");
		access.clearAllOwn();
		boolean reload = DecorationSlotManager.apply(login, access);
		check(reload && access.ownAmount(1) == 1.0D && access.ownAmount(3) == 1.0D, "reload reconciles");
		check(access.realizedSlots(1) == 1 && access.realizedSlots(3) == 1, "reload realized");
		access.clearAllOwn();
		access.addOwnCached(1, 1.0D);
		access.addOwnCached(3, 1.0D);
		DecorationSlotManager.apply(login, access);
		access.simulateCuriosCachedClear();
		check(access.ownAmount(1) == 1.0D && access.ownAmount(3) == 1.0D, "relog survives cache clear");
		DecorationSlotCounts changed = DecorationSlotCounts.of(2, 1, 0, 0);
		DecorationSlotManager.apply(changed, access);
		check(access.ownAmount(1) == 2.0D && access.ownAmount(2) == 1.0D && access.ownAmount(3) == null, "equipment values");
		boolean full = DecorationSlotManager.apply(DecorationSlotCounts.empty(), access);
		check(full && access.ownAmount(1) == null && access.ownAmount(2) == null, "full inventory shrink");
		check(access.realizedSlots(1) == 0 && access.realizedSlots(2) == 0, "full shrink realized");
		check(access.normalForeignIntact() && access.itemsIntact(), "shrink returns items via Curios");
	}

	private static void testReentrancyGuard() {
		UUID id = identity("decoration_reentrancy");
		check(DecorationSlotManager.begin(id), "first reconcile enters");
		check(DecorationSlotManager.isReconciling(id), "reconciling tracked");
		check(!DecorationSlotManager.begin(id), "reentrant reconcile blocked");
		DecorationSlotManager.end(id);
		check(!DecorationSlotManager.isReconciling(id), "guard released");
		check(DecorationSlotManager.begin(id), "reconcile can enter again");
		DecorationSlotManager.end(id);
		check(!DecorationSlotManager.begin(null), "null player rejected");
		check(!DecorationSlotManager.isReconciling(null), "null player not tracked");
	}

	private static UUID identity(String text) {
		return UUID.nameUUIDFromBytes(text.getBytes(StandardCharsets.UTF_8));
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
		checks++;
	}

	private static class FakeTarget implements DecorationSlotReconciler.Target {
		private final Map<Integer, Double> own = new LinkedHashMap<>();
		private final Map<Integer, Double> foreign = new LinkedHashMap<>();
		private final Map<Integer, String> items = new LinkedHashMap<>();
		private int sets;
		private int removes;

		private FakeTarget() {
			for (int level = DecorationSlotRules.MIN_LEVEL; level <= DecorationSlotRules.MAX_LEVEL; level++) {
				foreign.put(level, 5.0D + level);
				items.put(level, "decoration_item_" + level);
			}
		}

		@Override
		public Double getAmount(int level) {
			return own.get(level);
		}

		@Override
		public void set(int level, int amount) {
			own.put(level, Double.valueOf(amount));
			sets++;
		}

		@Override
		public void remove(int level) {
			own.remove(level);
			removes++;
		}

		private void clearOwn() {
			own.clear();
		}

		private Double ownAmount(int level) {
			return own.get(level);
		}

		private boolean foreignIntact() {
			for (int level = DecorationSlotRules.MIN_LEVEL; level <= DecorationSlotRules.MAX_LEVEL; level++) {
				if (foreign.get(level) == null || foreign.get(level).doubleValue() != 5.0D + level) {
					return false;
				}
			}
			return true;
		}

		private boolean itemsIntact() {
			for (int level = DecorationSlotRules.MIN_LEVEL; level <= DecorationSlotRules.MAX_LEVEL; level++) {
				if (!("decoration_item_" + level).equals(items.get(level))) {
					return false;
				}
			}
			return true;
		}
	}

	private static class FakeAccess implements DecorationCuriosAccess {
		private final Map<Integer, Map<UUID, AttributeModifier>> modifiers = new LinkedHashMap<>();
		private final Map<Integer, Set<AttributeModifier>> cached = new LinkedHashMap<>();
		private final Map<Integer, Map<UUID, Double>> foreign = new LinkedHashMap<>();
		private final Map<Integer, Map<String, String>> items = new LinkedHashMap<>();
		private final Map<Integer, Integer> sets = new LinkedHashMap<>();
		private final Map<Integer, Integer> removes = new LinkedHashMap<>();
		private final Map<Integer, Integer> getSlotsCalls = new LinkedHashMap<>();
		private final Map<Integer, Integer> realizedSlots = new LinkedHashMap<>();
		private final Map<Integer, Boolean> pendingResize = new LinkedHashMap<>();

		private FakeAccess() {
			for (int level = DecorationSlotRules.MIN_LEVEL; level <= DecorationSlotRules.MAX_LEVEL; level++) {
				UUID foreignId = identity("other_mod:slot_" + level);
				UUID foreignCachedId = identity("other_mod:cached_" + level);
				AttributeModifier foreignModifier = new AttributeModifier(foreignId, "other", 7.0D + level, AttributeModifier.Operation.ADDITION);
				AttributeModifier foreignCached = new AttributeModifier(foreignCachedId, "other_cached", 1.0D, AttributeModifier.Operation.ADDITION);
				Map<UUID, AttributeModifier> entries = new LinkedHashMap<>();
				entries.put(foreignId, foreignModifier);
				entries.put(foreignCachedId, foreignCached);
				modifiers.put(level, entries);
				Set<AttributeModifier> cachedEntries = new LinkedHashSet<>();
				cachedEntries.add(foreignCached);
				cached.put(level, cachedEntries);
				Map<UUID, Double> foreignAmounts = new LinkedHashMap<>();
				foreignAmounts.put(foreignId, Double.valueOf(7.0D + level));
				foreignAmounts.put(foreignCachedId, Double.valueOf(1.0D));
				foreign.put(level, foreignAmounts);
				Map<String, String> itemEntries = new LinkedHashMap<>();
				itemEntries.put("item", "decoration_item_" + level);
				items.put(level, itemEntries);
				sets.put(level, 0);
				removes.put(level, 0);
				getSlotsCalls.put(level, 0);
				realizedSlots.put(level, 0);
				pendingResize.put(level, false);
			}
		}

		@Override
		public Map<UUID, AttributeModifier> getModifiers(int level) {
			return modifiers.get(level);
		}

		@Override
		public Set<AttributeModifier> getCachedModifiers(int level) {
			return cached.get(level);
		}

		@Override
		public void addModifier(int level, AttributeModifier modifier) {
			modifiers.get(level).put(modifier.getId(), modifier);
			sets.put(level, sets.get(level) + 1);
			pendingResize.put(level, true);
		}

		@Override
		public void removeModifier(int level, UUID uuid) {
			if (modifiers.get(level).remove(uuid) != null) {
				removes.put(level, removes.get(level) + 1);
				pendingResize.put(level, true);
			}
		}

		@Override
		public void realize(int level) {
			getSlotsCalls.put(level, getSlotsCalls.get(level) + 1);
			if (pendingResize.get(level)) {
				pendingResize.put(level, false);
				Double own = ownAmount(level);
				if (own == null) {
					realizedSlots.put(level, 0);
				} else {
					realizedSlots.put(level, own.intValue());
				}
			}
		}

		private void addOwnCached(int level, double amount) {
			AttributeModifier own = new AttributeModifier(DecorationSlotApi.uuid(level), DecorationSlotApi.modifierName(level), amount, AttributeModifier.Operation.ADDITION);
			modifiers.get(level).put(own.getId(), own);
			cached.get(level).add(own);
		}

		private void clearAllOwn() {
			for (int level = DecorationSlotRules.MIN_LEVEL; level <= DecorationSlotRules.MAX_LEVEL; level++) {
				UUID own = DecorationSlotApi.uuid(level);
				modifiers.get(level).remove(own);
				AttributeModifier target = null;
				for (AttributeModifier modifier : cached.get(level)) {
					if (own.equals(modifier.getId())) {
						target = modifier;
						break;
					}
				}
				if (target != null) {
					cached.get(level).remove(target);
				}
			}
		}

		private void simulateCuriosCachedClear() {
			for (int level = DecorationSlotRules.MIN_LEVEL; level <= DecorationSlotRules.MAX_LEVEL; level++) {
				for (AttributeModifier modifier : cached.get(level)) {
					modifiers.get(level).remove(modifier.getId());
				}
				cached.get(level).clear();
			}
		}

		private void resetGetSlotsCalls() {
			for (int level = DecorationSlotRules.MIN_LEVEL; level <= DecorationSlotRules.MAX_LEVEL; level++) {
				getSlotsCalls.put(level, 0);
			}
		}

		private int sets() {
			int total = 0;
			for (int level = DecorationSlotRules.MIN_LEVEL; level <= DecorationSlotRules.MAX_LEVEL; level++) {
				total += sets.get(level);
			}
			return total;
		}

		private Double ownAmount(int level) {
			AttributeModifier own = modifiers.get(level).get(DecorationSlotApi.uuid(level));
			if (own == null) {
				return null;
			}
			return Double.valueOf(own.getAmount());
		}

		private boolean cachedHasOwn(int level) {
			UUID own = DecorationSlotApi.uuid(level);
			for (AttributeModifier modifier : cached.get(level)) {
				if (own.equals(modifier.getId())) {
					return true;
				}
			}
			return false;
		}

		private boolean cachedHasForeign(int level) {
			for (AttributeModifier modifier : cached.get(level)) {
				if (identity("other_mod:cached_" + level).equals(modifier.getId())) {
					return true;
				}
			}
			return false;
		}

		private int getSlotsCalls(int level) {
			return getSlotsCalls.get(level);
		}

		private int realizedSlots(int level) {
			return realizedSlots.get(level);
		}

		private boolean foreignIntact() {
			for (int level = DecorationSlotRules.MIN_LEVEL; level <= DecorationSlotRules.MAX_LEVEL; level++) {
				for (Map.Entry<UUID, Double> entry : foreign.get(level).entrySet()) {
					AttributeModifier modifier = modifiers.get(level).get(entry.getKey());
					if (modifier == null) {
						return false;
					}
					if (Double.compare(modifier.getAmount(), entry.getValue().doubleValue()) != 0) {
						return false;
					}
				}
			}
			return true;
		}

		private boolean normalForeignIntact() {
			for (int level = DecorationSlotRules.MIN_LEVEL; level <= DecorationSlotRules.MAX_LEVEL; level++) {
				AttributeModifier modifier = modifiers.get(level).get(identity("other_mod:slot_" + level));
				if (modifier == null) {
					return false;
				}
				if (Double.compare(modifier.getAmount(), 7.0D + level) != 0) {
					return false;
				}
			}
			return true;
		}

		private boolean itemsIntact() {
			for (int level = DecorationSlotRules.MIN_LEVEL; level <= DecorationSlotRules.MAX_LEVEL; level++) {
				if (!("decoration_item_" + level).equals(items.get(level).get("item"))) {
					return false;
				}
			}
			return true;
		}
	}
}