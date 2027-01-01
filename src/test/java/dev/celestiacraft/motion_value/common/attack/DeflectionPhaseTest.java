package dev.celestiacraft.motion_value.common.attack;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.celestiacraft.motion_value.api.attack.DeflectionRule;
import dev.celestiacraft.motion_value.api.attack.DeflectionRuleRegistry;
import dev.celestiacraft.motion_value.api.attack.SharpnessTier;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.move.MoveRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.api.damage.AttackForm;
import top.matcha.somatics.api.damage.DamageCalculationInput;
import top.matcha.somatics.api.damage.DamageChannelEntry;
import top.matcha.somatics.api.damage.DamageChannelRegistry;
import top.matcha.somatics.api.damage.DamageDedupeTable;
import top.matcha.somatics.api.damage.DamageEventPublisher;
import top.matcha.somatics.api.damage.DamageFlag;
import top.matcha.somatics.api.damage.DamagePacket;
import top.matcha.somatics.api.damage.DamagePipelineRequest;
import top.matcha.somatics.api.damage.DamageResolutionPipeline;
import top.matcha.somatics.api.damage.DamageResolver;
import top.matcha.somatics.api.damage.DamageResultFlags;
import top.matcha.somatics.api.damage.DeflectionSpec;
import top.matcha.somatics.api.damage.HitContext;
import top.matcha.somatics.api.damage.HitReceipt;
import top.matcha.somatics.api.damage.ResolutionHandler;
import top.matcha.somatics.api.damage.ResolutionOutcome;
import top.matcha.somatics.api.damage.ResolutionStage;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class DeflectionPhaseTest {
	private static final ResourceLocation WEAPON = id("blade");
	private static final ResourceLocation MOVE_A = id("swing_a");
	private static final ResourceLocation MOVE_B = id("swing_b");
	private static final ResourceLocation CHANNEL = DamageChannelRegistry.SLASH;
	private static final ResourceLocation TAG = id("cut");
	private static final ResourceLocation SLASH_TAG = ResourceLocation.fromNamespaceAndPath("motion_value", "slash");
	private static final ResourceLocation BLUNT_TAG = ResourceLocation.fromNamespaceAndPath("motion_value", "blunt");
	private static final UUID TARGET = UUID.randomUUID();
	private static final HitContext HIT = new HitContext(Vec3.ZERO, new Vec3(0.0D, 0.0D, 1.0D), 1.0F, 0.0F);
	private static final String OWNER_JSON = "{\"kind\":\"weapon\",\"attack\":100,\"multiplier\":1}";
	private static final String MOVE_JSON = """
			{"attacker":"test:blade","type":"test:slash","action":{"duration":4},"segments":[
			{"group":"main","windows":[{"start":0,"end":2}],"volumes":[{"shape":"sphere","radius":1}],
			"damage":{"motion_value":100,"channels":[{"id":"motion_value:slash","damage_type":"test:cut"}]}}]}
			""";
	private static int checks;

	public static void main(String[] args) {
		DeflectionRuleRegistry.clear();
		testRegister();
		MoveDefinition moveA = loadMove(MOVE_A);
		MoveDefinition moveB = loadMove(MOVE_B);
		testRuleMatch(moveA);
		testMindEyeAndRanged(moveA);
		testTierThresholds(moveA);
		testDamageTagsAndIgnoredChannels();
		testScopeStack(moveA, moveB);
		DeflectionRuleRegistry.clear();
		System.out.println("Deflection phase checks passed: " + checks);
	}

	private static void testRegister() {
		DeflectionPhaseHandler.register();
		DeflectionPhaseHandler.register();
		List<ResolutionHandler> handlers = DamageResolutionPipeline.handlersFor(ResolutionStage.DEFLECTION);
		check(handlers.size() == 1, "SC deflection handler registered once");
	}

	private static void testRuleMatch(MoveDefinition move) {
		DeflectionRuleRegistry.clear();
		DeflectionRule rule = DeflectionRule.builder().threshold(SharpnessTier.RED, 40)
				.damageTags(Set.of(TAG)).build();
		DeflectionRuleRegistry.registerMove(MOVE_A, rule);
		HitReceipt low = resolve(move, new DeflectionSpec(0, false), 30, Set.of(), true);
		check(low.outcome() == ResolutionOutcome.SETTLED && low.deflected(), "low hitzone deflects");
		check(low.flags().contains(DamageResultFlags.DEFLECTED), "DEFLECTED flag present");
		check(low.channels().get(CHANNEL).hitzonePercent() == 30, "hitzone snapshot retained");
		HitReceipt edge = resolve(move, new DeflectionSpec(0, false), 40, Set.of(), true);
		check(edge.outcome() == ResolutionOutcome.SETTLED && !edge.deflected(), "threshold edge does not deflect");
		HitReceipt unbounded = resolve(move, new DeflectionSpec(0, false), 0, Set.of(), false);
		check(unbounded.outcome() == ResolutionOutcome.SETTLED && !unbounded.deflected(), "unbound hit not deflected");
	}

	private static void testMindEyeAndRanged(MoveDefinition move) {
		DeflectionRuleRegistry.clear();
		DeflectionRule rule = DeflectionRule.builder().threshold(SharpnessTier.RED, 40)
				.damageTags(Set.of(TAG)).build();
		DeflectionRuleRegistry.registerMove(MOVE_A, rule);
		HitReceipt mindEye = resolve(move, new DeflectionSpec(0, true), 0, Set.of(), true);
		check(mindEye.outcome() == ResolutionOutcome.SETTLED && !mindEye.deflected(), "minds eye ignores deflection");
		HitReceipt ranged = resolve(move, null, 0, Set.of(), true);
		check(ranged.outcome() == ResolutionOutcome.SETTLED && !ranged.deflected(), "no deflection spec never deflects");
	}

	private static void testTierThresholds(MoveDefinition move) {
		DeflectionRuleRegistry.clear();
		DeflectionRule rule = DeflectionRule.builder().thresholds(50, 0, 0, 0, 25, 0, 0)
				.damageTags(Set.of(TAG)).build();
		DeflectionRuleRegistry.registerMove(MOVE_A, rule);
		check(resolve(move, new DeflectionSpec(0, false), 30, Set.of(), true).deflected(), "red tier threshold");
		check(!resolve(move, new DeflectionSpec(4, false), 30, Set.of(), true).deflected(), "blue tier edge does not deflect");
		check(resolve(move, new DeflectionSpec(4, false), 24, Set.of(), true).deflected(), "blue tier below threshold");
		check(!resolve(move, new DeflectionSpec(1, false), 0, Set.of(), true).deflected(), "zero tier threshold disabled");
		check(!resolve(move, new DeflectionSpec(7, false), 0, Set.of(), true).deflected(), "out of range sharpness tier");
	}

	private static void testDamageTagsAndIgnoredChannels() {
		DeflectionRule tagged = DeflectionRule.builder().threshold(SharpnessTier.RED, 40)
				.damageTags(Set.of(BLUNT_TAG)).build();
		DeflectionPhaseHandler.ChannelSample cut = sample(25.0F, TAG, 30, Set.of());
		DeflectionPhaseHandler.ChannelSample blunt = sample(25.0F, BLUNT_TAG, 30, Set.of());
		check(!DeflectionPhaseHandler.shouldDeflect(tagged, new DeflectionSpec(0, false), List.of(cut)), "tag filter excludes cut");
		check(DeflectionPhaseHandler.shouldDeflect(tagged, new DeflectionSpec(0, false), List.of(blunt)), "tag filter accepts blunt");
		DeflectionRule fallback = DeflectionRule.builder().threshold(SharpnessTier.RED, 40).build();
		check(!DeflectionPhaseHandler.shouldDeflect(fallback, new DeflectionSpec(0, false), List.of(cut)), "default tags exclude custom cut");
		DeflectionPhaseHandler.ChannelSample slash = sample(25.0F, SLASH_TAG, 30, Set.of());
		check(DeflectionPhaseHandler.shouldDeflect(fallback, new DeflectionSpec(0, false), List.of(slash)), "default tags include slash");
		check(!DeflectionPhaseHandler.shouldDeflect(fallback, new DeflectionSpec(0, false), List.of()), "no channels no deflect");
		check(!DeflectionPhaseHandler.shouldDeflect(fallback, null, List.of(slash)), "null spec no deflect");
		check(!DeflectionPhaseHandler.shouldDeflect(fallback, new DeflectionSpec(0, true), List.of(slash)), "ignore deflection no deflect");
		check(!DeflectionPhaseHandler.shouldDeflect(fallback, new DeflectionSpec(0, false),
				List.of(sample(25.0F, SLASH_TAG, 0, Set.of(DamageFlag.IGNORE_HITZONE)))), "ignore hitzone excluded");
		check(!DeflectionPhaseHandler.shouldDeflect(fallback, new DeflectionSpec(0, false),
				List.of(sample(25.0F, SLASH_TAG, 0, Set.of(DamageFlag.FIXED)))), "fixed channel excluded");
		check(!DeflectionPhaseHandler.shouldDeflect(fallback, new DeflectionSpec(0, false),
				List.of(sample(25.0F, SLASH_TAG, 0, Set.of(DamageFlag.PERCENT_MAX_HEALTH)))), "percent channel excluded");
		check(!DeflectionPhaseHandler.shouldDeflect(fallback, new DeflectionSpec(0, false),
				List.of(sample(0.0F, SLASH_TAG, 0, Set.of()))), "zero raw damage excluded");
		check(DeflectionPhaseHandler.shouldDeflect(fallback, new DeflectionSpec(0, false),
				List.of(sample(25.0F, SLASH_TAG, 35, Set.of()), sample(25.0F, SLASH_TAG, 20, Set.of()))), "lowest qualifying channel");
		check(DeflectionPhaseHandler.shouldDeflect(fallback, new DeflectionSpec(0, false),
				List.of(sample(25.0F, SLASH_TAG, 0, Set.of(DamageFlag.IGNORE_HITZONE)), sample(25.0F, SLASH_TAG, 30, Set.of()))), "ignored channel skipped in minimum");
		check(!DeflectionPhaseHandler.shouldDeflect(DeflectionRule.builder().build(), new DeflectionSpec(0, false),
				List.of(sample(25.0F, SLASH_TAG, 0, Set.of()))), "disabled rule no deflect");
	}

	private static void testScopeStack(MoveDefinition moveA, MoveDefinition moveB) {
		DeflectionRuleRegistry.clear();
		DeflectionRuleRegistry.registerMove(MOVE_A, DeflectionRule.builder().threshold(SharpnessTier.RED, 50)
				.damageTags(Set.of(TAG)).build());
		DeflectionRuleRegistry.registerMove(MOVE_B, DeflectionRule.builder().threshold(SharpnessTier.RED, 10)
				.damageTags(Set.of(TAG)).build());
		try (DeflectionPhaseHandler.Scope outer = DeflectionPhaseHandler.enter(moveA)) {
			try (DeflectionPhaseHandler.Scope inner = DeflectionPhaseHandler.enter(moveB)) {
				check(!resolve(moveA, new DeflectionSpec(0, false), 30, Set.of(), false).deflected(), "inner binding wins");
			}
			check(resolve(moveA, new DeflectionSpec(0, false), 30, Set.of(), false).deflected(), "outer binding restored");
		}
		check(!resolve(moveA, new DeflectionSpec(0, false), 30, Set.of(), false).deflected(), "binding cleared");
	}

	private static HitReceipt resolve(MoveDefinition move, @Nullable DeflectionSpec spec, int hitzone,
			Set<DamageFlag> flags, boolean bind) {
		DamageChannelEntry entry = new DamageChannelEntry(CHANNEL, 25.0F, TAG, null, flags);
		DamagePacket packet = new DamagePacket(null, null, List.of(entry), null, Map.of(), HIT, spec, new Object(),
				AttackForm.MELEE, Set.of());
		DamageCalculationInput input = new DamageCalculationInput(200.0D, Map.of(), List.of(), Map.of(CHANNEL, hitzone),
				List.of());
		DamagePipelineRequest request = DamagePipelineRequest.bodyPart(packet, TARGET, input, id("head"), 1, Set.of());
		if (!bind) {
			return DamageResolver.resolve(request, 1L, new DamageDedupeTable(), DamageEventPublisher.NOOP);
		}
		try (DeflectionPhaseHandler.Scope ignored = DeflectionPhaseHandler.enter(move)) {
			return DamageResolver.resolve(request, 1L, new DamageDedupeTable(), DamageEventPublisher.NOOP);
		}
	}

	private static DeflectionPhaseHandler.ChannelSample sample(float rawDamage, ResourceLocation tag, int hitzone,
			Set<DamageFlag> flags) {
		return new DeflectionPhaseHandler.ChannelSample(rawDamage, tag, hitzone, flags);
	}

	private static MoveDefinition loadMove(ResourceLocation id) {
		MoveRegistry.INSTANCE.reload(Map.of(WEAPON, json(OWNER_JSON)), Map.of(id, json(MOVE_JSON)), (message) -> {
			throw new AssertionError(message);
		});
		return MoveRegistry.INSTANCE.snapshot().move(id).orElseThrow();
	}

	private static JsonObject json(String value) {
		return JsonParser.parseString(value).getAsJsonObject();
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("test", path);
	}

	private static void check(boolean ok, String label) {
		if (!ok) {
			throw new AssertionError(label);
		}
		checks++;
	}
}