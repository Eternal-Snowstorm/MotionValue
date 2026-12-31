package dev.celestiacraft.motion_value.api.hunting;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.celestiacraft.motion_value.api.move.MoveRegistry;
import net.minecraft.resources.ResourceLocation;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class HuntingTest {
	private static int checks;

	public static void main(String[] args) throws Exception {
		testSession();
		testWeapons();
		testSlots();
		System.out.println("Hunting checks passed: " + checks);
	}

	private static void testSession() {
		HuntingSession<String> session = new HuntingSession<>();
		String weapon = "blade";
		String replacement = new String(weapon);
		check(session.takeDirty() && !session.takeDirty(), "initial sync once");
		check(activate(session, true, false, weapon) == HuntingModeEvent.Failure.NO_WEAPON, "empty slot");
		check(session.replace(weapon) && !session.isActive(), "equipping does not activate");
		check(activate(session, false, false, weapon) == HuntingModeEvent.Failure.NOT_ALIVE, "dead player");
		check(activate(session, true, true, weapon) == HuntingModeEvent.Failure.CANCELED, "canceled");
		check(activate(session, true, false, replacement) == HuntingModeEvent.Failure.WEAPON_CHANGED, "changed in request");
		check(session.activate(() -> {
			return true;
		}, () -> {
			check(activate(session, true, false, weapon) == HuntingModeEvent.Failure.ALREADY_ACTIVE, "recursive activation");
			return false;
		}, () -> {
			return weapon;
		}) == null && session.isActive(), "activated");
		check(activate(session, true, false, weapon) == HuntingModeEvent.Failure.ALREADY_ACTIVE, "already active");
		check(!session.replace(weapon) && session.isActive(), "same stack");
		check(session.deactivate() && session.weapon() == weapon && !session.isActive(), "manual exit preserves weapon");
		check(!session.deactivate(), "exit once");
		check(activate(session, true, false, weapon) == null, "reactivate");
		check(session.replace(replacement) && !session.isActive(), "same item, different stack");
		check(activate(session, true, false, replacement) == null, "new stack");
		check(session.replace(null) && !session.isActive(), "slot removed");
		session.markDirty();
		session.markDirty();
		check(session.takeDirty() && !session.takeDirty(), "coalesced updates");
	}

	private static HuntingModeEvent.Failure activate(HuntingSession<String> session, boolean alive, boolean cancel, String current) {
		return session.activate(() -> {
			return alive;
		}, () -> {
			return cancel;
		}, () -> {
			return current;
		});
	}

	private static void testWeapons() {
		ResourceLocation blade = ResourceLocation.parse("test:blade");
		ResourceLocation beast = ResourceLocation.parse("test:beast");
		MoveRegistry.INSTANCE.reload(Map.of(blade, JsonParser.parseString("{\"kind\":\"weapon\",\"attack\":1}"),
				beast, JsonParser.parseString("{\"kind\":\"monster\",\"attack\":2}")), Map.of(), HuntingTest::unexpected);
		check(MoveRegistry.INSTANCE.snapshot().weaponIds().equals(Set.of(blade)), "exclude monsters");
		MoveRegistry.INSTANCE.reload(Map.of(), Map.of(), HuntingTest::unexpected);
		check(MoveRegistry.INSTANCE.snapshot().weaponIds().isEmpty(), "reload removes weapon");
	}

	private static void unexpected(String message) {
		throw new AssertionError(message);
	}

	private static void testSlots() throws Exception {
		Path root = Path.of("").toAbsolutePath();
		while (root != null && !Files.isRegularFile(root.resolve("settings.gradle"))) {
			root = root.getParent();
		}
		Path folder = root.resolve("src/main/resources/data/motion_value/curios");
		JsonObject player = read(folder.resolve("entities/player.json"));
		check(player.getAsJsonArray("entities").get(0).getAsString().equals("minecraft:player"), "player slots");
		JsonArray slots = player.getAsJsonArray("slots");
		check(slots.size() == 5, "five slots");
		Set<String> ids = new HashSet<>();
		for (int i = 0; i < slots.size(); i++) {
			String id = slots.get(i).getAsString();
			check(ids.add(id), "unique slot");
			JsonObject slot = read(folder.resolve("slots/" + id + ".json"));
			check(slot.get("size").getAsInt() == (id.equals("hunting_weapon") ? 1 : 0), "initial size");
			check(slot.getAsJsonArray("validators").get(0).getAsString().equals("motion_value:" + id), "predicate");
		}
		check(ids.equals(Set.of("hunting_weapon", "decoration_1", "decoration_2", "decoration_3", "decoration_4")), "slot ids");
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
}