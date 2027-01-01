package dev.celestiacraft.motion_value.api.skill;

import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.api.event.CombatStage;
import dev.celestiacraft.motion_value.api.event.RuleEvent;
import dev.celestiacraft.motion_value.api.modifier.ModifierApi;
import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.modifier.ModifierStage;
import dev.celestiacraft.motion_value.api.rule.Condition;
import dev.celestiacraft.motion_value.api.rule.EffectRegistry;
import dev.celestiacraft.motion_value.api.rule.Rule;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import dev.celestiacraft.motion_value.api.rule.TriggerRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import top.matcha.somatics.api.modifier.ModifierOperation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class SkillTriggerTest {
	private static final ResourceLocation TRIGGER_A = id("test:skill14b_trigger_a");
	private static final ResourceLocation TRIGGER_B = id("test:skill14b_trigger_b");
	private static final ResourceLocation EFFECT_ORDER = id("test:skill14b_order");
	private static final ResourceLocation EFFECT_CANCEL = id("test:skill14b_cancel");
	private static final ResourceLocation EFFECT_ADD_MODIFIER = id("test:skill14b_add_modifier");
	private static final ResourceLocation EFFECT_NESTED = id("test:skill14b_nested");
	private static final ResourceLocation EFFECT_THROW = id("test:skill14b_throw");
	private static final ResourceLocation EFFECT_EXIT = id("test:skill14b_exit");
	private static final ResourceLocation EFFECT_REFRESH = id("test:skill14b_refresh");
	private static final ResourceLocation EFFECT_CLEAR = id("test:skill14b_clear");
	private static final Attribute TEST_ATTRIBUTE = new RangedAttribute("test.skill14b_attribute", 1.0D, 0.0D, 1000.0D);
	private static final ResourceLocation STATE_VALUE = ResourceLocation.parse("somatics_core:test_stamina");
	private static final String STAT = "test:power";
	private static final List<String> LOG = new ArrayList<>();
	private static SkillRuntime<String> nestedRuntime;
	private static UUID nestedUuid;
	private static boolean nestedResult;
	private static SkillRuntime<String> hookRuntime;
	private static UUID hookUuid;
	private static FakeEnvironment hookEnvironment;
	private static Map<ResourceLocation, Integer> hookPoints;
	private static List<SkillDefinition> hookDefinitions;
	private static int checks;

	public static void main(String[] args) {
		TriggerRegistry.register(TRIGGER_A);
		TriggerRegistry.register(TRIGGER_B);
		SkillTriggers.ensureRegistered();
		registerEffects();
		testTriggerOrderAndLevel();
		testConditionAndCooldown();
		testStacksDurationAndTempModifiers();
		testDeactivateAndReenter();
		testInvalidAndReload();
		testRefreshInactive();
		testSnapshotAndDirty();
		testRecursionGuard();
		testExceptionCleanup();
		testEffectReentrancy();
		testCancelAndModifier();
		System.out.println("Skill trigger checks passed: " + checks);
	}

	private static void registerEffects() {
		EffectRegistry.registerFactory(EFFECT_ORDER, (params) -> {
			String label = params.get("label").getAsString();
			return (event) -> {
				ResourceLocation current = SkillApi.currentSkillId();
				LOG.add(label + "@" + event.getContext().getSkillLevel() + ":"
						+ (current == null ? "none" : current.getPath()));
			};
		});
		EffectRegistry.register(EFFECT_CANCEL, (event) -> {
			LOG.add("cancel");
			event.setCanceled(true);
		});
		EffectRegistry.register(EFFECT_ADD_MODIFIER, (event) -> {
			LOG.add("modifier");
			if (event instanceof RuleEvent.Pre pre) {
				pre.addModifier(new ModifierEntry(STAT, ModifierStage.FLAT, 3.5D, 0));
			}
		});
		EffectRegistry.register(EFFECT_NESTED, (event) -> {
			LOG.add("nested");
			RuleEvent nested = new RuleEvent(TRIGGER_A, new RuleContext(null, null, null, null, 0, RuleValues.EMPTY));
			nestedResult = nestedRuntime.trigger(nestedUuid, nested);
		});
		EffectRegistry.register(EFFECT_THROW, (event) -> {
			throw new IllegalStateException("boom");
		});
		EffectRegistry.register(EFFECT_EXIT, (event) -> {
			LOG.add("exit");
			hookRuntime.deactivate("player", hookUuid, hookEnvironment);
		});
		EffectRegistry.register(EFFECT_REFRESH, (event) -> {
			LOG.add("refresh");
			hookRuntime.refresh("player", hookUuid, hookPoints, hookDefinitions, hookEnvironment);
		});
		EffectRegistry.register(EFFECT_CLEAR, (event) -> {
			LOG.add("clear");
			hookRuntime.clear("player", hookUuid, hookEnvironment);
		});
	}

	private static void testTriggerOrderAndLevel() {
		LOG.clear();
		SkillDefinition defA = SkillDefinition.builder(id("test:skill14b_a"), 2)
				.thresholds(5, 10)
				.rules(1, orderedRule(TRIGGER_A, 1, "a-p1"))
				.rules(2, orderedRule(TRIGGER_A, 1, "a-p1b"), orderedRule(TRIGGER_A, 5, "a-p5"))
				.build();
		SkillDefinition defB = SkillDefinition.builder(id("test:skill14b_b"), 1)
				.thresholds(1)
				.rules(1, orderedRule(TRIGGER_A, 5, "b-p5"), orderedRule(TRIGGER_A, 9, "b-p9"))
				.build();
		SkillRuntime<String> runtime = new SkillRuntime<>();
		FakeEnvironment environment = new FakeEnvironment();
		UUID uuid = UUID.randomUUID();
		Map<ResourceLocation, Integer> points = new LinkedHashMap<>();
		points.put(defA.getId(), 12);
		points.put(defB.getId(), 3);
		List<ResourceLocation> changed = runtime.refreshWithChanges("player", uuid, points, List.of(defA, defB), environment);
		check(changed.contains(defA.getId()) && changed.contains(defB.getId()) && changed.size() == 2,
				"initial refresh reports changed levels");
		List<ResourceLocation> again = runtime.refreshWithChanges("player", uuid, points, List.of(defA, defB), environment);
		check(again.isEmpty(), "unchanged refresh reports no level change");
		RuleContext context = new RuleContext(null, null, null, null, 0, RuleValues.EMPTY);
		RuleEvent event = new RuleEvent(TRIGGER_A, context);
		check(runtime.trigger(uuid, event), "trigger executed matching rules");
		check(LOG.equals(List.of("b-p9@1:skill14b_b", "a-p5@2:skill14b_a",
				"b-p5@1:skill14b_b", "a-p1b@2:skill14b_a")), "priority skill and rule order: " + LOG);
		check(event.getContext().getSkillLevel() == 0, "skill level context restored");
		check(SkillApi.currentSkillId() == null, "current skill cleared after trigger");
		LOG.clear();
		Rule local = orderedRule(TRIGGER_A, 7, "local");
		check(runtime.trigger(uuid, event, (priority) -> {
			if (priority < local.getPriority() && LOG.size() == 1) {
				local.execute(event, 0);
			}
		}), "mixed dispatch");
		check(LOG.equals(List.of("b-p9@1:skill14b_b", "local@0:none", "a-p5@2:skill14b_a",
				"b-p5@1:skill14b_b", "a-p1b@2:skill14b_a")), "mixed priority and scope");
	}

	private static void testConditionAndCooldown() {
		LOG.clear();
		SkillDefinition defC = SkillDefinition.builder(id("test:skill14b_c"), 1)
				.thresholds(1).cooldownTicks(5).rules(1, orderedRule(TRIGGER_A, 0, "c")).build();
		SkillRuntime<String> runtime = new SkillRuntime<>();
		FakeEnvironment environment = new FakeEnvironment();
		UUID uuid = UUID.randomUUID();
		Map<ResourceLocation, Integer> points = Map.of(defC.getId(), 1);
		runtime.refresh("player", uuid, points, List.of(defC), environment);
		RuleEvent event = new RuleEvent(TRIGGER_A, new RuleContext(null, null, null, null, 0, RuleValues.EMPTY));
		check(runtime.trigger(uuid, event), "first trigger succeeds");
		check(LOG.equals(List.of("c@1:skill14b_c")), "cooldown effect executed once");
		check(runtime.cooldown(uuid, defC.getId()) == 5, "ordinary cooldown started");
		check(runtime.internalCooldown(uuid, defC.getId()) == 0, "internal cooldown untouched");
		check(!runtime.trigger(uuid, event), "cooldown blocks second trigger");
		check(LOG.size() == 1 && runtime.stacks(uuid, defC.getId()) == 1, "blocked trigger does not stack");
		for (int index = 0; index < 4; index++) {
			runtime.tick();
		}
		check(runtime.cooldown(uuid, defC.getId()) == 1 && !runtime.trigger(uuid, event),
				"cooldown still blocks at one tick");
		runtime.tick();
		check(runtime.cooldown(uuid, defC.getId()) == 0, "cooldown reaches zero");
		check(runtime.trigger(uuid, event) && LOG.size() == 2, "trigger succeeds after cooldown");
		check(runtime.cooldown(uuid, defC.getId()) == 5, "cooldown restarted");

		LOG.clear();
		SkillDefinition defFail = SkillDefinition.builder(id("test:skill14b_fail"), 1)
				.thresholds(1)
				.rules(1, new Rule(TRIGGER_A, 0, Condition.ALWAYS.not(),
						List.of(EffectRegistry.bind(EFFECT_ORDER, label("fail")))))
				.build();
		SkillRuntime<String> failRuntime = new SkillRuntime<>();
		UUID failUuid = UUID.randomUUID();
		failRuntime.refresh("player", failUuid, Map.of(defFail.getId(), 1), List.of(defFail), environment);
		check(!failRuntime.trigger(failUuid, new RuleEvent(TRIGGER_A,
				new RuleContext(null, null, null, null, 0, RuleValues.EMPTY))), "condition failure returns false");
		check(LOG.isEmpty() && failRuntime.stacks(failUuid, defFail.getId()) == 0
				&& failRuntime.cooldown(failUuid, defFail.getId()) == 0, "failed condition does not start timers");

		SkillDefinition defD = SkillDefinition.builder(id("test:skill14b_d"), 1)
				.thresholds(1).internalCooldownTicks(3).rules(1, orderedRule(TRIGGER_A, 0, "d")).build();
		SkillRuntime<String> internalRuntime = new SkillRuntime<>();
		UUID internalUuid = UUID.randomUUID();
		internalRuntime.refresh("player", internalUuid, Map.of(defD.getId(), 1), List.of(defD), environment);
		RuleEvent internalEvent = new RuleEvent(TRIGGER_A, new RuleContext(null, null, null, null, 0, RuleValues.EMPTY));
		check(internalRuntime.trigger(internalUuid, internalEvent), "internal cooldown first trigger");
		check(internalRuntime.internalCooldown(internalUuid, defD.getId()) == 3
				&& internalRuntime.cooldown(internalUuid, defD.getId()) == 0, "only internal cooldown started");
		check(!internalRuntime.trigger(internalUuid, internalEvent), "internal cooldown blocks trigger");
		for (int index = 0; index < 3; index++) {
			internalRuntime.tick();
		}
		check(internalRuntime.trigger(internalUuid, internalEvent), "internal cooldown expiry allows trigger");
	}

	private static void testStacksDurationAndTempModifiers() {
		LOG.clear();
		SkillDefinition defE = SkillDefinition.builder(id("test:skill14b_e"), 1)
				.thresholds(1).maxStacks(3).durationTicks(4).rules(1, orderedRule(TRIGGER_A, 0, "e")).build();
		SkillRuntime<String> runtime = new SkillRuntime<>();
		FakeEnvironment environment = new FakeEnvironment();
		UUID uuid = UUID.randomUUID();
		runtime.refresh("player", uuid, Map.of(defE.getId(), 1), List.of(defE), environment);
		RuleEvent event = new RuleEvent(TRIGGER_A, new RuleContext(null, null, null, null, 0, RuleValues.EMPTY));
		for (int expected = 1; expected <= 3; expected++) {
			check(runtime.trigger(uuid, event), "stack trigger " + expected);
			check(runtime.stacks(uuid, defE.getId()) == expected, "stacks grow to " + expected);
			check(runtime.duration(uuid, defE.getId()) == 4, "duration refreshed");
		}
		check(runtime.trigger(uuid, event), "stack trigger at cap");
		check(runtime.stacks(uuid, defE.getId()) == 3, "stacks capped at maxStacks");
		ModifierEntry flat = new ModifierEntry(STAT, ModifierStage.FLAT, 5.0D, 0);
		ModifierEntry percent = new ModifierEntry(STAT, ModifierStage.PERCENT, 0.1D, 0);
		check(runtime.addTemporaryModifier(uuid, defE.getId(), flat), "temp modifier added");
		check(!runtime.addTemporaryModifier(uuid, defE.getId(), new ModifierEntry(STAT, ModifierStage.FLAT, 5.0D, 0)),
				"identical temp modifier not duplicated");
		check(runtime.addTemporaryModifier(uuid, defE.getId(), percent), "second temp modifier added");
		check(runtime.temporaryModifiers(uuid, defE.getId()) == 2
				&& runtime.entries(uuid).size() == 2, "temp modifiers listed in entries");
		check(Math.abs(ModifierApi.evaluate(runtime.entries(uuid), STAT, 100.0D) - 115.5D) < 1.0E-9D,
				"temp modifiers evaluated by ModifierApi");
		SkillSnapshot.Entry entry = runtime.snapshot(uuid).get(defE.getId());
		check(entry != null && entry.getStacks() == 3 && entry.getDuration() == 4
				&& entry.getTemporaryModifiers() == 2 && entry.getLevel() == 1 && entry.getPoints() == 1,
				"snapshot reflects stacks duration and temp modifiers");
		check(runtime.removeTemporaryModifier(uuid, defE.getId(), percent), "one temp modifier removed");
		check(!runtime.removeTemporaryModifier(uuid, defE.getId(), percent), "removed modifier not present");
		check(runtime.temporaryModifiers(uuid, defE.getId()) == 1
				&& Math.abs(ModifierApi.evaluate(runtime.entries(uuid), STAT, 100.0D) - 105.0D) < 1.0E-9D,
				"removed temp modifier no longer applied");
		for (int index = 0; index < 3; index++) {
			runtime.tick();
		}
		check(runtime.duration(uuid, defE.getId()) == 1 && runtime.stacks(uuid, defE.getId()) == 3
				&& runtime.temporaryModifiers(uuid, defE.getId()) == 1, "duration counts down before expiry");
		runtime.tick();
		check(runtime.duration(uuid, defE.getId()) == 0 && runtime.stacks(uuid, defE.getId()) == 0
				&& runtime.temporaryModifiers(uuid, defE.getId()) == 0 && runtime.entries(uuid).isEmpty(),
				"duration expiry clears stacks and temp modifiers");
		check(runtime.addStacks(uuid, defE.getId(), 10) == 3, "addStacks clamps to max");
		check(runtime.setStacks(uuid, defE.getId(), -5) == 0, "setStacks clamps to zero");
		check(runtime.setStacks(uuid, defE.getId(), 2) == 2, "setStacks sets value");
		check(runtime.setDuration(uuid, defE.getId(), 10) == 10
				&& runtime.setDuration(uuid, defE.getId(), -3) == 0, "setDuration clamps negative");
		check(runtime.startCooldown(uuid, defE.getId(), 7) == 7
				&& runtime.cooldown(uuid, defE.getId()) == 7, "startCooldown sets value");
		check(runtime.clearCooldown(uuid, defE.getId()) && runtime.cooldown(uuid, defE.getId()) == 0
				&& !runtime.clearCooldown(uuid, defE.getId()), "clearCooldown clears once");
		check(runtime.startInternalCooldown(uuid, defE.getId(), 2) == 2
				&& runtime.internalCooldown(uuid, defE.getId()) == 2, "startInternalCooldown sets value");
		runtime.tick();
		runtime.tick();
		check(runtime.internalCooldown(uuid, defE.getId()) == 0, "internal cooldown counts down");
		ResourceLocation missing = id("test:skill14b_missing");
		check(runtime.addStacks(uuid, missing, 1) == -1 && runtime.setStacks(uuid, missing, 1) == -1
				&& runtime.setDuration(uuid, missing, 1) == -1 && runtime.startCooldown(uuid, missing, 1) == -1
				&& !runtime.addTemporaryModifier(uuid, missing, flat), "missing skill controls rejected");
	}

	private static void testDeactivateAndReenter() {
		LOG.clear();
		SkillDefinition defF = SkillDefinition.builder(id("test:skill14b_f"), 1)
				.thresholds(1).cooldownTicks(6).internalCooldownTicks(3).durationTicks(5).maxStacks(2)
				.modifiers(1, new ModifierEntry(STAT, ModifierStage.FLAT, 10.0D, 0))
				.attribute(1, TEST_ATTRIBUTE, AttributeModifier.Operation.ADDITION, 2.0D)
				.stateLimit(1, STATE_VALUE, ModifierOperation.FIXED, 10.0D)
				.rules(1, orderedRule(TRIGGER_A, 0, "f"))
				.build();
		SkillRuntime<String> runtime = new SkillRuntime<>();
		FakeEnvironment environment = new FakeEnvironment();
		UUID uuid = UUID.randomUUID();
		Map<ResourceLocation, Integer> points = Map.of(defF.getId(), 1);
		runtime.refresh("player", uuid, points, List.of(defF), environment);
		check(environment.attributes.size() == 1 && environment.stateLimits.size() == 1
				&& runtime.entries(uuid).size() == 1, "passives applied on activation");
		RuleEvent event = new RuleEvent(TRIGGER_A, new RuleContext(null, null, null, null, 0, RuleValues.EMPTY));
		check(runtime.trigger(uuid, event) && LOG.size() == 1, "trigger before manual exit");
		check(runtime.cooldown(uuid, defF.getId()) == 6 && runtime.internalCooldown(uuid, defF.getId()) == 3,
				"both cooldowns started on trigger");
		ModifierEntry flat = new ModifierEntry(STAT, ModifierStage.FLAT, 5.0D, 0);
		check(runtime.addTemporaryModifier(uuid, defF.getId(), flat) && runtime.entries(uuid).size() == 2,
				"temp modifier before manual exit");
		runtime.deactivate("player", uuid, environment);
		check(environment.attributes.isEmpty() && environment.stateLimits.isEmpty(), "manual exit revokes passives");
		check(runtime.entries(uuid).isEmpty() && runtime.stacks(uuid, defF.getId()) == 0
				&& runtime.duration(uuid, defF.getId()) == 0
				&& runtime.temporaryModifiers(uuid, defF.getId()) == 0, "manual exit clears temp state");
		check(runtime.cooldown(uuid, defF.getId()) == 6 && runtime.internalCooldown(uuid, defF.getId()) == 3,
				"manual exit keeps both cooldowns");
		check(!runtime.trigger(uuid, event), "trigger rejected while hunting inactive");
		SkillSnapshot.Entry inactive = runtime.snapshot(uuid).get(defF.getId());
		check(inactive != null && inactive.getLevel() == 0 && inactive.getPoints() == 0
				&& inactive.getCooldown() == 6 && inactive.getInternalCooldown() == 3
				&& inactive.getStacks() == 0, "snapshot keeps both cooldowns while inactive");
		runtime.tick();
		check(runtime.cooldown(uuid, defF.getId()) == 5 && runtime.internalCooldown(uuid, defF.getId()) == 2,
				"both cooldowns tick while inactive");
		environment.log.clear();
		runtime.refresh("player", uuid, points, List.of(defF), environment);
		check(environment.attributes.size() == 1 && environment.stateLimits.size() == 1
				&& environment.log.size() == 2, "reenter applies passives once without duplicates");
		check(runtime.entries(uuid).size() == 1, "reenter does not restore old temp modifiers");
		check(runtime.cooldown(uuid, defF.getId()) == 5 && runtime.internalCooldown(uuid, defF.getId()) == 2
				&& runtime.stacks(uuid, defF.getId()) == 0, "reenter keeps both cooldowns and cleared stacks");
		check(!runtime.trigger(uuid, event), "kept cooldowns still block after reenter");
		runtime.tick();
		runtime.tick();
		check(runtime.cooldown(uuid, defF.getId()) == 3 && runtime.internalCooldown(uuid, defF.getId()) == 0,
				"kept internal cooldown expires before ordinary cooldown");
		check(!runtime.trigger(uuid, event), "ordinary cooldown still blocks after internal expires");
		for (int index = 0; index < 3; index++) {
			runtime.tick();
		}
		check(runtime.cooldown(uuid, defF.getId()) == 0, "ordinary cooldown reaches zero");
		check(runtime.trigger(uuid, event) && LOG.size() == 2 && runtime.stacks(uuid, defF.getId()) == 1,
				"trigger succeeds after kept cooldowns expire");
		check(runtime.addTemporaryModifier(uuid, defF.getId(), flat) && runtime.entries(uuid).size() == 2,
				"temp modifier reapplied once after reenter");
	}

	private static void testInvalidAndReload() {
		LOG.clear();
		SkillDefinition defG = SkillDefinition.builder(id("test:skill14b_g"), 2)
				.thresholds(5, 10)
				.modifiers(1, new ModifierEntry(STAT, ModifierStage.FLAT, 2.0D, 0))
				.modifiers(2, new ModifierEntry(STAT, ModifierStage.FLAT, 4.0D, 0))
				.attribute(2, TEST_ATTRIBUTE, AttributeModifier.Operation.ADDITION, 1.0D)
				.stateLimit(2, STATE_VALUE, ModifierOperation.FIXED, 5.0D)
				.cooldownTicks(4).durationTicks(5).maxStacks(2)
				.rules(1, orderedRule(TRIGGER_A, 0, "g1"))
				.rules(2, orderedRule(TRIGGER_A, 0, "g2"))
				.build();
		SkillRuntime<String> runtime = new SkillRuntime<>();
		FakeEnvironment environment = new FakeEnvironment();
		UUID uuid = UUID.randomUUID();
		List<SkillDefinition> definitions = List.of(defG);
		List<ResourceLocation> changed = runtime.refreshWithChanges("player", uuid, Map.of(defG.getId(), 12),
				definitions, environment);
		check(changed.contains(defG.getId()) && runtime.level(uuid, defG.getId()) == 2, "level two active");
		check(environment.attributes.size() == 1 && environment.stateLimits.size() == 1
				&& runtime.entries(uuid).size() == 1, "level two passives applied");
		RuleEvent event = new RuleEvent(TRIGGER_A, new RuleContext(null, null, null, null, 0, RuleValues.EMPTY));
		check(runtime.trigger(uuid, event), "level two rule executed");
		ModifierEntry flat = new ModifierEntry(STAT, ModifierStage.FLAT, 5.0D, 0);
		check(runtime.addTemporaryModifier(uuid, defG.getId(), flat) && runtime.entries(uuid).size() == 2,
				"level two temp modifier");
		environment.log.clear();
		List<ResourceLocation> same = runtime.refreshWithChanges("player", uuid, Map.of(defG.getId(), 12),
				definitions, environment);
		check(same.isEmpty() && environment.log.isEmpty(), "same level refresh leaves environment untouched");
		check(runtime.cooldown(uuid, defG.getId()) == 4 && runtime.stacks(uuid, defG.getId()) == 1
				&& runtime.temporaryModifiers(uuid, defG.getId()) == 1, "same level refresh keeps runtime state");
		List<ResourceLocation> down = runtime.refreshWithChanges("player", uuid, Map.of(defG.getId(), 6),
				definitions, environment);
		check(down.contains(defG.getId()) && runtime.level(uuid, defG.getId()) == 1, "level drop detected");
		check(environment.attributes.isEmpty() && environment.stateLimits.isEmpty(), "level drop removes passives");
		check(runtime.entries(uuid).size() == 2 && runtime.cooldown(uuid, defG.getId()) == 4
				&& runtime.stacks(uuid, defG.getId()) == 1, "level drop keeps runtime state and updates passives");
		List<ResourceLocation> zero = runtime.refreshWithChanges("player", uuid, Map.of(defG.getId(), 3),
				definitions, environment);
		check(zero.contains(defG.getId()) && runtime.level(uuid, defG.getId()) == 0, "zero level detected");
		check(runtime.entries(uuid).isEmpty() && runtime.cooldown(uuid, defG.getId()) == 0
				&& runtime.stacks(uuid, defG.getId()) == 0 && runtime.duration(uuid, defG.getId()) == 0
				&& runtime.temporaryModifiers(uuid, defG.getId()) == 0, "zero level clears all runtime state");
		check(runtime.snapshot(uuid).get(defG.getId()) == null, "zero level drops snapshot entry");
		runtime.refresh("player", uuid, Map.of(defG.getId(), 12), definitions, environment);
		check(environment.attributes.size() == 1 && environment.stateLimits.size() == 1, "reactivated level two");
		List<ResourceLocation> removed = runtime.refreshWithChanges("player", uuid, Map.of(), List.of(), environment);
		check(removed.contains(defG.getId()), "removed definition reports level change");
		check(environment.attributes.isEmpty() && environment.stateLimits.isEmpty()
				&& runtime.entries(uuid).isEmpty() && runtime.snapshot(uuid).isEmpty(),
				"removed definition clears state");
	}

	private static void testRefreshInactive() {
		SkillDefinition defH = SkillDefinition.builder(id("test:skill14b_h"), 1)
				.thresholds(1).cooldownTicks(5).internalCooldownTicks(4)
				.rules(1, orderedRule(TRIGGER_A, 0, "h")).build();
		SkillDefinition defI = SkillDefinition.builder(id("test:skill14b_i"), 1)
				.thresholds(2).cooldownTicks(5).rules(1, orderedRule(TRIGGER_A, 0, "i")).build();
		SkillRuntime<String> runtime = new SkillRuntime<>();
		FakeEnvironment environment = new FakeEnvironment();
		UUID uuid = UUID.randomUUID();
		Map<ResourceLocation, Integer> points = new LinkedHashMap<>();
		points.put(defH.getId(), 1);
		points.put(defI.getId(), 2);
		runtime.refresh("player", uuid, points, List.of(defH, defI), environment);
		RuleEvent event = new RuleEvent(TRIGGER_A, new RuleContext(null, null, null, null, 0, RuleValues.EMPTY));
		check(runtime.trigger(uuid, event), "trigger before inactive refresh");
		runtime.deactivate("player", uuid, environment);
		check(runtime.cooldown(uuid, defH.getId()) == 5 && runtime.internalCooldown(uuid, defH.getId()) == 4
				&& runtime.cooldown(uuid, defI.getId()) == 5, "both skills keep cooldowns after manual exit");
		runtime.refreshInactive(uuid, points, List.of(defH, defI));
		check(runtime.cooldown(uuid, defH.getId()) == 5 && runtime.internalCooldown(uuid, defH.getId()) == 4
				&& runtime.cooldown(uuid, defI.getId()) == 5, "equipment refresh keeps valid cooldowns");
		Map<ResourceLocation, Integer> changed = new LinkedHashMap<>();
		changed.put(defH.getId(), 1);
		changed.put(defI.getId(), 1);
		runtime.refreshInactive(uuid, changed, List.of(defH, defI));
		check(runtime.cooldown(uuid, defI.getId()) == 0 && runtime.snapshot(uuid).get(defI.getId()) == null
				&& runtime.cooldown(uuid, defH.getId()) == 5, "below threshold source removal clears only that skill");
		runtime.refreshInactive(uuid, Map.of(), List.of(defH, defI));
		check(runtime.cooldown(uuid, defH.getId()) == 0 && runtime.snapshot(uuid).isEmpty(),
				"unequipped source clears remaining cooldown");
		runtime.refreshInactive(uuid, points, List.of());
		check(runtime.snapshot(uuid).isEmpty(), "reloaded definitions without skill clear state");
	}

	private static void testSnapshotAndDirty() {
		SkillDefinition defH = SkillDefinition.builder(id("test:skill14b_snap"), 1)
				.thresholds(1).cooldownTicks(5).internalCooldownTicks(3).durationTicks(4).maxStacks(2)
				.rules(1, orderedRule(TRIGGER_A, 0, "snap")).build();
		SkillRuntime<String> runtime = new SkillRuntime<>();
		FakeEnvironment environment = new FakeEnvironment();
		UUID uuid = UUID.randomUUID();
		runtime.refresh("player", uuid, Map.of(defH.getId(), 1), List.of(defH), environment);
		check(runtime.takeDirty().contains(uuid) && runtime.takeDirty().isEmpty(), "refresh marks dirty once");
		check(runtime.snapshotPlayers().contains(uuid), "snapshot player listed");
		RuleEvent event = new RuleEvent(TRIGGER_A, new RuleContext(null, null, null, null, 0, RuleValues.EMPTY));
		check(runtime.trigger(uuid, event) && runtime.takeDirty().contains(uuid), "trigger marks dirty");
		SkillSnapshot.Entry entry = runtime.snapshot(uuid).get(defH.getId());
		check(entry != null && entry.getPoints() == 1 && entry.getLevel() == 1 && entry.getCooldown() == 5
				&& entry.getInternalCooldown() == 3 && entry.getStacks() == 1 && entry.getDuration() == 4
				&& entry.getTemporaryModifiers() == 0, "snapshot fields after trigger");
		runtime.tick();
		check(runtime.cooldown(uuid, defH.getId()) == 4 && runtime.internalCooldown(uuid, defH.getId()) == 2
				&& runtime.duration(uuid, defH.getId()) == 3, "timers decrement once per tick");
		check(runtime.takeDirty().isEmpty(), "mid-countdown tick does not spam dirty sync");
		runtime.tick();
		runtime.tick();
		check(runtime.takeDirty().contains(uuid), "internal cooldown boundary marks dirty");
		SkillSnapshot.Entry internalDone = runtime.snapshot(uuid).get(defH.getId());
		check(internalDone != null && internalDone.getInternalCooldown() == 0
				&& internalDone.getCooldown() == 2 && internalDone.getDuration() == 1
				&& internalDone.getStacks() == 1, "internal cooldown boundary snapshot values");
		runtime.tick();
		check(runtime.takeDirty().contains(uuid), "duration expiry marks dirty");
		SkillSnapshot.Entry expired = runtime.snapshot(uuid).get(defH.getId());
		check(expired != null && expired.getStacks() == 0 && expired.getDuration() == 0
				&& expired.getInternalCooldown() == 0 && expired.getCooldown() == 1,
				"expired snapshot boundary values");
		runtime.tick();
		check(runtime.cooldown(uuid, defH.getId()) == 0 && runtime.takeDirty().contains(uuid),
				"cooldown boundary marks dirty");
		runtime.clear("player", uuid, environment);
		check(runtime.takeDirty().contains(uuid) && runtime.snapshotPlayers().isEmpty()
				&& runtime.snapshot(uuid).isEmpty(), "clear marks dirty and drops snapshot");
		check(runtime.takeDirty().isEmpty(), "dirty set cleared after take");
	}

	private static void testRecursionGuard() {
		LOG.clear();
		SkillDefinition defN = SkillDefinition.builder(id("test:skill14b_n"), 1)
				.thresholds(1).rules(1, plainRule(TRIGGER_A, 0, Condition.ALWAYS, EFFECT_NESTED)).build();
		SkillRuntime<String> runtime = new SkillRuntime<>();
		FakeEnvironment environment = new FakeEnvironment();
		UUID uuid = UUID.randomUUID();
		nestedRuntime = runtime;
		nestedUuid = uuid;
		nestedResult = true;
		runtime.refresh("player", uuid, Map.of(defN.getId(), 1), List.of(defN), environment);
		RuleEvent event = new RuleEvent(TRIGGER_A, new RuleContext(null, null, null, null, 0, RuleValues.EMPTY));
		check(runtime.trigger(uuid, event), "outer trigger succeeds");
		check(!nestedResult && LOG.equals(List.of("nested")), "same trigger reentry blocked");
		check(runtime.trigger(uuid, event) && LOG.size() == 2, "guard released after outer trigger");
		nestedRuntime = null;
	}

	private static void testExceptionCleanup() {
		SkillDefinition defT = SkillDefinition.builder(id("test:skill14b_t"), 1)
				.thresholds(1).rules(1, plainRule(TRIGGER_A, 0, Condition.ALWAYS, EFFECT_THROW)).build();
		SkillRuntime<String> runtime = new SkillRuntime<>();
		FakeEnvironment environment = new FakeEnvironment();
		UUID uuid = UUID.randomUUID();
		runtime.refresh("player", uuid, Map.of(defT.getId(), 1), List.of(defT), environment);
		RuleEvent event = new RuleEvent(TRIGGER_A, new RuleContext(null, null, null, null, 0, RuleValues.EMPTY));
		boolean thrown = false;
		try {
			runtime.trigger(uuid, event);
		} catch (IllegalStateException expected) {
			thrown = true;
		}
		check(thrown, "effect exception propagates");
		check(SkillApi.currentSkillId() == null, "current skill cleared after exception");
		boolean repeated = false;
		try {
			runtime.trigger(uuid, event);
		} catch (IllegalStateException expected) {
			repeated = true;
		}
		check(repeated, "recursion guard and skill stack cleaned after exception");
	}

	private static void testEffectReentrancy() {
		checkReentrantDeactivate();
		checkReentrantRefresh();
		checkReentrantUnequip();
		checkReentrantClear();
	}

	private static void checkReentrantDeactivate() {
		LOG.clear();
		SkillDefinition first = SkillDefinition.builder(id("test:skill14b_exit_a"), 1)
				.thresholds(1).cooldownTicks(6).internalCooldownTicks(3).durationTicks(4).maxStacks(2)
				.rules(1, plainRule(TRIGGER_A, 5, Condition.ALWAYS, EFFECT_EXIT)).build();
		SkillDefinition later = SkillDefinition.builder(id("test:skill14b_exit_b"), 1)
				.thresholds(1).rules(1, orderedRule(TRIGGER_A, 1, "exit-later")).build();
		SkillRuntime<String> runtime = new SkillRuntime<>();
		FakeEnvironment environment = new FakeEnvironment();
		UUID uuid = UUID.randomUUID();
		Map<ResourceLocation, Integer> points = new LinkedHashMap<>();
		points.put(first.getId(), 1);
		points.put(later.getId(), 1);
		List<SkillDefinition> definitions = List.of(first, later);
		runtime.refresh("player", uuid, points, definitions, environment);
		hookRuntime = runtime;
		hookUuid = uuid;
		hookEnvironment = environment;
		hookPoints = points;
		hookDefinitions = definitions;
		RuleEvent event = new RuleEvent(TRIGGER_A, new RuleContext(null, null, null, null, 0, RuleValues.EMPTY));
		runtime.trigger(uuid, event);
		check(LOG.equals(List.of("exit")), "deactivate callback stops stale candidates: " + LOG);
		check(runtime.stacks(uuid, first.getId()) == 0 && runtime.cooldown(uuid, first.getId()) == 0
				&& runtime.internalCooldown(uuid, first.getId()) == 0 && runtime.duration(uuid, first.getId()) == 0
				&& runtime.snapshot(uuid).isEmpty(), "deactivate callback not overwritten by trigger bookkeeping");
		runtime.tick();
		check(runtime.snapshot(uuid).isEmpty(), "stale trigger does not restart timers after deactivate");
	}

	private static void checkReentrantRefresh() {
		LOG.clear();
		SkillDefinition first = SkillDefinition.builder(id("test:skill14b_refresh_a"), 1)
				.thresholds(1).cooldownTicks(6).durationTicks(4).maxStacks(2)
				.rules(1, plainRule(TRIGGER_A, 5, Condition.ALWAYS, EFFECT_REFRESH)).build();
		SkillDefinition later = SkillDefinition.builder(id("test:skill14b_refresh_b"), 1)
				.thresholds(1).rules(1, orderedRule(TRIGGER_A, 1, "refresh-later")).build();
		SkillRuntime<String> runtime = new SkillRuntime<>();
		FakeEnvironment environment = new FakeEnvironment();
		UUID uuid = UUID.randomUUID();
		Map<ResourceLocation, Integer> points = new LinkedHashMap<>();
		points.put(first.getId(), 1);
		points.put(later.getId(), 1);
		List<SkillDefinition> definitions = List.of(first, later);
		runtime.refresh("player", uuid, points, definitions, environment);
		hookRuntime = runtime;
		hookUuid = uuid;
		hookEnvironment = environment;
		hookPoints = points;
		hookDefinitions = definitions;
		RuleEvent event = new RuleEvent(TRIGGER_A, new RuleContext(null, null, null, null, 0, RuleValues.EMPTY));
		runtime.trigger(uuid, event);
		check(LOG.equals(List.of("refresh")), "refresh callback stops stale candidates: " + LOG);
		check(runtime.stacks(uuid, first.getId()) == 0 && runtime.cooldown(uuid, first.getId()) == 0
				&& runtime.duration(uuid, first.getId()) == 0 && runtime.stacks(uuid, later.getId()) == 0,
				"stale trigger cannot overwrite refreshed state");
		SkillSnapshot.Entry refreshed = runtime.snapshot(uuid).get(first.getId());
		check(refreshed != null && refreshed.getLevel() == 1 && refreshed.getStacks() == 0
				&& refreshed.getCooldown() == 0 && refreshed.getDuration() == 0, "refresh callback keeps recomputed state");
	}

	private static void checkReentrantUnequip() {
		LOG.clear();
		SkillDefinition first = SkillDefinition.builder(id("test:skill14b_unequip_a"), 1)
				.thresholds(1).cooldownTicks(6).durationTicks(4).maxStacks(2)
				.rules(1, plainRule(TRIGGER_A, 5, Condition.ALWAYS, EFFECT_REFRESH)).build();
		SkillDefinition later = SkillDefinition.builder(id("test:skill14b_unequip_b"), 1)
				.thresholds(1).rules(1, orderedRule(TRIGGER_A, 1, "unequip-later")).build();
		SkillRuntime<String> runtime = new SkillRuntime<>();
		FakeEnvironment environment = new FakeEnvironment();
		UUID uuid = UUID.randomUUID();
		Map<ResourceLocation, Integer> points = new LinkedHashMap<>();
		points.put(first.getId(), 1);
		points.put(later.getId(), 1);
		List<SkillDefinition> definitions = List.of(first, later);
		runtime.refresh("player", uuid, points, definitions, environment);
		hookRuntime = runtime;
		hookUuid = uuid;
		hookEnvironment = environment;
		hookPoints = Map.of(later.getId(), 1);
		hookDefinitions = definitions;
		RuleEvent event = new RuleEvent(TRIGGER_A, new RuleContext(null, null, null, null, 0, RuleValues.EMPTY));
		runtime.trigger(uuid, event);
		check(LOG.equals(List.of("refresh")), "equipment change callback stops stale candidates: " + LOG);
		check(runtime.snapshot(uuid).get(first.getId()) == null && runtime.stacks(uuid, first.getId()) == 0
				&& runtime.cooldown(uuid, first.getId()) == 0, "unequipped skill cleared without stale write");
		SkillSnapshot.Entry kept = runtime.snapshot(uuid).get(later.getId());
		check(kept != null && kept.getLevel() == 1 && kept.getStacks() == 0 && kept.getCooldown() == 0,
				"remaining skill not executed by stale candidate");
	}

	private static void checkReentrantClear() {
		LOG.clear();
		SkillDefinition first = SkillDefinition.builder(id("test:skill14b_clear_a"), 1)
				.thresholds(1).cooldownTicks(6).durationTicks(4).maxStacks(2)
				.rules(1, plainRule(TRIGGER_A, 5, Condition.ALWAYS, EFFECT_CLEAR)).build();
		SkillDefinition later = SkillDefinition.builder(id("test:skill14b_clear_b"), 1)
				.thresholds(1).rules(1, orderedRule(TRIGGER_A, 1, "clear-later")).build();
		SkillRuntime<String> runtime = new SkillRuntime<>();
		FakeEnvironment environment = new FakeEnvironment();
		UUID uuid = UUID.randomUUID();
		Map<ResourceLocation, Integer> points = new LinkedHashMap<>();
		points.put(first.getId(), 1);
		points.put(later.getId(), 1);
		List<SkillDefinition> definitions = List.of(first, later);
		runtime.refresh("player", uuid, points, definitions, environment);
		hookRuntime = runtime;
		hookUuid = uuid;
		hookEnvironment = environment;
		hookPoints = points;
		hookDefinitions = definitions;
		RuleEvent event = new RuleEvent(TRIGGER_A, new RuleContext(null, null, null, null, 0, RuleValues.EMPTY));
		runtime.trigger(uuid, event);
		check(LOG.equals(List.of("clear")), "clear callback stops stale candidates: " + LOG);
		check(runtime.snapshot(uuid).isEmpty() && runtime.stacks(uuid, first.getId()) == 0
				&& runtime.stacks(uuid, later.getId()) == 0, "clear callback state not overwritten");
		runtime.tick();
		check(runtime.snapshot(uuid).isEmpty() && runtime.snapshotPlayers().isEmpty(),
				"clear callback leaves no timer player");
	}

	private static void testCancelAndModifier() {
		LOG.clear();
		SkillDefinition defCancel = SkillDefinition.builder(id("test:skill14b_cancel"), 1)
				.thresholds(1).rules(1, plainRule(CombatStage.HIT_PRE.getId(), 5, Condition.ALWAYS, EFFECT_CANCEL))
				.build();
		SkillDefinition defLater = SkillDefinition.builder(id("test:skill14b_later"), 1)
				.thresholds(1).rules(1, orderedRule(CombatStage.HIT_PRE.getId(), 1, "later")).build();
		SkillRuntime<String> runtime = new SkillRuntime<>();
		FakeEnvironment environment = new FakeEnvironment();
		UUID uuid = UUID.randomUUID();
		Map<ResourceLocation, Integer> points = new LinkedHashMap<>();
		points.put(defCancel.getId(), 1);
		points.put(defLater.getId(), 1);
		runtime.refresh("player", uuid, points, List.of(defCancel, defLater), environment);
		RuleEvent.Pre cancelEvent = new RuleEvent.Pre(CombatStage.HIT_PRE,
				new RuleContext(null, null, null, null, 0, RuleValues.EMPTY), List.of());
		RuleEvent.Pre preempted = new RuleEvent.Pre(CombatStage.HIT_PRE, cancelEvent.getContext(), List.of());
		check(!runtime.trigger(uuid, preempted, (priority) -> {
			preempted.setCanceled(true);
		}) && LOG.isEmpty(), "local cancellation blocks skills");
		check(runtime.trigger(uuid, cancelEvent), "canceling rule executed");
		check(cancelEvent.isCanceled(), "cancel shared with original event");
		check(LOG.equals(List.of("cancel")), "later rule skipped after cancel");
		check(runtime.stacks(uuid, defCancel.getId()) == 1 && runtime.stacks(uuid, defLater.getId()) == 0,
				"cooldown stack applied only to executed skill");
		LOG.clear();
		SkillDefinition defMod = SkillDefinition.builder(id("test:skill14b_mod"), 1)
				.thresholds(1).rules(1, plainRule(CombatStage.HIT_PRE.getId(), 5, Condition.ALWAYS, EFFECT_ADD_MODIFIER))
				.build();
		SkillRuntime<String> modRuntime = new SkillRuntime<>();
		UUID modUuid = UUID.randomUUID();
		modRuntime.refresh("player", modUuid, Map.of(defMod.getId(), 1), List.of(defMod), environment);
		RuleEvent.Pre modEvent = new RuleEvent.Pre(CombatStage.HIT_PRE,
				new RuleContext(null, null, null, null, 0, RuleValues.EMPTY), List.of());
		check(modRuntime.trigger(modUuid, modEvent), "modifier rule executed");
		check(modEvent.getModifiers().size() == 1 && modEvent.getModifiers().get(0).getStatKey().equals(STAT)
				&& modEvent.getModifiers().get(0).getValue() == 3.5D, "modifier shared with original event");
		check(LOG.equals(List.of("modifier")), "modifier effect logged");
	}

	private static JsonObject label(String value) {
		JsonObject args = new JsonObject();
		args.addProperty("label", value);
		return args;
	}

	private static Rule orderedRule(ResourceLocation trigger, int priority, String label) {
		return new Rule(trigger, priority, Condition.ALWAYS, List.of(EffectRegistry.bind(EFFECT_ORDER, label(label))));
	}

	private static Rule plainRule(ResourceLocation trigger, int priority, Condition condition, ResourceLocation effect) {
		return new Rule(trigger, priority, condition, List.of(EffectRegistry.bind(effect)));
	}

	private static ResourceLocation id(String value) {
		return ResourceLocation.parse(value);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
		checks++;
	}

	private static class FakeEnvironment implements SkillEnvironment<String> {
		private final Map<UUID, SkillAttributeModifier> attributes = new LinkedHashMap<>();
		private final Map<ResourceLocation, SkillStateLimitModifier> stateLimits = new LinkedHashMap<>();
		private final List<String> log = new ArrayList<>();

		@Override
		public void addAttribute(String player, SkillAttributeModifier modifier) {
			attributes.put(modifier.getUuid(), modifier);
			log.add("addAttr:" + modifier.getUuid());
		}

		@Override
		public void removeAttribute(String player, SkillAttributeModifier modifier) {
			attributes.remove(modifier.getUuid());
			log.add("removeAttr:" + modifier.getUuid());
		}

		@Override
		public void addStateLimit(String player, SkillStateLimitModifier modifier) {
			stateLimits.put(modifier.getSourceId(), modifier);
			log.add("addState:" + modifier.getSourceId());
		}

		@Override
		public void removeStateLimit(String player, SkillStateLimitModifier modifier) {
			stateLimits.remove(modifier.getSourceId());
			log.add("removeState:" + modifier.getSourceId());
		}
	}
}