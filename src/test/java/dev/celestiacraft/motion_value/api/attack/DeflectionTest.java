package dev.celestiacraft.motion_value.api.attack;

import dev.celestiacraft.motion_value.MotionValue;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import top.matcha.somatics.api.damage.HitReceipt;
import top.matcha.somatics.api.damage.ResolutionOutcome;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class DeflectionTest {
	private static int checks;
	private static final ResourceLocation WEAPON = id("blade");
	private static final ResourceLocation MOVE = id("swing");
	private static final ResourceLocation RECOIL = id("recoil");

	public static void main(String[] args) {
		testRuleBuilder();
		testRuleRegistry();
		testRecoilState();
		testRecoilOffset();
		testReceiptValidity();
		testSharpnessRuntime();
		testControlSignatures();
		DeflectionRuleRegistry.clear();
		DeflectionControl.clearAll();
		SharpnessRuntime.clearAll();
		System.out.println("Deflection checks passed: " + checks);
	}

	private static void testRuleBuilder() {
		DeflectionRule defaults = DeflectionRule.builder().build();
		check(defaults.getThreshold(0) == 0 && defaults.getThreshold(SharpnessTier.PURPLE) == 0, "default thresholds disabled");
		check(defaults.getDamageTags().contains(MotionValue.loadResource("slash")) && defaults.getDamageTags().contains(MotionValue.loadResource("blunt")), "default damage tags");
		check(defaults.getRecoilMove() == null && defaults.getStaggerTicks() == 0 && !defaults.hasRecoil(), "default recoil empty");
		DeflectionRule noMove = DeflectionRule.builder().staggerTicks(8).lockDerivation(true).build();
		check(noMove.getRecoilMove() == null && noMove.hasRecoil(), "lock without recoil move still active");
		DeflectionControl.clearAll();
		UUID idleActor = UUID.randomUUID();
		DeflectionControl.begin(idleActor, 50L, noMove);
		check(DeflectionControl.isLocked(idleActor, 51L), "no recoil move locks derivation");
		DeflectionControl.clear(idleActor);
		DeflectionRule rule = DeflectionRule.builder()
				.thresholds(30, 28, 26, 24, 20, 16, 12)
				.damageTags(Set.of(id("cut")))
				.recoilMove(RECOIL)
				.staggerTicks(10)
				.recoilDistance(1.5D)
				.lockDerivation(true)
				.cancelWindow(4, 6)
				.normalSharpnessCost(1)
				.deflectSharpnessCost(3)
				.build();
		int[] expected = {30, 28, 26, 24, 20, 16, 12};
		for (int tier = 0; tier < 7; tier++) {
			check(rule.getThreshold(tier) == expected[tier], "tier threshold " + tier);
		}
		check(rule.getThreshold(SharpnessTier.RED) == 30 && rule.getThreshold(SharpnessTier.NONE) == 0, "enum threshold");
		check(rule.getThreshold(-1) == 0 && rule.getThreshold(7) == 0, "out of range tier");
		check(rule.getRecoilMove().equals(RECOIL) && rule.getStaggerTicks() == 10, "recoil config");
		check(rule.getRecoilDistance() == 1.5D && rule.isLockDerivation(), "motion config");
		check(rule.getCancelStart() == 4 && rule.getCancelEnd() == 6, "cancel config");
		check(rule.getNormalSharpnessCost() == 1 && rule.getDeflectSharpnessCost() == 3, "sharpness cost");
		check(rule.hasRecoil() && !rule.isInCancelWindow(-1) && !rule.isInCancelWindow(3), "cancel before window");
		check(rule.isInCancelWindow(4) && rule.isInCancelWindow(5) && !rule.isInCancelWindow(6), "half-open cancel window");
		DeflectionRule single = DeflectionRule.builder().threshold(SharpnessTier.BLUE, 18).staggerTicks(2).build();
		check(single.getThreshold(SharpnessTier.BLUE) == 18 && single.getThreshold(SharpnessTier.RED) == 0, "single tier threshold");
		expectIllegal(() -> {
			DeflectionRule.builder().thresholds(1, 2, 3);
		}, "threshold length");
		expectIllegal(() -> {
			DeflectionRule.builder().threshold(SharpnessTier.RED, 101);
		}, "threshold high");
		expectIllegal(() -> {
			DeflectionRule.builder().threshold(SharpnessTier.RED, -1);
		}, "threshold low");
		expectIllegal(() -> {
			DeflectionRule.builder().threshold(SharpnessTier.NONE, 10);
		}, "none threshold");
		expectIllegal(() -> {
			DeflectionRule.builder().staggerTicks(-1);
		}, "negative stagger");
		expectIllegal(() -> {
			DeflectionRule.builder().recoilDistance(-0.1D);
		}, "negative distance");
		expectIllegal(() -> {
			DeflectionRule.builder().recoilDistance(Double.NaN);
		}, "nan distance");
		expectIllegal(() -> {
			DeflectionRule.builder().cancelWindow(3, 2);
		}, "reversed window");
		expectIllegal(() -> {
			DeflectionRule.builder().cancelWindow(-1, 2);
		}, "negative window");
		expectIllegal(() -> {
			DeflectionRule.builder().staggerTicks(3).cancelWindow(2, 4).build();
		}, "window beyond stagger");
		expectIllegal(() -> {
			DeflectionRule.builder().normalSharpnessCost(-1);
		}, "negative normal cost");
		expectIllegal(() -> {
			DeflectionRule.builder().deflectSharpnessCost(-1);
		}, "negative deflect cost");
	}

	private static void testRuleRegistry() {
		DeflectionRuleRegistry.clear();
		DeflectionRule attackerRule = DeflectionRule.builder().threshold(SharpnessTier.RED, 10).build();
		DeflectionRule moveRule = DeflectionRule.builder().threshold(SharpnessTier.RED, 20).build();
		DeflectionRuleRegistry.registerAttacker(WEAPON, attackerRule);
		check(DeflectionRuleRegistry.find(MOVE, WEAPON) == attackerRule, "attacker fallback");
		check(DeflectionRuleRegistry.find(null, WEAPON) == attackerRule, "missing move fallback");
		check(DeflectionRuleRegistry.find(MOVE, null) == null, "missing attacker returns null");
		DeflectionRuleRegistry.registerMove(MOVE, moveRule);
		check(DeflectionRuleRegistry.find(MOVE, WEAPON) == moveRule, "move rule takes precedence");
		check(DeflectionRuleRegistry.find(id("other"), WEAPON) == attackerRule, "other move falls back");
		expectIllegal(() -> {
			DeflectionRuleRegistry.registerMove(MOVE, moveRule);
		}, "duplicate move rule");
		expectIllegal(() -> {
			DeflectionRuleRegistry.registerAttacker(WEAPON, attackerRule);
		}, "duplicate attacker rule");
		DeflectionRuleRegistry.unregisterMove(MOVE);
		check(DeflectionRuleRegistry.find(MOVE, WEAPON) == attackerRule, "unregister move");
		DeflectionRuleRegistry.unregisterAttacker(WEAPON);
		check(DeflectionRuleRegistry.find(MOVE, WEAPON) == null, "unregister attacker");
		DeflectionRuleRegistry.registerAttacker(WEAPON, attackerRule);
		DeflectionRuleRegistry.clear();
		check(DeflectionRuleRegistry.find(MOVE, WEAPON) == null, "clear rules");
	}

	private static void testRecoilState() {
		DeflectionControl.clearAll();
		UUID actor = UUID.randomUUID();
		DeflectionRule rule = DeflectionRule.builder().staggerTicks(10).lockDerivation(true)
				.cancelWindow(4, 6).build();
		DeflectionControl.begin(actor, 100L, rule);
		check(DeflectionControl.isLocked(actor, 100L), "locked at start");
		check(DeflectionControl.isLocked(actor, 103L), "locked before cancel window");
		check(!DeflectionControl.isLocked(actor, 104L), "cancel window unlocks");
		check(DeflectionControl.isCancelWindowOpen(actor, 104L), "cancel window open");
		check(DeflectionControl.isCancelWindowOpen(actor, 105L), "cancel window end edge");
		check(!DeflectionControl.isCancelWindowOpen(actor, 106L), "cancel window closed");
		check(DeflectionControl.isLocked(actor, 106L), "locked after cancel window");
		check(!DeflectionControl.isLocked(actor, 110L), "expired after stagger");
		DeflectionControl.begin(actor, 100L, rule);
		check(!DeflectionControl.isLocked(actor, 99L), "clock rollback not locked");
		DeflectionControl.begin(actor, 100L, DeflectionRule.builder().staggerTicks(10).build());
		check(!DeflectionControl.isLocked(actor, 101L), "unlocked when derivation lock disabled");
		DeflectionControl.clear(actor);
		check(!DeflectionControl.isLocked(actor, 101L), "cleared state unlocked");
		DeflectionControl.begin(actor, 100L, DeflectionRule.builder().staggerTicks(0).lockDerivation(true).build());
		check(!DeflectionControl.isLocked(actor, 100L), "zero stagger expires immediately");
		DeflectionControl.clearAll();
	}

	private static void testRecoilOffset() {
		Vec3 horizontal = DeflectionControl.computeRecoilOffset(new Vec3(2.0D, 1.0D, 0.0D), Vec3.ZERO,
				new Vec3(0.0D, 0.0D, 1.0D), 1.5D);
		check(near(horizontal.x, 1.5D) && near(horizontal.y, 0.0D) && near(horizontal.z, 0.0D), "away from target horizontal");
		Vec3 fallback = DeflectionControl.computeRecoilOffset(new Vec3(1.0D, 0.0D, 1.0D), new Vec3(1.0D, 0.0D, 1.0D),
				new Vec3(0.0D, 0.0D, 1.0D), 2.0D);
		check(near(fallback.x, 0.0D) && near(fallback.z, -2.0D), "same position uses back look");
		check(DeflectionControl.computeRecoilOffset(Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, 2.0D) == Vec3.ZERO, "no direction zero");
		check(DeflectionControl.computeRecoilOffset(new Vec3(2.0D, 0.0D, 0.0D), Vec3.ZERO, null, 0.0D) == Vec3.ZERO, "zero distance");
	}

	private static void testReceiptValidity() {
		check(DeflectionControl.isValidReceipt(receipt(ResolutionOutcome.SETTLED, false, false)), "settled valid");
		check(DeflectionControl.isValidReceipt(receipt(ResolutionOutcome.SETTLED, false, true)), "settled deflected valid");
		check(!DeflectionControl.isValidReceipt(receipt(ResolutionOutcome.CANCELLED, false, true)), "cancelled invalid");
		check(!DeflectionControl.isValidReceipt(receipt(ResolutionOutcome.DUPLICATE, false, true)), "duplicate invalid");
		check(!DeflectionControl.isValidReceipt(receipt(ResolutionOutcome.SETTLED, true, true)), "invalidated invalid");
		check(DeflectionControl.isValidDeflectedReceipt(receipt(ResolutionOutcome.SETTLED, false, true)), "deflected receipt");
		check(!DeflectionControl.isValidDeflectedReceipt(receipt(ResolutionOutcome.SETTLED, false, false)), "normal receipt");
		check(!DeflectionControl.isValidDeflectedReceipt(receipt(ResolutionOutcome.SETTLED, true, true)), "invalidated deflection skipped");
	}

	private static void testSharpnessRuntime() {
		SharpnessRuntime.clearAll();
		UUID first = UUID.randomUUID();
		UUID second = UUID.randomUUID();
		SharpnessRuntime.initialize(first, WEAPON, 90, 85);
		SharpnessRuntime.initialize(second, WEAPON, 30, 30);
		check(SharpnessRuntime.remaining(first) == 85 && SharpnessRuntime.remaining(second) == 30, "independent sharpness");
		check(SharpnessRuntime.consume(first, 5) == 5 && SharpnessRuntime.remaining(first) == 80, "consume sharpness");
		check(SharpnessRuntime.consume(first, 0) == 0 && SharpnessRuntime.consume(first, -3) == 0, "non-positive no consume");
		check(SharpnessRuntime.consume(first, 100) == 80 && SharpnessRuntime.remaining(first) == 0, "clamped consume");
		check(SharpnessRuntime.remaining(second) == 30, "other actor unaffected");
		SharpnessRuntime.initialize(first, WEAPON, 90, 200);
		check(SharpnessRuntime.remaining(first) == 90, "initial clamped to max");
		SharpnessRuntime.initialize(first, WEAPON, 90, -5);
		check(SharpnessRuntime.remaining(first) == 0, "initial clamped to zero");
		SharpnessRuntime.clear(first);
		check(SharpnessRuntime.remaining(first) == 0 && SharpnessRuntime.remaining(second) == 30, "clear single");
		SharpnessRuntime.clearAll();
		check(SharpnessRuntime.remaining(second) == 0, "clear all");
	}

	private static void testControlSignatures() {
		try {
			Method locked = DeflectionControl.class.getMethod("locked", net.minecraft.world.entity.LivingEntity.class);
			check(Modifier.isStatic(locked.getModifiers()) && Modifier.isPublic(locked.getModifiers())
					&& locked.getReturnType() == boolean.class, "locked signature");
			Method handle = DeflectionControl.class.getMethod("handleReceipt", net.minecraft.world.entity.LivingEntity.class,
					net.minecraft.world.entity.LivingEntity.class, dev.celestiacraft.motion_value.api.move.MoveDefinition.class,
					boolean.class, HitReceipt.class);
			check(Modifier.isStatic(handle.getModifiers()) && Modifier.isPublic(handle.getModifiers()), "handleReceipt signature");
			Method consume = SharpnessRuntime.class.getMethod("consume", net.minecraft.world.entity.LivingEntity.class, int.class);
			check(Modifier.isStatic(consume.getModifiers()) && consume.getReturnType() == int.class, "sharpness consume signature");
			Method register = DeflectionRuleRegistry.class.getMethod("registerMove", ResourceLocation.class, DeflectionRule.class);
			check(Modifier.isStatic(register.getModifiers()), "registerMove signature");
			check(DeflectionControl.sameMove(null, MOVE), "no current action allows recoil");
			check(DeflectionControl.sameMove(MOVE, MOVE), "same action allows recoil");
			check(!DeflectionControl.sameMove(id("other"), MOVE), "new action skips recoil");
		} catch (NoSuchMethodException exception) {
			throw new AssertionError("Required deflection contract method missing", exception);
		}
	}

	private static HitReceipt receipt(ResolutionOutcome outcome, boolean invalidated, boolean deflected) {
		return new HitReceipt(outcome, 0.0F, 0.0F, invalidated, null, -1, Set.of(), -1, -1, false, false,
				deflected, null, Map.of(), null, null, false, false, null, false, 0.0D, 0.0D, 0.0D, false,
				Map.of(), Set.of(), Set.of());
	}

	private static boolean near(double actual, double expected) {
		return Math.abs(actual - expected) < 1.0E-6D;
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("test", path);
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