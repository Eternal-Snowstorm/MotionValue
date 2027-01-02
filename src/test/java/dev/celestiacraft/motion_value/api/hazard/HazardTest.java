package dev.celestiacraft.motion_value.api.hazard;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.move.MoveRegistry;
import dev.celestiacraft.motion_value.api.rule.EffectRegistry;
import dev.celestiacraft.motion_value.api.rule.HazardEffect;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public class HazardTest {
	private static final String ATTACKER = """
			{"kind":"weapon","attack":100,"multiplier":1,"affinity":0,"max_sharpness":90}
			""";
	private static final String MOVE = """
			{"attacker":"test:hazard_blade","type":"test:cut","action":{"duration":4},"segments":[
			{"group":"first","windows":[{"start":0,"end":1}],"volumes":[{"shape":"sphere","radius":1.0}],
			"damage":{"motion_value":10,"channels":[{"id":"motion_value:slash","damage_type":"motion_value:slash"}]}},
			{"group":"second","windows":[{"start":0,"end":1}],"volumes":[{"shape":"sphere","radius":1.0}],
			"damage":{"motion_value":10,"channels":[{"id":"motion_value:slash","damage_type":"motion_value:slash"}]}}
			]}
			""";
	private static int checks;

	public static void main(String[] args) {
		testDefinition();
		testRegistry();
		testSchedule();
		testPlacement();
		testSegmentRange();
		testEffectArguments();
		testEffectRegistration();
		testSpawnGuards();
		System.out.println("Hazard checks passed: " + checks);
	}

	private static void testDefinition() {
		ResourceLocation id = id("aura");
		HazardDefinition definition = new HazardDefinition(id, 2.5D, 2, 4, 15, false);
		check(id.equals(definition.getId()), "definition id");
		check(definition.getRadius() == 2.5D, "definition radius");
		check(definition.getDelayTicks() == 2, "definition delay");
		check(definition.getIntervalTicks() == 4, "definition interval");
		check(definition.getLifetimeTicks() == 15, "definition lifetime");
		check(!definition.isFollowCaster(), "definition fixed center");
		check(definition.getSegment() == 0, "default segment is zero");
		HazardDefinition following = new HazardDefinition(id("following"), 1.0D, 0, 1, 1, true, 2);
		check(following.isFollowCaster(), "definition follow caster");
		check(following.getSegment() == 2, "definition custom segment");
		HazardDefinition maxRadius = new HazardDefinition(id("max_radius"), HazardDefinition.MAX_RADIUS, 0, 1, 2, false, 0);
		check(maxRadius.getRadius() == HazardDefinition.MAX_RADIUS, "max radius accepted");
		check(!HazardDefinition.validRadius(0.0D), "zero radius invalid");
		check(!HazardDefinition.validRadius(-1.0D), "negative radius invalid");
		check(!HazardDefinition.validRadius(Double.NaN), "nan radius invalid");
		check(!HazardDefinition.validRadius(Double.POSITIVE_INFINITY), "infinite radius invalid");
		check(HazardDefinition.validRadius(HazardDefinition.MAX_RADIUS), "limit radius valid");
		check(!HazardDefinition.validRadius(HazardDefinition.MAX_RADIUS + 0.01D), "over limit radius invalid");
		expect(IllegalArgumentException.class, () -> {
			new HazardDefinition(id("bad_radius"), 0.0D, 0, 1, 5, false);
		});
		expect(IllegalArgumentException.class, () -> {
			new HazardDefinition(id("negative_radius"), -1.0D, 0, 1, 5, false);
		});
		expect(IllegalArgumentException.class, () -> {
			new HazardDefinition(id("nan_radius"), Double.NaN, 0, 1, 5, false);
		});
		expect(IllegalArgumentException.class, () -> {
			new HazardDefinition(id("infinite_radius"), Double.POSITIVE_INFINITY, 0, 1, 5, false);
		});
		expect(IllegalArgumentException.class, () -> {
			new HazardDefinition(id("huge_radius"), Double.MAX_VALUE, 0, 1, 5, false);
		});
		expect(IllegalArgumentException.class, () -> {
			new HazardDefinition(id("over_radius"), HazardDefinition.MAX_RADIUS + 0.01D, 0, 1, 5, false);
		});
		expect(IllegalArgumentException.class, () -> {
			new HazardDefinition(id("negative_delay"), 1.0D, -1, 1, 5, false);
		});
		expect(IllegalArgumentException.class, () -> {
			new HazardDefinition(id("zero_interval"), 1.0D, 0, 0, 5, false);
		});
		expect(IllegalArgumentException.class, () -> {
			new HazardDefinition(id("zero_lifetime"), 1.0D, 0, 1, 0, false);
		});
		expect(IllegalArgumentException.class, () -> {
			new HazardDefinition(id("delay_equal_lifetime"), 1.0D, 5, 1, 5, false);
		});
		expect(IllegalArgumentException.class, () -> {
			new HazardDefinition(id("delay_after_lifetime"), 1.0D, 6, 1, 5, false);
		});
		expect(IllegalArgumentException.class, () -> {
			new HazardDefinition(id("negative_segment"), 1.0D, 0, 1, 5, false, -1);
		});
		expect(NullPointerException.class, () -> {
			new HazardDefinition(null, 1.0D, 0, 1, 5, false, 0);
		});
	}

	private static void testRegistry() {
		HazardDefinition first = new HazardDefinition(id("registry_aura"), 3.0D, 1, 2, 10, false);
		check(HazardRegistry.register(first) == first, "registry returns definition");
		check(HazardRegistry.get(first.getId()) == first, "registry reuses definition by id");
		check(HazardRegistry.get(id("unknown_hazard")) == null, "registry missing id");
		expect(IllegalArgumentException.class, () -> {
			HazardRegistry.register(new HazardDefinition(id("registry_aura"), 1.0D, 0, 1, 2, false));
		});
		expect(NullPointerException.class, () -> {
			HazardRegistry.register(null);
		});
		expect(NullPointerException.class, () -> {
			HazardRegistry.get(null);
		});
	}

	private static void testSchedule() {
		HazardDefinition immediate = new HazardDefinition(id("immediate"), 1.0D, 0, 5, 11, false);
		checkSchedule(immediate, List.of(0, 5, 10));
		HazardSchedule immediateSchedule = new HazardSchedule(immediate);
		check(immediateSchedule.batchIndexAt(0) == 0, "first batch index at delay");
		check(immediateSchedule.batchIndexAt(5) == 1, "second batch index");
		check(immediateSchedule.batchIndexAt(10) == 2, "last batch index");
		check(immediateSchedule.batchIndexAt(-1) == -1, "negative age not triggered");
		check(!immediateSchedule.triggersAt(11), "lifetime end not triggered");
		check(immediateSchedule.batchIndexAt(11) == -1, "lifetime end index");
		check(immediateSchedule.batchIndexAt(12) == -1, "after lifetime index");
		check(immediateSchedule.batchIndexAt(4) == -1, "between batches index");
		check(!immediateSchedule.triggersAt(4), "between batches not triggered");
		HazardDefinition delayed = new HazardDefinition(id("delayed"), 1.0D, 3, 4, 15, false);
		checkSchedule(delayed, List.of(3, 7, 11));
		HazardDefinition singleEdge = new HazardDefinition(id("single_edge"), 1.0D, 2, 3, 3, false);
		checkSchedule(singleEdge, List.of(2));
		HazardDefinition singleTick = new HazardDefinition(id("single_tick"), 1.0D, 0, 1, 1, false);
		checkSchedule(singleTick, List.of(0));
		HazardDefinition lastTick = new HazardDefinition(id("last_tick"), 1.0D, 4, 1, 5, false);
		checkSchedule(lastTick, List.of(4));
		HazardDefinition wideGap = new HazardDefinition(id("wide_gap"), 1.0D, 1, 10, 100, false);
		checkSchedule(wideGap, List.of(1, 11, 21, 31, 41, 51, 61, 71, 81, 91));
		HazardDefinition evenInterval = new HazardDefinition(id("even_interval"), 1.0D, 0, 2, 6, false);
		checkSchedule(evenInterval, List.of(0, 2, 4));
		expect(NullPointerException.class, () -> {
			new HazardSchedule(null);
		});
	}

	private static void testPlacement() {
		check(HazardPlacement.parse("hit") == HazardPlacement.HIT, "parse hit placement");
		check(HazardPlacement.parse("TARGET") == HazardPlacement.TARGET, "parse target placement");
		check(HazardPlacement.parse(" caster ") == HazardPlacement.CASTER, "parse caster placement");
		expect(IllegalArgumentException.class, () -> {
			HazardPlacement.parse("none");
		});
		expect(IllegalArgumentException.class, () -> {
			HazardPlacement.parse(" ");
		});
		expect(IllegalArgumentException.class, () -> {
			HazardPlacement.parse(null);
		});
		Vec3 hit = new Vec3(1.0D, 0.0D, 0.0D);
		Vec3 target = new Vec3(2.0D, 0.0D, 0.0D);
		Vec3 caster = new Vec3(3.0D, 0.0D, 0.0D);
		check(HazardPlacement.HIT.select(hit, target, caster) == hit, "hit placement picks hit position");
		check(HazardPlacement.HIT.select(null, target, caster) == target, "hit placement falls back to target");
		check(HazardPlacement.HIT.select(null, null, caster) == caster, "hit placement falls back to caster");
		check(HazardPlacement.TARGET.select(hit, target, caster) == target, "target placement picks target");
		check(HazardPlacement.TARGET.select(hit, null, caster) == hit, "target placement falls back to hit");
		check(HazardPlacement.TARGET.select(null, null, caster) == caster, "target placement falls back to caster");
		check(HazardPlacement.CASTER.select(hit, target, caster) == caster, "caster placement picks caster");
		check(HazardPlacement.CASTER.select(hit, target, null) == target, "caster placement falls back to target");
		check(HazardPlacement.CASTER.select(hit, null, null) == hit, "caster placement falls back to hit");
		check(HazardPlacement.HIT.select(null, null, null) == null, "placement returns null without positions");
	}

	private static void testSegmentRange() {
		check(HazardApi.segmentValid(0, 1), "segment zero fits single segment");
		check(!HazardApi.segmentValid(1, 1), "segment one rejects single segment");
		check(!HazardApi.segmentValid(-1, 3), "negative segment rejected");
		check(!HazardApi.segmentValid(0, 0), "empty segments reject zero");
		check(HazardApi.segmentValid(2, 3), "last segment fits");
		check(!HazardApi.segmentValid(3, 3), "segment equal count rejected");
		HazardDefinition zero = new HazardDefinition(id("segment_zero"), 1.0D, 0, 1, 2, false, 0);
		HazardDefinition one = new HazardDefinition(id("segment_one"), 1.0D, 0, 1, 2, false, 1);
		HazardDefinition two = new HazardDefinition(id("segment_two"), 1.0D, 0, 1, 2, false, 2);
		check(!HazardApi.segmentValid(zero, null), "null move rejected");
		check(!HazardApi.segmentValid(null, null), "null definition rejected");
		MoveRegistry.INSTANCE.registerAttacker(id("hazard_blade"), JsonParser.parseString(ATTACKER).getAsJsonObject());
		MoveRegistry.INSTANCE.registerMove(id("hazard_move"), JsonParser.parseString(MOVE).getAsJsonObject());
		List<String> errors = new ArrayList<>();
		MoveRegistry.INSTANCE.reload(Map.of(), Map.of(), errors::add);
		check(errors.isEmpty(), "hazard test move loads: " + errors);
		MoveDefinition move = MoveRegistry.INSTANCE.snapshot().move(id("hazard_move")).orElse(null);
		check(move != null && move.getSegments().size() == 2, "hazard test move has two segments");
		check(HazardApi.segmentValid(zero, move), "segment zero validated against move");
		check(HazardApi.segmentValid(one, move), "segment one validated against move");
		check(!HazardApi.segmentValid(two, move), "segment two rejected against move");
	}

	private static void testEffectArguments() {
		check(HazardEffect.ID.equals(ResourceLocation.fromNamespaceAndPath("motion_value", "hazard")),
				"hazard effect id");
		JsonObject valid = validArgs();
		check(HazardEffect.create(valid) != null, "create default handler");
		for (String placement : List.of("hit", "target", "caster")) {
			JsonObject args = validArgs();
			args.addProperty("placement", placement);
			check(HazardEffect.create(args) != null, "create handler placement " + placement);
		}
		JsonObject missingType = new JsonObject();
		missingType.addProperty("move", "test:move");
		expect(IllegalArgumentException.class, () -> {
			HazardEffect.create(missingType);
		});
		JsonObject missingMove = new JsonObject();
		missingMove.addProperty("type", "test:aura");
		expect(IllegalArgumentException.class, () -> {
			HazardEffect.create(missingMove);
		});
		JsonObject unknownField = validArgs();
		unknownField.addProperty("extra", "x");
		expect(IllegalArgumentException.class, () -> {
			HazardEffect.create(unknownField);
		});
		JsonObject badType = new JsonObject();
		badType.addProperty("type", 1);
		badType.addProperty("move", "test:move");
		expect(IllegalArgumentException.class, () -> {
			HazardEffect.create(badType);
		});
		JsonObject blankMove = new JsonObject();
		blankMove.addProperty("type", "test:aura");
		blankMove.addProperty("move", " ");
		expect(IllegalArgumentException.class, () -> {
			HazardEffect.create(blankMove);
		});
		JsonObject badId = new JsonObject();
		badId.addProperty("type", "test:aura");
		badId.addProperty("move", "not a valid id");
		expect(RuntimeException.class, () -> {
			HazardEffect.create(badId);
		});
		JsonObject badPlacement = validArgs();
		badPlacement.addProperty("placement", "ground");
		expect(IllegalArgumentException.class, () -> {
			HazardEffect.create(badPlacement);
		});
		JsonObject numericPlacement = validArgs();
		numericPlacement.addProperty("placement", 2);
		expect(IllegalArgumentException.class, () -> {
			HazardEffect.create(numericPlacement);
		});
		expect(NullPointerException.class, () -> {
			HazardEffect.create(null);
		});
	}

	private static void testEffectRegistration() {
		HazardEffect.register();
		HazardEffect.register();
		check(true, "hazard register idempotent");
		EffectRegistry.Effect effect = EffectRegistry.bind(HazardEffect.ID, validArgs());
		check(effect != null, "bind registered hazard effect");
		Consumer<dev.celestiacraft.motion_value.api.event.RuleEvent> handler = HazardEffect.create(validArgs());
		handler.accept(null);
		check(true, "null event ignored by handler");
	}

	private static void testSpawnGuards() {
		Vec3 center = new Vec3(1.0D, 2.0D, 3.0D);
		check(HazardApi.spawn(null, id("missing"), center) == 0L, "null source spawn with center fails");
		check(HazardApi.spawn(null, id("missing")) == 0L, "null source spawn fails");
	}

	private static JsonObject validArgs() {
		JsonObject arguments = new JsonObject();
		arguments.addProperty("type", "test:aura");
		arguments.addProperty("move", "test:move");
		return arguments;
	}

	private static void checkSchedule(HazardDefinition definition, List<Integer> expected) {
		HazardSchedule schedule = new HazardSchedule(definition);
		List<Integer> actual = new ArrayList<>();
		for (int age = 0; age < definition.getLifetimeTicks(); age++) {
			int batch = schedule.batchIndexAt(age);
			if (batch >= 0) {
				check(batch == actual.size(), "batch index order at age " + age);
				check(schedule.triggersAt(age), "triggersAt agrees with index at age " + age);
				actual.add(age);
			} else {
				check(!schedule.triggersAt(age), "no trigger without batch index at age " + age);
			}
		}
		check(actual.equals(expected), "trigger ages " + actual);
		check(schedule.batchCount() == expected.size(), "batch count " + expected.size());
		for (int index = 1; index < actual.size(); index++) {
			check(actual.get(index) - actual.get(index - 1) == definition.getIntervalTicks(),
					"batch interval at index " + index);
		}
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("test", path);
	}

	private static void expect(Class<? extends RuntimeException> type, Runnable test) {
		try {
			test.run();
		} catch (RuntimeException exception) {
			check(type.isInstance(exception), type.getName());
			return;
		}
		throw new AssertionError("Expected " + type.getName());
	}

	private static void check(boolean value, String description) {
		if (!value) {
			throw new AssertionError(description);
		}
		checks++;
	}
}