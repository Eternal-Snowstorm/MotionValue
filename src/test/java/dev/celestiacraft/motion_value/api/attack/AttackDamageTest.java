package dev.celestiacraft.motion_value.api.attack;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.celestiacraft.motion_value.api.modifier.ModifierApi;
import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.modifier.ModifierStage;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.move.MoveRegistry;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import top.matcha.somatics.api.damage.AttackForm;
import top.matcha.somatics.api.damage.DamageCalculationInput;
import top.matcha.somatics.api.damage.DamageChannelRegistry;
import top.matcha.somatics.api.damage.DamageDedupeTable;
import top.matcha.somatics.api.damage.DamageEventPublisher;
import top.matcha.somatics.api.damage.DamagePacket;
import top.matcha.somatics.api.damage.DamagePipelineRequest;
import top.matcha.somatics.api.damage.DamageResolver;
import top.matcha.somatics.api.damage.HitContext;
import top.matcha.somatics.api.damage.HitReceipt;
import top.matcha.somatics.api.damage.ResolutionOutcome;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class AttackDamageTest {
	private static final ResourceLocation WEAPON = id("blade");
	private static final ResourceLocation MOVE = id("swing");
	private static final ResourceLocation CUT = id("cut");
	private static final ResourceLocation HEAT = id("heat");
	private static final ResourceLocation FIRE = DamageChannelRegistry.FIRE;
	private static final ResourceLocation SLASH = DamageChannelRegistry.SLASH;
	private static final RuleContext CONTEXT = new RuleContext(null, null, null, null, 0, RuleValues.EMPTY);
	private static final HitContext HIT = new HitContext(Vec3.ZERO, null, 1.0F, 0.0F);
	private static final AttackSegmentRuntime RUNTIME = new AttackSegmentRuntime(UUID.randomUUID(), MOVE);
	private static final DamageInput BASIC = new DamageInput(SharpnessTier.NONE, AttackForm.PROJECTILE, Set.of());
	private static final String OWNER = """
			{"kind":"weapon","attack":300,"multiplier":3,"affinity":0,
			"elements":{"somatics_core:fire":120},"accumulation":{"test:poison":5}}
			""";
	private static final String DEFINITION = """
			{"attacker":"test:blade","type":"test:slash","action":{"duration":8},
			"segments":[{"group":"main","windows":[{"start":1,"end":5}],
			"volumes":[{"shape":"sphere","radius":1}],
			"damage":{"motion_value":25,"element_modifier":1.5,"status_modifier":0.5,"minds_eye":true,
			"accumulation":{"test:poison":4,"test:stun":7},
			"channels":[{"id":"motion_value:slash","damage_type":"test:cut"},
			{"id":"somatics_core:fire","damage_type":"test:heat"},
			{"id":"motion_value:blunt","damage_type":"test:fixed","flags":["fixed"],"amount":9},
			{"id":"motion_value:projectile","damage_type":"test:percent","flags":["percent_max_health"],"amount":5}]},
			"impact":{"level":"stagger","levels":{
			"interrupt":{"time":1,"knockback":[0,0,0]},
			"stagger":{"time":3,"knockback":[0,0.5,0]},
			"sit_down":{"time":4,"knockback":[0,0.6,0]},
			"knockdown":{"time":5,"knockback":[0,0.8,0]},
			"launch":{"time":6,"knockback":[0,1,0]}}}}]}
			""";
	private static int checks;

	public static void main(String[] args) {
		MoveDefinition move = load(OWNER, DEFINITION);
		testSharpness(move);
		testCritical(move);
		testTags();
		testStats(move);
		testSettlement(move);
		testDefinitions();
		System.out.println("Attack damage checks passed: " + checks);
	}

	private static void testSharpness(MoveDefinition move) {
		double[] physical = {0.5D, 0.75D, 1.0D, 1.05D, 1.2D, 1.32D, 1.39D};
		double[] elemental = {0.25D, 0.5D, 0.75D, 1.0D, 1.0625D, 1.15D, 1.25D};
		for (int index = 0; index < physical.length; index++) {
			SharpnessTier tier = SharpnessTier.values()[index];
			DamageInput input = new DamageInput(tier, AttackForm.MELEE, Set.of(CUT));
			DamagePacket packet = calculate(move, input).getPacket();
			near(raw(packet, 0), 25.0D * physical[index]);
			near(raw(packet, 1), 18.0D * elemental[index]);
			check(packet.deflection().sharpnessTier() == index && packet.deflection().ignoreDeflection(), "sharpness tier");
			check(packet.attackForm() == AttackForm.MELEE && packet.attackTraits().contains(CUT), "attack metadata");
		}
		DamagePacket ranged = calculate(move, BASIC).getPacket();
		near(raw(ranged, 0), 25.0D);
		near(raw(ranged, 1), 18.0D);
		check(ranged.deflection() == null && ranged.hitContext() == HIT, "ranged hit");
	}

	private static void testCritical(MoveDefinition move) {
		List<String> order = new ArrayList<>();
		DamageInput input = new DamageInput(SharpnessTier.GREEN, AttackForm.MELEE, Set.of(), Set.of(CUT, HEAT), 45, 30.0D);
		AttackDamage hit = AttackDamage.calculate(CONTEXT, move, RUNTIME.beginNextSegment(0), HIT, input,
				ModifierApi.snapshot(List.of(flat(DamageStats.CRITICAL_MULTIPLIER, 0.15D),
						flat(DamageStats.ELEMENT_CRITICAL_MULTIPLIER, 0.2D))), (tag) -> {
					order.add(tag.getPath());
					return 45;
				}, () -> {
					order.add("roll");
					return 0.29D;
				});
		check(order.equals(List.of("cut", "roll")), "one bonus before a shared roll");
		check(hit.isWeaknessApplied() && hit.getCriticalType().equals(AttackDamage.BOOSTED), "boosted critical");
		near(hit.getAffinity(), 30.0D);
		near(raw(hit.getPacket(), 0), 25.0D * 1.05D * 1.4D);
		near(raw(hit.getPacket(), 1), 18.0D * 1.2D);
		near(raw(hit.getPacket(), 2), 9.0D);
		near(raw(hit.getPacket(), 3), 5.0D);
		order.clear();
		AttackDamage second = AttackDamage.calculate(CONTEXT, move, RUNTIME.beginNextSegment(0), HIT, input,
				ModifierApi.snapshot(List.of()), (tag) -> {
					order.add(tag.getPath());
					return tag.equals(HEAT) ? 50 : 44;
				}, () -> {
					return 0.3D;
				});
		check(order.equals(List.of("cut", "heat")) && second.isWeaknessApplied(), "later qualifying tag");
		check(second.getCriticalType().equals(AttackDamage.NORMAL), "exclusive roll bound");
		AttackDamage positive = calculate(move, BASIC, flat(DamageStats.AFFINITY, 125.0D));
		check(calculate(move, BASIC, flat(DamageStats.SHARPNESS_COST, -0.5D)).sharpnessCost(2) == 2,
				"sharpness cost rounds once");
		check(calculate(move, BASIC, flat(DamageStats.SHARPNESS_COST, -3.0D)).sharpnessCost(2) == 0,
				"sharpness cost never replenishes");
		check(positive.getCriticalType().equals(AttackDamage.CRITICAL), "positive");
		near(positive.getAffinity(), 100.0D);
		near(raw(positive.getPacket(), 0), 31.25D);
		near(raw(positive.getPacket(), 1), 18.0D);
		AttackDamage negative = calculate(move, BASIC, flat(DamageStats.AFFINITY, -150.0D),
				flat(DamageStats.CRITICAL_MULTIPLIER, 1.0D), flat(DamageStats.ELEMENT_CRITICAL_MULTIPLIER, 1.0D));
		check(negative.getCriticalType().equals(AttackDamage.NEGATIVE), "negative");
		near(negative.getAffinity(), -100.0D);
		near(raw(negative.getPacket(), 0), 18.75D);
		near(raw(negative.getPacket(), 1), 18.0D);
	}

	private static void testTags() {
		MoveDefinition repeated = load(OWNER, DEFINITION.replace("test:heat", "test:cut"));
		DamageInput input = new DamageInput(SharpnessTier.NONE, AttackForm.OTHER, Set.of(),
				Set.of(CUT, id("fixed"), id("percent")), 45, 50.0D);
		List<ResourceLocation> tags = new ArrayList<>();
		AttackDamage miss = AttackDamage.calculate(CONTEXT, repeated, RUNTIME.beginNextSegment(0), HIT, input,
				ModifierApi.snapshot(List.of()), (tag) -> {
					tags.add(tag);
					return 44;
				}, () -> {
					throw new AssertionError("zero affinity");
				});
		check(!miss.isWeaknessApplied() && tags.equals(List.of(CUT)), "deduplicate tags and skip direct damage");
		MoveDefinition ignored = load(OWNER, DEFINITION.replace("\"test:cut\"", "\"test:cut\",\"flags\":[\"ignore_hitzone\"]"));
		check(!calculate(ignored, input).isWeaknessApplied(), "ignore hitzone and unlisted tags");
		MoveDefinition custom = load(OWNER.replace("somatics_core:fire", "test:ember"),
				DEFINITION.replace("\"test:heat\"", "\"test:heat\",\"element\":\"test:ember\""));
		DamagePacket packet = calculate(custom, BASIC).getPacket();
		near(raw(packet, 1), 18.0D);
		check(packet.channels().get(1).elementId().equals(id("ember")), "explicit element override");
	}

	private static void testStats(MoveDefinition move) {
		DamagePacket packet = calculate(move, BASIC, flat(DamageStats.ATTACK, 1.0D),
				flat(DamageStats.MOTION_VALUE, 5.0D), flat(DamageStats.channel(SLASH), 0.25D),
				flat(DamageStats.element(FIRE), 5.0D), flat(DamageStats.ELEMENT_MODIFIER, 0.5D),
				flat(DamageStats.accumulation(id("poison")), 1.0D), flat(DamageStats.STATUS_MODIFIER, 0.25D),
				new ModifierEntry(DamageStats.STAGGER_TIME, ModifierStage.FINAL_MULTIPLIER, 1.5D, 0)).getPacket();
		near(raw(packet, 0), 30.35D);
		near(raw(packet, 1), 25.0D);
		near(packet.accumulation().get(id("poison")), 7.5D);
		near(packet.accumulation().get(id("stun")), 5.25D);
		near(raw(calculate(move, BASIC, flat(DamageStats.MOTION_VALUE, -30.0D)).getPacket(), 0), 0.0D);
		check(packet.impact().staggerTicks() == 5 && packet.impact().knockback().y == 0.5D, "impact rounding");
		try {
			calculate(move, BASIC, flat(DamageStats.MULTIPLIER, -3.0D));
			throw new AssertionError("zero divisor");
		} catch (IllegalArgumentException expected) {
			check(expected.getMessage().contains("multiplier"), "zero divisor");
		}
		try {
			calculate(move, BASIC, flat(DamageStats.ATTACK, 1.0E100D));
			throw new AssertionError("float overflow");
		} catch (ArithmeticException expected) {
			check(true, "float overflow");
		}
	}

	// 使用 SC 成品包的纯 Java 结算入口验证部位、肉质与去重
	private static void testSettlement(MoveDefinition move) {
		DamagePacket packet = calculate(move, BASIC).getPacket();
		DamageCalculationInput target = new DamageCalculationInput(200.0D, Map.of(), List.of(),
				Map.of(SLASH, 40, FIRE, 50), List.of());
		DamagePipelineRequest request = DamagePipelineRequest.bodyPart(packet, UUID.randomUUID(), target, id("head"), 1, Set.of());
		DamageDedupeTable table = new DamageDedupeTable();
		HitReceipt receipt = DamageResolver.resolve(request, 1L, table, DamageEventPublisher.NOOP);
		check(receipt.outcome() == ResolutionOutcome.SETTLED && !receipt.invalidated(), "settled");
		check(receipt.partId().equals(id("head")) && receipt.boxIndex() == 1, "part");
		check(receipt.channels().get(SLASH).hitzonePercent() == 40, "hitzone snapshot");
		near(receipt.finalDamage(), 10.0D + 9.0D + 9.0D + 10.0D);
		HitReceipt duplicate = DamageResolver.resolve(request, 1L, table, DamageEventPublisher.NOOP);
		check(duplicate.outcome() == ResolutionOutcome.DUPLICATE, "same segment");
		DamagePacket next = calculate(move, BASIC).getPacket();
		DamagePipelineRequest other = DamagePipelineRequest.bodyPart(next, request.targetId(), target, id("head"), 1, Set.of());
		check(DamageResolver.resolve(other, 1L, table, DamageEventPublisher.NOOP).outcome() == ResolutionOutcome.SETTLED,
				"new segment accepted");
	}

	private static void testDefinitions() {
		MoveDefinition fixed = load(OWNER.replace("\"affinity\":0", "\"affinity\":100"), """
				{"attacker":"test:blade","type":"test:fixed","action":{"duration":1},
				"segments":[{"group":"fixed","windows":[{"start":0,"end":1}],
				"volumes":[{"shape":"sphere","radius":1}],
				"damage":{"channels":[{"id":"motion_value:slash","damage_type":"test:cut","flags":["fixed"],"amount":3}]}}]}
				""");
		AttackDamage direct = calculate(fixed, BASIC, flat(DamageStats.channel(SLASH), 7.0D));
		check(direct.getCriticalType().equals(AttackDamage.NORMAL) && direct.getPacket().impact() == null, "fixed only");
		near(raw(direct.getPacket(), 0), 3.0D);
		MoveDefinition move = load(OWNER, DEFINITION.replace("\"minds_eye\":true", "\"critical\":false,\"sharpness\":false"));
		DamageInput input = new DamageInput(SharpnessTier.PURPLE, AttackForm.MELEE, Set.of(), Set.of(CUT), 45, 100.0D);
		AttackDamage disabled = AttackDamage.calculate(CONTEXT, move, RUNTIME.beginNextSegment(0), HIT, input,
				ModifierApi.snapshot(List.of()), (tag) -> {
					throw new AssertionError("disabled critical lookup");
				}, () -> {
					throw new AssertionError("disabled critical roll");
				});
		near(raw(disabled.getPacket(), 0), 25.0D);
		check(disabled.getPacket().deflection() == null, "sharpness disabled");
		List<String> errors = new ArrayList<>();
		MoveRegistry.INSTANCE.reload(Map.of(WEAPON, json(OWNER.replace("120", "-1"))),
				Map.of(MOVE, json(DEFINITION.replace("\"test:stun\":7", "\"test:stun\":-1"))), errors::add);
		check(errors.size() == 2 && errors.get(0).contains("elements"), "reject negative element");
		errors.clear();
		MoveRegistry.INSTANCE.reload(Map.of(WEAPON, json(OWNER)),
				Map.of(MOVE, json(DEFINITION.replace("\"test:stun\":7", "\"test:stun\":-1"))), errors::add);
		check(errors.size() == 1 && errors.get(0).contains("accumulation"), "reject negative accumulation");
	}

	private static AttackDamage calculate(MoveDefinition move, DamageInput input, ModifierEntry... entries) {
		return AttackDamage.calculate(CONTEXT, move, RUNTIME.beginNextSegment(0), HIT, input,
				ModifierApi.snapshot(List.of(entries)), (tag) -> {
					throw new AssertionError("unexpected hitzone query");
				}, () -> {
					return 0.5D;
				});
	}

	private static MoveDefinition load(String owner, String definition) {
		MoveRegistry.INSTANCE.reload(Map.of(WEAPON, json(owner)), Map.of(MOVE, json(definition)), (message) -> {
			throw new AssertionError(message);
		});
		return MoveRegistry.INSTANCE.snapshot().move(MOVE).orElseThrow();
	}

	private static ModifierEntry flat(String key, double value) {
		return new ModifierEntry(key, ModifierStage.FLAT, value, 0);
	}

	private static float raw(DamagePacket packet, int index) {
		return packet.channels().get(index).rawDamage();
	}

	private static JsonObject json(String value) {
		return JsonParser.parseString(value).getAsJsonObject();
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("test", path);
	}

	private static void near(double value, double expected) {
		check(Math.abs(value - expected) < 0.00001D, "expected " + expected + ", got " + value);
	}

	private static void check(boolean ok, String label) {
		if (!ok) {
			throw new AssertionError(label);
		}
		checks++;
	}
}