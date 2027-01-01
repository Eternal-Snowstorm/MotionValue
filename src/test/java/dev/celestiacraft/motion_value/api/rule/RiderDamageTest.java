package dev.celestiacraft.motion_value.api.rule;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.event.RuleEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import top.matcha.somatics.api.damage.AttackForm;
import top.matcha.somatics.api.damage.DamageCalculationInput;
import top.matcha.somatics.api.damage.DamageChannelEntry;
import top.matcha.somatics.api.damage.DamageChannelRegistry;
import top.matcha.somatics.api.damage.DamageDedupeTable;
import top.matcha.somatics.api.damage.DamageEventPublisher;
import top.matcha.somatics.api.damage.DamageFlag;
import top.matcha.somatics.api.damage.DamagePacket;
import top.matcha.somatics.api.damage.DamagePipelineRequest;
import top.matcha.somatics.api.damage.DamageResolver;
import top.matcha.somatics.api.damage.HitContext;
import top.matcha.somatics.api.damage.HitReceipt;
import top.matcha.somatics.api.damage.ResolutionOutcome;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

public class RiderDamageTest {
	private static int checks;
	private static final ResourceLocation CUT = id("cut");
	private static final HitContext HIT = new HitContext(Vec3.ZERO, Vec3.ZERO, 1.0F, 0.0F);
	private static final UUID TARGET = UUID.randomUUID();

	public static void main(String[] args) {
		testSpecParsing();
		testRegistration();
		testRecursionProtection();
		testIndependentDedupe();
		testSignatures();
		System.out.println("Rider damage checks passed: " + checks);
	}

	private static void testSpecParsing() {
		RiderDamageSpec basic = RiderDamageSpec.fromJson(json("{\"amount\":12.5}"));
		check(basic.getAmount() == 12.5F && basic.getChannel().equals(id("somatics_core", "generic_physical")), "basic spec");
		check(basic.getDamageType() == null && basic.getElement() == null && basic.getFlags().isEmpty(), "basic defaults");
		DamageChannelEntry fallback = basic.createEntry(CUT);
		check(fallback.rawDamage() == 12.5F && fallback.damageTypeTag().equals(CUT), "fallback damage tag");
		check(fallback.channelId().equals(id("somatics_core", "generic_physical")), "default channel id");
		DamageChannelEntry ownTag = basic.createEntry(null);
		check(ownTag.damageTypeTag().equals(ownTag.channelId()), "channel id fallback tag");
		RiderDamageSpec full = RiderDamageSpec.fromJson(json(
				"{\"amount\":7,\"channel\":\"motion_value:slash\",\"damage_type\":\"test:cut\",\"flags\":[\"fixed\"]}"));
		check(full.getAmount() == 7.0F && full.getChannel().equals(DamageChannelRegistry.SLASH), "explicit channel");
		check(full.getDamageType().equals(CUT) && full.getElement() == null, "explicit tag");
		check(full.getFlags().equals(Set.of(DamageFlag.FIXED)), "explicit flags");
		DamageChannelEntry entry = full.createEntry(CUT);
		check(entry.rawDamage() == 7.0F && entry.damageTypeTag().equals(CUT) && entry.elementId() == null, "entry fields");
		check(entry.flags().equals(Set.of(DamageFlag.FIXED)), "entry flags");
		RiderDamageSpec elemental = RiderDamageSpec.fromJson(json(
				"{\"amount\":5,\"channel\":\"somatics_core:fire\",\"element\":\"somatics_core:fire\"}"));
		check(elemental.getElement().equals(DamageChannelRegistry.FIRE), "elemental element retained");
		check(elemental.createEntry(CUT).elementId().equals(DamageChannelRegistry.FIRE), "elemental entry element");
		expectIllegal(() -> {
			RiderDamageSpec.fromJson(json("{}"));
		}, "missing amount");
		expectIllegal(() -> {
			RiderDamageSpec.fromJson(json("{\"amount\":0}"));
		}, "zero amount");
		expectIllegal(() -> {
			RiderDamageSpec.fromJson(json("{\"amount\":-4}"));
		}, "negative amount");
		expectIllegal(() -> {
			RiderDamageSpec.fromJson(json("{\"amount\":\"5\"}"));
		}, "string amount");
		expectIllegal(() -> {
			RiderDamageSpec.fromJson(json("{\"amount\":10,\"other\":1}"));
		}, "unknown field");
		expectIllegal(() -> {
			RiderDamageSpec.fromJson(json("{\"amount\":10,\"channel\":\"test:missing\"}"));
		}, "unknown channel");
		expectIllegal(() -> {
			RiderDamageSpec.fromJson(json("{\"amount\":10,\"damage_type\":\"\"}"));
		}, "blank damage type");
		expectIllegal(() -> {
			RiderDamageSpec.fromJson(json("{\"amount\":10,\"flags\":[\"unknown\"]}"));
		}, "unknown flag");
		expectIllegal(() -> {
			RiderDamageSpec.fromJson(json("{\"amount\":10,\"flags\":\"fixed\"}"));
		}, "non-array flags");
		expectIllegal(() -> {
			RiderDamageSpec.fromJson(json("{\"amount\":10,\"channel\":\"motion_value:slash\",\"element\":\"somatics_core:fire\"}"));
		}, "physical channel element rejected");
	}

	private static void testRegistration() {
		RiderDamageEffect.register();
		RiderDamageEffect.register();
		EffectRegistry.Effect effect = EffectRegistry.bind(RiderDamageEffect.ID, json("{\"amount\":3}"));
		check(effect != null, "effect binds after register");
		check(RiderDamageEffect.ID.equals(MotionValue.loadResource("rider_damage")), "effect id");
		expectIllegal(() -> {
			EffectRegistry.bind(RiderDamageEffect.ID, json("{}"));
		}, "invalid arguments rejected at bind");
		try {
			Class<?> type = Class.forName("dev.celestiacraft.motion_value.api.rule.RiderDamageEffect");
			Method register = type.getMethod("register");
			check(Modifier.isStatic(register.getModifiers()), "public static register");
		} catch (ReflectiveOperationException exception) {
			throw new AssertionError("RiderDamageEffect registration missing", exception);
		}
	}

	private static void testRecursionProtection() {
		RiderDamageSpec spec = RiderDamageSpec.fromJson(json("{\"amount\":5}"));
		RuleContext context = new RuleContext(null, null, null, null, 0, RuleValues.EMPTY);
		RuleEvent event = new RuleEvent(MotionValue.loadResource("test_trigger"), context);
		AtomicInteger calls = new AtomicInteger();
		List<Object> keys = new ArrayList<>();
		RiderDamageExecutor.Sink sink = (targetEvent, targetSpec, key) -> {
			calls.incrementAndGet();
			keys.add(key);
			return null;
		};
		java.util.function.Consumer<RuleEvent> handler = RiderDamageExecutor.handler(spec, sink);
		RiderDamageExecutor.Sink recursive = (targetEvent, targetSpec, key) -> {
			calls.incrementAndGet();
			keys.add(key);
			handler.accept(targetEvent);
			return null;
		};
		java.util.function.Consumer<RuleEvent> recursiveHandler = RiderDamageExecutor.handler(spec, recursive);
		recursiveHandler.accept(event);
		check(calls.get() == 1 && keys.size() == 1, "nested rider damage skipped");
		Object firstKey = keys.get(0);
		recursiveHandler.accept(event);
		check(calls.get() == 2 && !firstKey.equals(keys.get(1)), "guard resets and next key differs");
		RiderDamageExecutor.Sink failing = (targetEvent, targetSpec, key) -> {
			calls.incrementAndGet();
			throw new IllegalStateException("boom");
		};
		java.util.function.Consumer<RuleEvent> failingHandler = RiderDamageExecutor.handler(spec, failing);
		try {
			failingHandler.accept(event);
			throw new AssertionError("expected sink failure");
		} catch (IllegalStateException expected) {
			check(expected.getMessage().equals("boom"), "sink exception propagates");
		}
		int before = calls.get();
		RiderDamageExecutor.Sink counting = (targetEvent, targetSpec, key) -> {
			calls.incrementAndGet();
			return null;
		};
		RiderDamageExecutor.handler(spec, counting).accept(event);
		check(calls.get() == before + 1, "guard resets after exception");
		RiderDamageExecutor.handler(spec, sink).accept(null);
		check(calls.get() == before + 1, "null event skipped");
	}

	private static void testIndependentDedupe() {
		RiderDamageSpec spec = RiderDamageSpec.fromJson(json("{\"amount\":12.5}"));
		Object firstKey = RiderDamageExecutor.nextKey();
		Object secondKey = RiderDamageExecutor.nextKey();
		check(firstKey != secondKey && !firstKey.equals(secondKey), "keys are distinct");
		DamageCalculationInput target = new DamageCalculationInput(100.0D, Map.of(), List.of(), Map.of(), List.of());
		DamageDedupeTable table = new DamageDedupeTable();
		DamagePacket first = RiderDamageExecutor.createPacket(null, null, spec, CUT, HIT, firstKey, AttackForm.OTHER, Set.of());
		DamagePacket second = RiderDamageExecutor.createPacket(null, null, spec, CUT, HIT, secondKey, AttackForm.OTHER, Set.of());
		check(first.source() == null && first.attacker() == null, "createPacket keeps provided references");
		check(first.dedupeKey() == firstKey && second.dedupeKey() == secondKey, "packet carries dedupe key");
		check(first.deflection() == null && first.impact() == null && first.accumulation().isEmpty(), "additional hit is plain");
		check(first.channels().size() == 1 && first.channels().get(0).rawDamage() == 12.5F, "additional channel amount");
		check(first.channels().get(0).damageTypeTag().equals(CUT), "fallback damage tag retained");
		DamagePipelineRequest firstRequest = DamagePipelineRequest.bodyPart(first, TARGET, target, id("test", "head"), 0, Set.of());
		DamagePipelineRequest secondRequest = DamagePipelineRequest.bodyPart(second, TARGET, target, id("test", "head"), 0, Set.of());
		HitReceipt firstReceipt = DamageResolver.resolve(firstRequest, 7L, table, DamageEventPublisher.NOOP);
		HitReceipt secondReceipt = DamageResolver.resolve(secondRequest, 7L, table, DamageEventPublisher.NOOP);
		check(firstReceipt.outcome() == ResolutionOutcome.SETTLED && !firstReceipt.invalidated(), "first additional hit settles");
		check(secondReceipt.outcome() == ResolutionOutcome.SETTLED && !secondReceipt.invalidated(), "second additional hit settles independently");
		DamagePacket repeated = RiderDamageExecutor.createPacket(null, null, spec, CUT, HIT, firstKey, AttackForm.OTHER, Set.of());
		DamagePipelineRequest repeatedRequest = DamagePipelineRequest.bodyPart(repeated, TARGET, target, id("test", "head"), 0, Set.of());
		HitReceipt duplicate = DamageResolver.resolve(repeatedRequest, 7L, table, DamageEventPublisher.NOOP);
		check(duplicate.outcome() == ResolutionOutcome.DUPLICATE, "same key same tick deduplicated");
		DamagePacket nextTick = RiderDamageExecutor.createPacket(null, null, spec, CUT, HIT, firstKey, AttackForm.OTHER, Set.of());
		DamagePipelineRequest nextTickRequest = DamagePipelineRequest.bodyPart(nextTick, TARGET, target, id("test", "head"), 0, Set.of());
		HitReceipt nextTickReceipt = DamageResolver.resolve(nextTickRequest, 8L, table, DamageEventPublisher.NOOP);
		check(nextTickReceipt.outcome() == ResolutionOutcome.SETTLED, "new tick accepts same key");
		check(AttackForm.OTHER == first.attackForm() && first.attackTraits().isEmpty(), "additional metadata");
	}

	private static void testSignatures() {
		try {
			Method handler = RiderDamageExecutor.class.getDeclaredMethod("handler", RiderDamageSpec.class, RiderDamageExecutor.Sink.class);
			check(Modifier.isStatic(handler.getModifiers()), "handler factory");
			Method createPacket = RiderDamageExecutor.class.getDeclaredMethod("createPacket",
					net.minecraft.world.entity.Entity.class, net.minecraft.world.entity.Entity.class, RiderDamageSpec.class,
					ResourceLocation.class, HitContext.class, Object.class, AttackForm.class, Set.class);
			check(Modifier.isStatic(createPacket.getModifiers()), "packet factory");
		} catch (NoSuchMethodException exception) {
			throw new AssertionError("Rider damage contract method missing", exception);
		}
	}

	private static JsonObject json(String value) {
		return JsonParser.parseString(value).getAsJsonObject();
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("test", path);
	}

	private static ResourceLocation id(String namespace, String path) {
		return ResourceLocation.fromNamespaceAndPath(namespace, path);
	}

	private static void expectIllegal(Runnable action, String label) {
		try {
			action.run();
		} catch (IllegalArgumentException exception) {
			checks++;
			return;
		}
		throw new AssertionError("Expected IllegalArgumentException: " + label);
	}

	private static void check(boolean ok, String label) {
		if (!ok) {
			throw new AssertionError(label);
		}
		checks++;
	}
}