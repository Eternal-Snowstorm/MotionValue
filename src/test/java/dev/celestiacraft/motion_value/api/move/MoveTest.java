package dev.celestiacraft.motion_value.api.move;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.celestiacraft.motion_value.api.rule.ConditionRegistry;
import dev.celestiacraft.motion_value.api.rule.EffectRegistry;
import dev.celestiacraft.motion_value.api.weapon.WeaponTraitRegistry;
import dev.celestiacraft.motion_value.common.event.MoveReloadListener;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.util.profiling.InactiveProfiler;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

public class MoveTest {
	private static final ResourceLocation WEAPON = id("blade");
	private static final ResourceLocation MONSTER = id("beast");
	private static final ResourceLocation FIRST = id("combo/first");
	private static final ResourceLocation NEXT = id("combo/next");
	private static final String ATTACKER = """
			{"kind":"weapon","attack":150,"multiplier":3,"affinity":-5,"max_sharpness":90,
			"modes":["test:sword"],"enhancements":["test:charged"]}
			""";
	private static final String MOVE = """
			{"attacker":"test:blade","type":"test:cut","mode":"test:sword","cooldown":6,
			"enhancements":["test:charged"],"costs":{"test:energy":2},
			"action":{"duration":10,"windows":[{"start":0,"end":6}]},
			"segments":[{"group":"main","windows":[{"start":1,"end":5}],"hit_stop":1,
			"volumes":[{"shape":"sphere","radius":1.25}],
			"damage":{"motion_value":25,"channels":[{"id":"motion_value:slash","damage_type":"motion_value:slash"}]},
			"impact":{"level":"stagger","levels":{
			"interrupt":{"time":1,"knockback":[0,0,0]},
			"stagger":{"time":2,"knockback":[0,0.5,0]},
			"sit_down":{"time":3,"knockback":[0,0.6,0]},
			"knockdown":{"time":4,"knockback":[0,0.8,0]},
			"launch":{"time":5,"knockback":[0,1,0]}}}}],
			"rules":[{"trigger":"motion_value:hit_post","effects":[{"id":"test:echo","args":{"n":2}}]}],
			"variants":[{"when":{"type":"all","children":[{"type":"charge","op":"ge","value":2},
			{"type":"custom","id":"test:ready"}]},"override":{"cooldown":4,"action":{"duration":12}}},
			{"when":{"type":"chance","value":1},"override":{"cooldown":3}}],
			"presentation":{"animation":"test:swing"},"extension":{"color":"red"}}
			""";
	private static int checks;

	public static void main(String[] args) throws Exception {
		ConditionRegistry.register(id("ready"), (context) -> {
			return true;
		});
		EffectRegistry.registerFactory(id("echo"), (params) -> {
			if (params.get("n").getAsInt() != 2) {
				throw new AssertionError("effect arguments");
			}
			return (event) -> {
				throw new AssertionError("Effects must not run during reload");
			};
		});
		testTraits();
		testDefinitions();
		testBranches();
		testPack();
		System.out.println("Move checks passed: " + checks);
	}

	private static void testTraits() {
		WeaponTraitRegistry.Key<Integer> key = WeaponTraitRegistry.register(id("capacity"), Integer.class, 0, (number) -> {
			return number >= 0;
		});
		WeaponTraitRegistry.bind(WEAPON, key, 6);
		check(WeaponTraitRegistry.get(WEAPON, key) == 6, "bound trait");
		check(WeaponTraitRegistry.get(MONSTER, key) == 0, "trait default");
		reject(() -> {
			WeaponTraitRegistry.bind(WEAPON, key, 1);
		});
		reject(() -> {
			WeaponTraitRegistry.bind(MONSTER, key, -1);
		});
	}

	private static void testDefinitions() {
		MoveRegistry registry = new MoveRegistry();
		List<String> errors = new ArrayList<>();
		JsonObject code = json(MOVE);
		registry.registerAttacker(WEAPON, json(ATTACKER));
		registry.registerMove(FIRST, code);
		code.addProperty("cooldown", 99);
		reject(() -> {
			registry.registerMove(FIRST, code);
		});
		registry.reload(Map.of(), Map.of(), errors::add);
		check(errors.isEmpty(), errors.toString());
		MoveRegistry.Snapshot original = registry.snapshot();
		MoveDefinition base = original.move(FIRST).orElseThrow();
		check(base.getCooldown() == 6 && base.getAttacker().getInitialSharpness() == 90, "code copy");
		check(original.movesFor(WEAPON).equals(List.of(base)), "moves by attacker");
		HitSegment segment = base.getSegments().get(0);
		check(segment.getDamage().getMotionValue() == 25.0F && segment.getImpact().staggerTicks() == 2, "hit");
		segment.getVolumes().get(0).remove("radius");
		base.getExtension().remove("color");
		check(segment.getVolumes().get(0).has("radius") && base.getExtension().has("color"), "defensive copies");
		AtomicInteger calls = new AtomicInteger();
		MoveDefinition first = base.firstMatch((condition) -> {
			calls.incrementAndGet();
			return true;
		});
		check(calls.get() == 1 && first.getCooldown() == 4 && first.getAction().getDuration() == 12, "first match");
		calls.set(0);
		MoveDefinition second = base.firstMatch((condition) -> {
			return calls.incrementAndGet() == 2;
		});
		check(second.getCooldown() == 3 && second.getAction().getDuration() == 10, "isolated overrides");
		check(base.firstMatch((condition) -> {
			return false;
		}) == base, "no match");
		registry.reload(Map.of(WEAPON, json(ATTACKER.replace("150", "170"))), Map.of(FIRST, code), errors::add);
		check(registry.snapshot().move(FIRST).orElseThrow().getCooldown() == 99, "pack override");
		check(registry.snapshot().attacker(WEAPON).orElseThrow().getAttack() == 170.0F, "attacker override");
		check(original.attacker(WEAPON).orElseThrow().getAttack() == 150.0F, "old snapshot");
		registry.reload(Map.of(), Map.of(), errors::add);
		check(registry.snapshot().move(FIRST).orElseThrow().getCooldown() == 6, "remove override");
		JsonObject multi = json(MOVE);
		JsonObject secondHit = multi.getAsJsonArray("segments").get(0).getAsJsonObject().deepCopy();
		secondHit.addProperty("group", "second");
		secondHit.getAsJsonObject("damage").addProperty("motion_value", 40);
		multi.getAsJsonArray("segments").add(secondHit);
		registry.reload(Map.of(), Map.of(FIRST, multi), errors::add);
		List<HitSegment> hits = registry.snapshot().move(FIRST).orElseThrow().getSegments();
		check(hits.size() == 2 && hits.get(0).getDamage().getMotionValue() == 25.0F
				&& hits.get(1).getDamage().getMotionValue() == 40.0F, "independent segments");
		JsonObject channel = secondHit.getAsJsonObject("damage").getAsJsonArray("channels").get(0).getAsJsonObject();
		secondHit.getAsJsonObject("damage").getAsJsonArray("channels").add(channel.deepCopy());
		JsonObject incomplete = json(MOVE);
		incomplete.getAsJsonArray("segments").get(0).getAsJsonObject().getAsJsonObject("impact")
				.getAsJsonObject("levels").remove("launch");
		for (String invalid : List.of(MOVE.replace("test:sword", "test:other"), MOVE.replace("test:charged", "test:x"),
				multi.toString(), incomplete.toString(), MOVE.replace("test:blade", "test:unknown"),
				MOVE.replace("test:echo", "test:unknown"), MOVE.replace("test:ready", "test:unknown"),
				MOVE.replace("motion_value:hit_post", "test:no_trigger"), MOVE.replace("motion_value:slash", "test:bad"),
				MOVE.replace("1.25", "-2"), MOVE.replace("\"end\":5", "\"end\":15"), MOVE.replace("25,", "-25,"),
				MOVE.replace("\"launch\"", "\"unknown\""), MOVE.replace("\"time\":2", "\"time\":-1"),
				MOVE.replace("\"duration\":12", "\"duration\":2"), MOVE.replace("\"cooldown\":4", "\"attacker\":1"))) {
			errors.clear();
			registry.reload(Map.of(), Map.of(FIRST, json(invalid)), errors::add);
			check(errors.size() == 1 && errors.get(0).contains(FIRST.toString()), "invalid override: " + invalid);
			check(registry.snapshot().move(FIRST).orElseThrow().getCooldown() == 6, "fallback");
		}
		errors.clear();
		registry.reload(Map.of(WEAPON, json(ATTACKER.replace("-5", "101"))), Map.of(), errors::add);
		check(errors.size() == 1 && registry.snapshot().move(FIRST).isPresent(), "invalid attacker fallback");
	}

	private static JsonObject branch(ResourceLocation owner, ResourceLocation target) {
		JsonObject move = json("""
				{"type":"test:step","action":{"duration":2,"branches":[{"start":0,"end":2}]}}
				""");
		move.addProperty("attacker", owner.toString());
		move.getAsJsonObject("action").getAsJsonArray("branches").get(0).getAsJsonObject().addProperty("move", target.toString());
		return move;
	}

	private static void testBranches() {
		List<String> errors = new ArrayList<>();
		MoveRegistry registry = new MoveRegistry();
		registry.registerAttacker(WEAPON, json(ATTACKER));
		registry.registerAttacker(MONSTER, json(ATTACKER.replace("weapon", "monster")));
		JsonObject a = branch(WEAPON, NEXT);
		JsonObject b = branch(WEAPON, FIRST);
		registry.reload(Map.of(), Map.of(FIRST, a, NEXT, b), errors::add);
		check(errors.isEmpty() && registry.snapshot().movesFor(WEAPON).size() == 2, "cyclic branches");
		registry.reload(Map.of(), Map.of(FIRST, a, NEXT, branch(WEAPON, id("missing"))), errors::add);
		check(registry.snapshot().movesFor(WEAPON).isEmpty(), "cascade");
		registry.reload(Map.of(), Map.of(FIRST, a, NEXT, branch(MONSTER, NEXT)), errors::add);
		check(registry.snapshot().move(FIRST).isEmpty() && registry.snapshot().movesFor(MONSTER).size() == 1, "foreign branch");
		registry.registerMove(FIRST, a);
		registry.registerMove(NEXT, b);
		errors.clear();
		registry.reload(Map.of(), Map.of(NEXT, branch(MONSTER, id("missing"))), errors::add);
		check(registry.snapshot().movesFor(WEAPON).size() == 2 && errors.size() == 1, "target fallback before pruning");
		ResourceLocation last = id("combo/last");
		registry.registerMove(last, branch(MONSTER, last));
		errors.clear();
		registry.reload(Map.of(), Map.of(NEXT, branch(MONSTER, last), last, branch(WEAPON, last)), errors::add);
		check(errors.size() == 1 && errors.get(0).contains(NEXT.toString())
				&& registry.snapshot().movesFor(WEAPON).size() == 3, "resolve downstream conflict first");
	}

	private static void testPack() throws Exception {
		Path root = Files.createTempDirectory("motion-value-pack");
		Path directory = root.resolve("data/test/motion_value");
		Path attacker = directory.resolve("attackers/blade.json");
		Path move = directory.resolve("moves/combo/first.json");
		try {
			Files.createDirectories(attacker.getParent());
			Files.createDirectories(move.getParent());
			Files.writeString(attacker, ATTACKER);
			Files.writeString(move, MOVE);
			reload(root);
			check(MoveRegistry.INSTANCE.snapshot().move(FIRST).isPresent(), "real pack path");
			Files.delete(move);
			reload(root);
			check(MoveRegistry.INSTANCE.snapshot().move(FIRST).isEmpty(), "removed pack file");
		} finally {
			Files.deleteIfExists(move);
			Files.deleteIfExists(attacker);
			Files.deleteIfExists(move.getParent());
			Files.deleteIfExists(move.getParent().getParent());
			Files.deleteIfExists(attacker.getParent());
			Files.deleteIfExists(directory);
			Files.deleteIfExists(directory.getParent());
			Files.deleteIfExists(directory.getParent().getParent());
			Files.deleteIfExists(root);
		}
	}

	private static void reload(Path root) {
		PathPackResources pack = new PathPackResources("test", root, false);
		try (MultiPackResourceManager manager = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(pack))) {
			PreparableReloadListener.PreparationBarrier barrier = new PreparableReloadListener.PreparationBarrier() {
				@Override
				public <T> CompletableFuture<T> wait(T value) {
					return CompletableFuture.completedFuture(value);
				}
			};
			new MoveReloadListener().reload(barrier, manager, InactiveProfiler.INSTANCE, InactiveProfiler.INSTANCE,
					Runnable::run, Runnable::run).join();
		}
	}

	private static JsonObject json(String data) {
		return JsonParser.parseString(data).getAsJsonObject();
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("test", path);
	}

	private static void reject(Runnable action) {
		try {
			action.run();
		} catch (IllegalArgumentException expected) {
			check(true, "expected rejection");
			return;
		}
		throw new AssertionError("Expected invalid registration");
	}

	private static void check(boolean ok, String label) {
		if (!ok) {
			throw new AssertionError(label);
		}
		checks++;
	}
}