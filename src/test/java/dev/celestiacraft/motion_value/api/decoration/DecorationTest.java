package dev.celestiacraft.motion_value.api.decoration;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class DecorationTest {
	private static int checks;

	public static void main(String[] args) throws Exception {
		testLevels();
		testCounts();
		testSum();
		testUuid();
		testReconcile();
		testResources();
		System.out.println("Decoration checks passed: " + checks);
	}

	private static void testLevels() {
		for (int level = 1; level <= 4; level++) {
			check(DecorationSlotRules.validLevel(level), "valid level");
			for (int decoration = 1; decoration <= 4; decoration++) {
				check(DecorationSlotRules.accepts(level, decoration) == (decoration <= level), "level match");
			}
		}
		check(!DecorationSlotRules.validLevel(0) && !DecorationSlotRules.validLevel(5), "invalid levels");
		check(!DecorationSlotRules.accepts(0, 1) && !DecorationSlotRules.accepts(1, 0), "zero level rejected");
		check(!DecorationSlotRules.accepts(5, 1) && !DecorationSlotRules.accepts(2, 5), "out of range rejected");
		check(DecorationSlotRules.slotName(3).equals("decoration_3"), "slot name");
		check(DecorationSlotRules.slotLevel("decoration_3") == 3, "slot level");
		check(DecorationSlotRules.slotLevel("decoration_5") == 0, "unknown slot level");
		check(DecorationSlotRules.slotLevel("ring") == 0, "foreign slot level");
		check(DecorationSlotRules.slotLevel(null) == 0, "null slot level");
		check(DecorationSlotRules.isDecorationSlot("decoration_1"), "decoration slot");
		check(!DecorationSlotRules.isDecorationSlot("hunting_weapon"), "weapon slot excluded");
		boolean thrown = false;
		try {
			DecorationSlotRules.requireLevel(5);
		} catch (IllegalArgumentException exception) {
			thrown = true;
		}
		check(thrown, "require valid level");
	}

	private static void testCounts() {
		DecorationSlotCounts empty = DecorationSlotCounts.empty();
		check(empty.isEmpty() && empty.total() == 0, "empty counts");
		DecorationSlotCounts counts = DecorationSlotCounts.of(1, 2, 3, 4);
		for (int level = 1; level <= 4; level++) {
			check(counts.get(level) == level, "count per level");
		}
		DecorationSlotCounts clamped = DecorationSlotCounts.of(-1, 2, -3, 4);
		check(clamped.get(1) == 0 && clamped.get(2) == 2 && clamped.get(3) == 0 && clamped.get(4) == 4, "negative clamped");
		DecorationSlotCounts single = DecorationSlotCounts.ofLevel(3, 2);
		check(single.get(3) == 2 && single.total() == 2, "single level counts");
		DecorationSlotCounts saturated = DecorationSlotCounts.of(Integer.MAX_VALUE, 0, 0, 0).add(DecorationSlotCounts.of(1, 0, 0, 0));
		check(saturated.get(1) == Integer.MAX_VALUE, "saturated addition");
		check(counts.equals(DecorationSlotCounts.of(1, 2, 3, 4)), "counts equality");
		check(counts.hashCode() == DecorationSlotCounts.of(1, 2, 3, 4).hashCode(), "counts hash");
		int[] array = counts.toArray();
		array[0] = 99;
		check(counts.get(1) == 1, "array copy isolated");
		boolean thrown = false;
		try {
			counts.get(5);
		} catch (IllegalArgumentException exception) {
			thrown = true;
		}
		check(thrown, "invalid get level");
	}

	private static void testSum() {
		List<DecorationSlotCounts> contributions = new ArrayList<>();
		contributions.add(DecorationSlotCounts.of(1, 0, 0, 0));
		contributions.add(DecorationSlotCounts.of(0, 2, 0, 0));
		contributions.add(DecorationSlotCounts.of(0, 0, 3, 0));
		contributions.add(DecorationSlotCounts.of(0, 0, 0, 4));
		contributions.add(DecorationSlotCounts.of(1, 1, 0, 0));
		contributions.add(null);
		DecorationSlotCounts total = DecorationSlotCounts.sum(contributions);
		check(total.get(1) == 2 && total.get(2) == 3 && total.get(3) == 3 && total.get(4) == 4, "weapon and armor sum");
		check(total.total() == 12, "total sum");
	}

	private static void testUuid() {
		Set<UUID> seen = new HashSet<>();
		for (int level = 1; level <= 4; level++) {
			UUID uuid = DecorationSlotApi.uuid(level);
			UUID expected = UUID.nameUUIDFromBytes(("motion_value:decoration_" + level).getBytes(StandardCharsets.UTF_8));
			check(uuid.equals(expected), "fixed uuid");
			check(seen.add(uuid), "unique uuid");
			check(DecorationSlotApi.uuid(level).equals(uuid), "stable uuid");
			check(DecorationSlotApi.modifierName(level).equals("motion_value:decoration_" + level), "modifier name");
			check(DecorationSlotApi.slotName(level).equals("decoration_" + level), "decoration query name");
		}
		check(DecorationSlotApi.slotId(1).equals(ResourceLocation.fromNamespaceAndPath("motion_value", "decoration_1")), "validator id");
	}

	private static void testReconcile() {
		FakeTarget target = new FakeTarget();
		Map<Integer, Double> before = new LinkedHashMap<>(target.foreign);
		DecorationSlotReconciler.Result first = DecorationSlotReconciler.reconcile(DecorationSlotCounts.of(1, 0, 2, 0), target);
		check(first.changed() && first.changed(1) && !first.changed(2) && first.changed(3) && !first.changed(4), "initial changes");
		check(first.changedLevels().size() == 2, "changed level count");
		check(target.own.size() == 2 && target.own.get(1) == 1.0D && target.own.get(3) == 2.0D, "initial own modifiers");
		check(target.sets == 2 && target.removes == 0, "initial target calls");
		DecorationSlotReconciler.Result second = DecorationSlotReconciler.reconcile(DecorationSlotCounts.of(1, 0, 2, 0), target);
		check(!second.changed() && target.sets == 2 && target.removes == 0, "idempotent reconcile");
		DecorationSlotReconciler.Result third = DecorationSlotReconciler.reconcile(DecorationSlotCounts.of(1, 1, 0, 4), target);
		check(!third.changed(1) && third.changed(2) && third.changed(3) && third.changed(4), "delta changes");
		check(target.sets == 4 && target.removes == 1, "delta target calls");
		check(target.own.size() == 3 && target.own.get(1) == 1.0D && target.own.get(2) == 1.0D && target.own.get(4) == 4.0D, "delta own modifiers");
		check(target.foreign.equals(before), "foreign preserved after delta");
		DecorationSlotReconciler.Result fourth = DecorationSlotReconciler.reconcile(DecorationSlotCounts.empty(), target);
		check(fourth.changed() && fourth.changed(1) && fourth.changed(2) && !fourth.changed(3) && fourth.changed(4), "shrink changes");
		check(target.sets == 4 && target.removes == 4 && target.own.isEmpty(), "shrink target calls");
		check(target.foreign.equals(before), "foreign preserved after shrink");
		target.own.put(1, Double.NaN);
		DecorationSlotReconciler.Result fifth = DecorationSlotReconciler.reconcile(DecorationSlotCounts.ofLevel(1, 2), target);
		check(fifth.changed(1) && target.own.get(1) == 2.0D && target.sets == 5 && target.removes == 4, "wrong modifier replaced");
	}

	private static void testResources() throws Exception {
		Path root = Path.of("").toAbsolutePath();
		while (root != null && !Files.isRegularFile(root.resolve("settings.gradle"))) {
			root = root.getParent();
		}
		check(root != null, "project root");
		Path folder = root.resolve("src/main/resources/data/motion_value/curios");
		JsonObject player = read(folder.resolve("entities/player.json"));
		JsonArray slots = player.getAsJsonArray("slots");
		Set<String> assigned = new HashSet<>();
		for (int index = 0; index < slots.size(); index++) {
			assigned.add(slots.get(index).getAsString());
		}
		check(assigned.contains("hunting_weapon"), "weapon slot assigned");
		for (int level = 1; level <= 4; level++) {
			String id = "decoration_" + level;
			check(assigned.contains(id), "decoration slot assigned");
			JsonObject slot = read(folder.resolve("slots/" + id + ".json"));
			check(slot.get("size").getAsInt() == 0, "decoration initial size");
			check(!slot.get("add_cosmetic").getAsBoolean(), "decoration non cosmetic");
			check(!slot.get("render_toggle").getAsBoolean(), "decoration no render toggle");
			JsonArray validators = slot.getAsJsonArray("validators");
			check(validators.size() == 1, "decoration validator count");
			check(validators.get(0).getAsString().equals("motion_value:" + id), "decoration validator id");
			check(DecorationSlotApi.slotId(level).toString().equals("motion_value:" + id), "registered validator id");
		}
	}

	private static JsonObject read(Path path) throws Exception {
		return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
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
		private int sets;
		private int removes;

		private FakeTarget() {
			for (int level = 1; level <= 4; level++) {
				foreign.put(level, Double.valueOf(5.0D + level));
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
	}
}