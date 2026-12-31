package dev.celestiacraft.motion_value.api.skill;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.celestiacraft.motion_value.api.modifier.ModifierApi;
import dev.celestiacraft.motion_value.api.modifier.ModifierBounds;
import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.modifier.ModifierSnapshot;
import dev.celestiacraft.motion_value.api.modifier.ModifierStage;
import dev.celestiacraft.motion_value.api.rule.EffectRegistry;
import dev.celestiacraft.motion_value.api.rule.Rule;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import dev.celestiacraft.motion_value.api.rule.TriggerRegistry;
import net.minecraft.SharedConstants;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import top.matcha.somatics.api.modifier.ModifierOperation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Predicate;

public class SkillTest {
	private static final Attribute TEST_ATTRIBUTE = new RangedAttribute("test.skill_attribute", 1.0D, 0.0D, 1000.0D);
	private static final ResourceLocation STATE_VALUE = ResourceLocation.parse("somatics_core:test_stamina");
	private static int checks;

	public static void main(String[] args) {
		testPointsAndDefinition();
		testDeterministicIds();
		testRegistryAndReload();
		testRuntime();
		testSelector();
		testSources();
		System.out.println("Skill checks passed: " + checks);
	}

	private static void testPointsAndDefinition() {
		ResourceLocation id = id("test:def_a");
		SkillPoint point = new SkillPoint(id, 3);
		check(point.getSkillId().equals(id) && point.getAmount() == 3, "skill point getters");
		check(new SkillPoint(id, 0).getAmount() == 0, "zero point allowed");
		expect(IllegalArgumentException.class, () -> {
			new SkillPoint(id, -1);
		});
		expect(NullPointerException.class, () -> {
			new SkillPoint(null, 1);
		});

		SkillDefinition definition = SkillDefinition.builder(id, 3)
				.thresholds(5, 10, 20)
				.modifiers(1, new ModifierEntry("test:attack", ModifierStage.FLAT, 5.0D, 0))
				.modifiers(2, new ModifierEntry("test:attack", ModifierStage.PERCENT, 0.2D, 3))
				.modifiers(2, new ModifierEntry("test:crit", ModifierStage.FINAL_MULTIPLIER, 1.5D, 1))
				.attribute(1, TEST_ATTRIBUTE, AttributeModifier.Operation.ADDITION, 2.0D)
				.attribute(1, TEST_ATTRIBUTE, AttributeModifier.Operation.MULTIPLY_BASE, 0.1D)
				.attribute(2, TEST_ATTRIBUTE, AttributeModifier.Operation.ADDITION, 4.0D)
				.stateLimit(1, STATE_VALUE, ModifierOperation.FIXED, 10.0D)
				.stateLimit(2, STATE_VALUE, ModifierOperation.PERCENT, 20.0D, 5)
				.cooldownTicks(40)
				.internalCooldownTicks(10)
				.durationTicks(100)
				.maxStacks(3)
				.build();
		check(definition.getId().equals(id), "definition id");
		check(definition.getMaxLevel() == 3, "max level");
		check(definition.getThresholds().equals(List.of(5, 10, 20)), "threshold list");
		check(definition.getThreshold(2) == 10, "threshold getter");
		expect(IllegalArgumentException.class, () -> {
			definition.getThreshold(0);
		});
		expect(IllegalArgumentException.class, () -> {
			definition.getThreshold(4);
		});
		check(definition.levelFor(0) == 0, "zero points");
		check(definition.levelFor(4) == 0, "below first threshold");
		check(definition.levelFor(5) == 1, "first threshold exact");
		check(definition.levelFor(9) == 1, "between thresholds");
		check(definition.levelFor(10) == 2, "second threshold exact");
		check(definition.levelFor(19) == 2, "below third threshold");
		check(definition.levelFor(20) == 3, "third threshold exact");
		check(definition.levelFor(9999) == 3, "capped at max level");
		expect(IllegalArgumentException.class, () -> {
			definition.levelFor(-1);
		});
		check(definition.getModifiers(0).isEmpty() && definition.getModifiers(3).isEmpty(), "empty levels");
		check(definition.getModifiers(1).size() == 1 && definition.getModifiers(2).size() == 2, "modifier levels");
		expect(IllegalArgumentException.class, () -> {
			definition.getModifiers(4);
		});
		expect(UnsupportedOperationException.class, () -> {
			definition.getModifiers(1).add(new ModifierEntry("test:x", ModifierStage.FLAT, 1.0D, 0));
		});
		check(definition.getAttributeModifiers(1).size() == 2, "attribute modifiers");
		check(definition.getAttributeModifiers(0).isEmpty(), "no level zero attribute");
		SkillAttributeModifier first = definition.getAttributeModifiers(1).get(0);
		SkillAttributeModifier second = definition.getAttributeModifiers(1).get(1);
		check(first.getUuid().equals(SkillUuids.attribute(id, 0)), "first attribute uuid");
		check(second.getUuid().equals(SkillUuids.attribute(id, 1)), "second attribute uuid");
		check(first.getUuid() != second.getUuid(), "attribute uuid distinct");
		check(first.getName().equals(SkillUuids.attributeName(id, 0)), "attribute name");
		check(first.getAttribute() == TEST_ATTRIBUTE && first.getOperation() == AttributeModifier.Operation.ADDITION
				&& first.getAmount() == 2.0D, "attribute fields");
		check(definition.getStateLimitModifiers(1).get(0).getSourceId().equals(SkillUuids.stateLimitSource(id, 0)),
				"state limit source");
		SkillStateLimitModifier limit = definition.getStateLimitModifiers(2).get(0);
		check(limit.getPriority() == 5 && limit.getValue() == 20.0D
				&& limit.getOperation() == ModifierOperation.PERCENT, "state limit fields");
		check(definition.getCooldownTicks() == 40 && definition.getInternalCooldownTicks() == 10
				&& definition.getDurationTicks() == 100 && definition.getMaxStacks() == 3, "runtime config getters");
		SkillDefinition defaults = SkillDefinition.builder(id("test:def_defaults"), 1).thresholds(1).build();
		check(defaults.getCooldownTicks() == 0 && defaults.getInternalCooldownTicks() == 0
				&& defaults.getDurationTicks() == 0 && defaults.getMaxStacks() == 1, "config defaults");
		check(defaults.getModifiers(1).isEmpty() && defaults.getRules(1).isEmpty()
				&& defaults.getAttributeModifiers(1).isEmpty()
				&& defaults.getStateLimitModifiers(1).isEmpty(), "empty defaults");

		expect(IllegalArgumentException.class, () -> {
			SkillDefinition.builder(id("test:bad_level"), 0);
		});
		expect(IllegalArgumentException.class, () -> {
			SkillDefinition.builder(id("test:bad_level"), 2).threshold(0, 1);
		});
		expect(IllegalArgumentException.class, () -> {
			SkillDefinition.builder(id("test:bad_level"), 2).threshold(1, 0);
		});
		expect(IllegalArgumentException.class, () -> {
			SkillDefinition.builder(id("test:bad_level"), 2).thresholds(1);
		});
		expect(IllegalArgumentException.class, () -> {
			SkillDefinition.builder(id("test:missing"), 2).threshold(1, 5).build();
		});
		expect(IllegalArgumentException.class, () -> {
			SkillDefinition.builder(id("test:order"), 2).thresholds(5, 5).build();
		});
		expect(IllegalArgumentException.class, () -> {
			SkillDefinition.builder(id("test:order"), 2).thresholds(6, 5).build();
		});
		expect(IllegalArgumentException.class, () -> {
			SkillDefinition.builder(id("test:bad_modifier"), 1).thresholds(1)
					.modifiers(1, new ModifierEntry("test:attack", ModifierStage.FLAT, Double.NaN, 0)).build();
		});
		expect(IllegalArgumentException.class, () -> {
			SkillDefinition.builder(id("test:bad_attr"), 1).thresholds(1)
					.attribute(1, TEST_ATTRIBUTE, AttributeModifier.Operation.ADDITION, Double.POSITIVE_INFINITY);
		});
		expect(IllegalArgumentException.class, () -> {
			SkillDefinition.builder(id("test:bad_limit"), 1).thresholds(1)
					.stateLimit(1, STATE_VALUE, ModifierOperation.FIXED, Double.NaN);
		});
		expect(IllegalArgumentException.class, () -> {
			SkillDefinition.builder(id("test:bad_config"), 1).thresholds(1).cooldownTicks(-1).build();
		});
		expect(IllegalArgumentException.class, () -> {
			SkillDefinition.builder(id("test:bad_config"), 1).thresholds(1).maxStacks(0).build();
		});
	}

	private static void testDeterministicIds() {
		ResourceLocation a = id("test:uuid_a");
		ResourceLocation b = id("test:uuid_b");
		UUID first = SkillUuids.attribute(a, 0);
		UUID repeat = SkillUuids.attribute(a, 0);
		UUID index = SkillUuids.attribute(a, 1);
		UUID other = SkillUuids.attribute(b, 0);
		check(first.equals(repeat), "same attribute uuid");
		check(!first.equals(index), "index changes uuid");
		check(!first.equals(other), "skill changes uuid");
		check(SkillUuids.attributeName(a, 0).equals("motion_value:skill/test/uuid_a/0"), "attribute name format");
		ResourceLocation source = SkillUuids.stateLimitSource(a, 2);
		check(source.toString().equals("motion_value:skill/test/uuid_a/state/2"), "state source format");
		check(SkillUuids.isStateLimitSource(source), "state source detected");
		check(!SkillUuids.isStateLimitSource(ResourceLocation.parse("other:skill/test/uuid_a/state/2")),
				"foreign namespace source");
		check(!SkillUuids.isStateLimitSource(ResourceLocation.parse("motion_value:other/test")), "ordinary source");
		check(!SkillUuids.isStateLimitSource(null), "null source");
		expect(IllegalArgumentException.class, () -> {
			SkillUuids.attribute(a, -1);
		});
		expect(IllegalArgumentException.class, () -> {
			SkillUuids.stateLimitSource(a, -1);
		});
		SkillAttributeModifier one = new SkillAttributeModifier(a, 0, TEST_ATTRIBUTE,
				AttributeModifier.Operation.ADDITION, 1.0D);
		SkillAttributeModifier two = new SkillAttributeModifier(a, 0, TEST_ATTRIBUTE,
				AttributeModifier.Operation.ADDITION, 1.0D);
		check(one.getUuid().equals(two.getUuid()) && one.getName().equals(two.getName()), "modifier uuid stable");
		SkillStateLimitModifier limitOne = new SkillStateLimitModifier(a, 0, STATE_VALUE,
				ModifierOperation.FIXED, 1.0D, 0);
		SkillStateLimitModifier limitTwo = new SkillStateLimitModifier(a, 0, STATE_VALUE,
				ModifierOperation.FIXED, 1.0D, 0);
		check(limitOne.getSourceId().equals(limitTwo.getSourceId()), "state source stable");
	}

	private static void testRegistryAndReload() {
		ResourceLocation codeId = id("test:registry_code");
		SkillDefinition code = SkillDefinition.builder(codeId, 2)
				.thresholds(3, 6)
				.modifiers(1, new ModifierEntry("test:attack", ModifierStage.FLAT, 2.0D, 0))
				.build();
		SkillRegistry.register(code);
		check(SkillRegistry.getDefinition(codeId) == code, "registered definition");
		expect(IllegalArgumentException.class, () -> {
			SkillRegistry.register(code);
		});
		List<SkillDefinition> definitions = SkillRegistry.getDefinitions();
		check(definitions.contains(code), "definition list");
		boolean sorted = true;
		for (int index = 1; index < definitions.size(); index++) {
			if (definitions.get(index - 1).getId().toString().compareTo(definitions.get(index).getId().toString()) >= 0) {
				sorted = false;
			}
		}
		check(sorted, "definitions sorted by id");

		List<String> errors = new ArrayList<>();
		String overrideJson = "{\"thresholds\":[4,8],\"modifiers\":{\"1\":[{\"stat\":\"test:attack\",\"stage\":\"PERCENT\",\"value\":0.2,\"priority\":3}],\"2\":[{\"stat\":\"test:crit\",\"stage\":\"FINAL_MULTIPLIER\",\"value\":1.5}]},\"state_limits\":{\"2\":[{\"value\":\"somatics_core:test_stamina\",\"operation\":\"FIXED\",\"amount\":25.0,\"priority\":2}]},\"cooldown\":30,\"internal_cooldown\":5,\"duration\":60,\"max_stacks\":2}";
		Map<ResourceLocation, JsonElement> pack = new LinkedHashMap<>();
		pack.put(codeId, JsonParser.parseString(overrideJson));
		SkillRegistry.reload(pack, errors::add);
		check(errors.isEmpty(), "valid pack override: " + errors);
		SkillDefinition overridden = SkillRegistry.getDefinition(codeId);
		check(overridden != code && overridden.getMaxLevel() == 2, "override replaces code");
		check(overridden.getThresholds().equals(List.of(4, 8)), "json thresholds");
		ModifierEntry percent = overridden.getModifiers(1).get(0);
		check(percent.getStage() == ModifierStage.PERCENT && percent.getValue() == 0.2D && percent.getPriority() == 3,
				"json modifier");
		SkillStateLimitModifier limit = overridden.getStateLimitModifiers(2).get(0);
		check(limit.getValueId().equals(STATE_VALUE) && limit.getOperation() == ModifierOperation.FIXED
				&& limit.getValue() == 25.0D && limit.getPriority() == 2, "json state limit");
		check(limit.getSourceId().equals(SkillUuids.stateLimitSource(codeId, 0)), "json deterministic source");
		check(overridden.getCooldownTicks() == 30 && overridden.getInternalCooldownTicks() == 5
				&& overridden.getDurationTicks() == 60 && overridden.getMaxStacks() == 2, "json config");

		errors.clear();
		Map<ResourceLocation, JsonElement> invalid = new LinkedHashMap<>();
		invalid.put(codeId, JsonParser.parseString("{\"thresholds\":[5,4]}"));
		SkillRegistry.reload(invalid, errors::add);
		check(errors.size() == 1 && errors.get(0).contains(codeId.toString()), "invalid override reported");
		check(SkillRegistry.getDefinition(codeId) == code, "invalid override falls back to code");

		errors.clear();
		ResourceLocation unknown = id("test:pack_only");
		Map<ResourceLocation, JsonElement> packOnly = new LinkedHashMap<>();
		packOnly.put(unknown, JsonParser.parseString("{\"thresholds\":[2],\"rules\":{}}"));
		SkillRegistry.reload(packOnly, errors::add);
		check(errors.isEmpty(), "pack only definition");
		check(SkillRegistry.getDefinition(unknown) != null, "pack only registered");
		check(SkillRegistry.getDefinition(unknown).getRules(1).isEmpty(), "empty rules");
		SkillRegistry.reload(Map.of(), errors::add);
		check(SkillRegistry.getDefinition(unknown) == null, "empty reload drops pack only");
		check(SkillRegistry.getDefinition(codeId) == code, "empty reload restores code");

		errors.clear();
		Map<ResourceLocation, JsonElement> badField = new LinkedHashMap<>();
		badField.put(unknown, JsonParser.parseString("{\"thresholds\":[1],\"unknown\":true}"));
		SkillRegistry.reload(badField, errors::add);
		check(errors.size() == 1 && errors.get(0).contains("Unknown field"), "unknown json field rejected");
		check(SkillRegistry.getDefinition(unknown) == null, "rejected entry skipped");

		errors.clear();
		ResourceLocation triggerId = id("test:skill_trigger");
		TriggerRegistry.register(triggerId);
		ResourceLocation effectId = id("test:skill_effect");
		EffectRegistry.register(effectId, new Consumer<dev.celestiacraft.motion_value.api.event.RuleEvent>() {
			@Override
			public void accept(dev.celestiacraft.motion_value.api.event.RuleEvent event) {
				check(event != null, "rule event available");
			}
		});
		ResourceLocation rulesId = id("test:pack_rules");
		String rulesJson = "{\"thresholds\":[1],\"rules\":{\"1\":[{\"trigger\":\"test:skill_trigger\",\"priority\":5,\"when\":{\"type\":\"charge\",\"op\":\"GE\",\"value\":2},\"effects\":[{\"id\":\"test:skill_effect\"}]}]}}";
		Map<ResourceLocation, JsonElement> rulesPack = new LinkedHashMap<>();
		rulesPack.put(rulesId, JsonParser.parseString(rulesJson));
		SkillRegistry.reload(rulesPack, errors::add);
		check(errors.isEmpty(), "rules json parsed");
		SkillDefinition rulesDefinition = SkillRegistry.getDefinition(rulesId);
		check(rulesDefinition != null && rulesDefinition.getRules(1).size() == 1, "rule count");
		Rule rule = rulesDefinition.getRules(1).get(0);
		check(rule.getTrigger().equals(triggerId) && rule.getPriority() == 5, "rule fields");
		errors.clear();
		ResourceLocation badRulesId = id("test:pack_bad_rules");
		Map<ResourceLocation, JsonElement> badRules = new LinkedHashMap<>();
		badRules.put(badRulesId, JsonParser.parseString("{\"thresholds\":[1],\"rules\":{\"1\":[{\"trigger\":\"test:unknown_trigger\",\"effects\":[{\"id\":\"test:skill_effect\"}]}]}}"));
		SkillRegistry.reload(badRules, errors::add);
		check(errors.size() == 1, "unknown trigger rejected");
		check(SkillRegistry.getDefinition(badRulesId) == null, "bad rules skipped");
		errors.clear();
		SkillRegistry.reload(Map.of(), errors::add);

		SharedConstants.tryDetectVersion();
		try {
			Bootstrap.bootStrap();
		} catch (RuntimeException | LinkageError ignored) {
			// 独立测试只依赖原版注册表完成物品构造
		}
		Item itemA = Items.STICK;
		Item itemB = Items.APPLE;
		EquipmentSkillProvider provider = new EquipmentSkillProvider() {
			@Override
			public List<SkillPoint> getSkillPoints(Player player, ItemStack stack, SkillEquipmentSource source) {
				return List.of(new SkillPoint(codeId, 1));
			}
		};
		SkillRegistry.registerProvider(itemA, provider);
		check(SkillRegistry.getProvider(itemA) == provider, "provider registered");
		check(SkillRegistry.getProvider(itemB) == null, "unregistered provider null");
		expect(IllegalArgumentException.class, () -> {
			SkillRegistry.registerProvider(itemA, provider);
		});
		ResourceLocation extraId = id("test:extra_source");
		ExtraSkillSource extra = new ExtraSkillSource() {
			@Override
			public List<ItemStack> getStacks(Player player) {
				return List.of();
			}
		};
		SkillRegistry.registerExtraSource(extraId, extra);
		check(SkillRegistry.getExtraSources().get(extraId) == extra, "extra source registered");
		expect(IllegalArgumentException.class, () -> {
			SkillRegistry.registerExtraSource(extraId, extra);
		});
	}

	private static void testRuntime() {
		ResourceLocation skillA = id("test:runtime_a");
		ResourceLocation skillB = id("test:runtime_b");
		SkillDefinition a = SkillDefinition.builder(skillA, 3)
				.thresholds(5, 10, 20)
				.modifiers(1, new ModifierEntry("test:attack", ModifierStage.FLAT, 5.0D, 0),
						new ModifierEntry("test:attack", ModifierStage.PERCENT, 0.1D, 0))
				.modifiers(2, new ModifierEntry("test:attack", ModifierStage.FLAT, 8.0D, 0))
				.attribute(1, TEST_ATTRIBUTE, AttributeModifier.Operation.ADDITION, 2.0D)
				.attribute(2, TEST_ATTRIBUTE, AttributeModifier.Operation.ADDITION, 4.0D)
				.stateLimit(1, STATE_VALUE, ModifierOperation.FIXED, 10.0D)
				.stateLimit(2, STATE_VALUE, ModifierOperation.FIXED, 20.0D)
				.build();
		SkillDefinition b = SkillDefinition.builder(skillB, 1)
				.thresholds(3)
				.modifiers(1, new ModifierEntry("test:attack", ModifierStage.FLAT, 1.0D, 0))
				.attribute(1, TEST_ATTRIBUTE, AttributeModifier.Operation.MULTIPLY_BASE, 0.5D)
				.stateLimit(1, STATE_VALUE, ModifierOperation.FIXED, 3.0D, 1)
				.build();
		List<SkillDefinition> definitions = List.of(a, b);
		SkillRuntime<String> runtime = new SkillRuntime<>();
		FakeEnvironment environment = new FakeEnvironment();
		UUID playerId = UUID.randomUUID();
		String player = "player";

		Map<ResourceLocation, Integer> points = new LinkedHashMap<>();
		points.put(skillA, 7);
		points.put(skillB, 3);
		points.put(id("test:runtime_unknown"), 99);
		runtime.refresh(player, playerId, points, definitions, environment);
		check(runtime.points(playerId, skillA) == 7 && runtime.points(playerId, skillB) == 3, "runtime points");
		check(runtime.points(playerId, id("test:runtime_unknown")) == 0, "unknown skill ignored");
		check(runtime.level(playerId, skillA) == 1 && runtime.level(playerId, skillB) == 1, "runtime levels");
		check(environment.attributes.size() == 2 && environment.stateLimits.size() == 2, "passive applied once");
		SkillAttributeModifier attrA = environment.attribute(SkillUuids.attribute(skillA, 0));
		SkillAttributeModifier attrB = environment.attribute(SkillUuids.attribute(skillB, 0));
		check(attrA != null && attrA.getAmount() == 2.0D, "skill a attribute");
		check(attrB != null && attrB.getAmount() == 0.5D
				&& attrB.getOperation() == AttributeModifier.Operation.MULTIPLY_BASE, "skill b attribute");
		SkillStateLimitModifier limitA = environment.stateLimit(SkillUuids.stateLimitSource(skillA, 0));
		SkillStateLimitModifier limitB = environment.stateLimit(SkillUuids.stateLimitSource(skillB, 0));
		check(limitA != null && limitA.getValue() == 10.0D, "skill a state limit");
		check(limitB != null && limitB.getValue() == 3.0D && limitB.getPriority() == 1, "skill b state limit");
		List<ModifierEntry> entries = runtime.entries(playerId);
		check(entries.size() == 3, "aggregated entries");
		ModifierSnapshot snapshot = runtime.modifiers(playerId);
		check(Math.abs(snapshot.evaluate("test:attack", 100.0D) - 116.6D) < 1.0E-9D, "modifier chain evaluation");
		check(Math.abs(ModifierApi.evaluate(entries, "test:attack", 100.0D, ModifierBounds.of(0.0D, 1000.0D))
				- 116.6D) < 1.0E-9D, "modifier api evaluation");

		environment.log.clear();
		runtime.refresh(player, playerId, points, definitions, environment);
		check(environment.attributes.size() == 2 && environment.stateLimits.size() == 2, "repeat refresh no duplicates");
		check(runtime.entries(playerId).size() == 3, "repeat refresh entries stable");
		check(Math.abs(runtime.modifiers(playerId).evaluate("test:attack", 100.0D) - 116.6D) < 1.0E-9D,
				"repeat refresh value stable");
		check(environment.log.isEmpty(), "unchanged refresh makes no environment changes");

		Map<ResourceLocation, Integer> sameLevel = new LinkedHashMap<>();
		sameLevel.put(skillA, 8);
		sameLevel.put(skillB, 3);
		runtime.refresh(player, playerId, sameLevel, definitions, environment);
		check(environment.log.isEmpty(), "same level refresh makes no environment changes");
		check(runtime.points(playerId, skillA) == 8 && runtime.level(playerId, skillA) == 1,
				"same level points update");

		environment.log.clear();
		Map<ResourceLocation, Integer> upgraded = new LinkedHashMap<>();
		upgraded.put(skillA, 12);
		upgraded.put(skillB, 3);
		runtime.refresh(player, playerId, upgraded, definitions, environment);
		check(runtime.level(playerId, skillA) == 2 && runtime.level(playerId, skillB) == 1, "upgraded level");
		check(environment.attributes.size() == 2 && environment.stateLimits.size() == 2, "upgrade no duplicates");
		check(environment.attribute(SkillUuids.attribute(skillA, 0)).getAmount() == 4.0D, "upgraded attribute amount");
		check(environment.stateLimit(SkillUuids.stateLimitSource(skillA, 0)).getValue() == 20.0D,
				"upgraded state limit");
		int removeIndex = environment.log.indexOf("removeAttr:" + SkillUuids.attribute(skillA, 0));
		int addIndex = environment.log.indexOf("addAttr:" + SkillUuids.attribute(skillA, 0));
		check(removeIndex >= 0 && addIndex > removeIndex, "remove old before apply new");
		String limitAddLog = "addState:" + SkillUuids.stateLimitSource(skillA, 0);
		String limitRemoveLog = "removeState:" + SkillUuids.stateLimitSource(skillA, 0);
		check(environment.log.contains(limitAddLog) && !environment.log.contains(limitRemoveLog),
				"state limit overwritten without removal");
		check(!environment.log.contains("addAttr:" + SkillUuids.attribute(skillB, 0))
				&& !environment.log.contains("removeAttr:" + SkillUuids.attribute(skillB, 0))
				&& !environment.log.contains("addState:" + SkillUuids.stateLimitSource(skillB, 0))
				&& !environment.log.contains("removeState:" + SkillUuids.stateLimitSource(skillB, 0)),
				"unchanged skill untouched during other upgrade");
		check(runtime.entries(playerId).size() == 2, "upgraded entries replace level one");
		check(Math.abs(runtime.modifiers(playerId).evaluate("test:attack", 100.0D) - 109.0D) < 1.0E-9D,
				"upgraded modifier value");

		Map<ResourceLocation, Integer> downgraded = new LinkedHashMap<>();
		downgraded.put(skillA, 3);
		downgraded.put(skillB, 3);
		runtime.refresh(player, playerId, downgraded, definitions, environment);
		check(runtime.points(playerId, skillA) == 3 && runtime.level(playerId, skillA) == 0,
				"points kept while level zero");
		check(runtime.level(playerId, skillB) == 1, "other skill remains");
		check(environment.attributes.size() == 1 && environment.stateLimits.size() == 1, "zero level passive removed");
		check(environment.attribute(SkillUuids.attribute(skillA, 0)) == null, "skill a attribute removed");
		check(environment.stateLimit(SkillUuids.stateLimitSource(skillA, 0)) == null, "skill a limit removed");
		check(runtime.entries(playerId).size() == 1, "zero level entries removed");

		runtime.refresh(player, playerId, Map.of(), definitions, environment);
		check(environment.attributes.isEmpty() && environment.stateLimits.isEmpty(), "empty points remove all");
		check(runtime.points(playerId, skillA) == 0 && runtime.level(playerId, skillB) == 0, "cache cleared");
		check(runtime.entries(playerId).isEmpty(), "entries empty after removal");

		runtime.refresh(player, playerId, points, definitions, environment);
		check(environment.attributes.size() == 2 && environment.stateLimits.size() == 2, "reapplied after refresh");
		runtime.clear(player, playerId, environment);
		check(environment.attributes.isEmpty() && environment.stateLimits.isEmpty(), "clear removes passives");
		check(runtime.points(playerId, skillA) == 0 && runtime.level(playerId, skillA) == 0, "clear drops cache");
		check(runtime.entries(playerId).isEmpty(), "clear entries");
		runtime.clear(player, playerId, environment);
		check(environment.attributes.isEmpty() && environment.stateLimits.isEmpty(), "repeat clear idempotent");

		runtime.refresh(player, playerId, points, definitions, environment);
		environment.log.clear();
		Map<ResourceLocation, Integer> partialPoints = new LinkedHashMap<>();
		partialPoints.put(skillA, 7);
		partialPoints.put(skillB, 3);
		runtime.refresh(player, playerId, partialPoints, List.of(a), environment);
		check(runtime.level(playerId, skillA) == 1 && runtime.level(playerId, skillB) == 0,
				"removed definition dropped from runtime");
		check(environment.attributes.size() == 1 && environment.stateLimits.size() == 1,
				"removed definition passives cleaned");
		check(environment.log.size() == 2
				&& environment.log.contains("removeAttr:" + SkillUuids.attribute(skillB, 0))
				&& environment.log.contains("removeState:" + SkillUuids.stateLimitSource(skillB, 0))
				&& !environment.log.contains("removeAttr:" + SkillUuids.attribute(skillA, 0))
				&& !environment.log.contains("removeState:" + SkillUuids.stateLimitSource(skillA, 0)),
				"only removed definition touched");
		runtime.clear(player, playerId, environment);

		Map<ResourceLocation, Integer> huge = new LinkedHashMap<>();
		huge.put(skillA, Integer.MAX_VALUE);
		runtime.refresh(player, playerId, huge, definitions, environment);
		check(runtime.level(playerId, skillA) == 3 && environment.attributes.isEmpty()
				&& environment.stateLimits.isEmpty(), "max level without extra passives");
		runtime.clear(player, playerId, environment);
	}

	private static void testSelector() {
		SkillTargetSelector self = SkillTargetSelector.self();
		SkillTargetSelector source = SkillTargetSelector.source();
		SkillTargetSelector target = SkillTargetSelector.target();
		SkillTargetSelector radius = SkillTargetSelector.radius(2.5D);
		SkillTargetSelector custom = SkillTargetSelector.radius(SkillTargetSelector.Anchor.SOURCE, 3.0D, false);
		check(self.getKind() == SkillTargetSelector.Kind.SELF
				&& self.getAnchor() == SkillTargetSelector.Anchor.CASTER, "self selector");
		check(source.getKind() == SkillTargetSelector.Kind.SOURCE
				&& source.getAnchor() == SkillTargetSelector.Anchor.SOURCE, "source selector");
		check(target.getKind() == SkillTargetSelector.Kind.TARGET
				&& target.getAnchor() == SkillTargetSelector.Anchor.TARGET, "target selector");
		check(radius.getKind() == SkillTargetSelector.Kind.RADIUS
				&& radius.getAnchor() == SkillTargetSelector.Anchor.CASTER
				&& radius.getRadius() == 2.5D && radius.isIncludeCenter(), "radius selector defaults");
		check(custom.getKind() == SkillTargetSelector.Kind.RADIUS
				&& custom.getAnchor() == SkillTargetSelector.Anchor.SOURCE
				&& custom.getRadius() == 3.0D && !custom.isIncludeCenter(), "custom radius selector");
		expect(IllegalArgumentException.class, () -> {
			SkillTargetSelector.radius(-1.0D);
		});
		expect(IllegalArgumentException.class, () -> {
			SkillTargetSelector.radius(Double.NaN);
		});
		expect(IllegalArgumentException.class, () -> {
			SkillTargetSelector.radius(Double.POSITIVE_INFINITY);
		});
		expect(NullPointerException.class, () -> {
			SkillTargetSelector.radius((SkillTargetSelector.Anchor) null, 1.0D);
		});
		RuleContext empty = new RuleContext(null, null, null, null, 0, RuleValues.EMPTY);
		AtomicInteger calls = new AtomicInteger();
		Predicate<net.minecraft.world.entity.LivingEntity> counter = (entity) -> {
			calls.incrementAndGet();
			return true;
		};
		check(self.select(empty, counter).isEmpty(), "self empty context");
		check(source.select(empty, counter).isEmpty(), "source empty context");
		check(target.select(empty, counter).isEmpty(), "target empty context");
		check(radius.select(empty, counter).isEmpty(), "radius empty context");
		check(calls.get() == 0, "predicate not called without candidate");
		expect(NullPointerException.class, () -> {
			self.select(null, counter);
		});
		expect(NullPointerException.class, () -> {
			self.select(empty, null);
		});
	}

	private static void testSources() {
		SkillEquipmentSource feet = SkillEquipmentSource.armor(0);
		SkillEquipmentSource head = SkillEquipmentSource.armor(3);
		check(feet.getKind() == SkillEquipmentSource.Kind.ARMOR && feet.getSlot() == 0
				&& feet.getId().toString().equals("motion_value:armor/feet"), "armor feet source");
		check(head.getId().toString().equals("motion_value:armor/head") && head.getSlot() == 3, "armor head source");
		expect(IllegalArgumentException.class, () -> {
			SkillEquipmentSource.armor(-1);
		});
		expect(IllegalArgumentException.class, () -> {
			SkillEquipmentSource.armor(4);
		});
		SkillEquipmentSource weapon = SkillEquipmentSource.curios("hunting_weapon", 0);
		SkillEquipmentSource decoration = SkillEquipmentSource.curios("motion_value:decoration_2", 1);
		SkillEquipmentSource foreign = SkillEquipmentSource.curios("othermod:ring", 2);
		check(weapon.getKind() == SkillEquipmentSource.Kind.CURIOS && weapon.getSlot() == 0
				&& weapon.getId().toString().equals("motion_value:hunting_weapon"), "curios normalized source");
		check(decoration.getId().toString().equals("motion_value:decoration_2") && decoration.getSlot() == 1,
				"curios namespaced source");
		check(foreign.getId().toString().equals("othermod:ring") && foreign.getSlot() == 2,
				"curios foreign source");
		expect(IllegalArgumentException.class, () -> {
			SkillEquipmentSource.curios("", 0);
		});
		expect(IllegalArgumentException.class, () -> {
			SkillEquipmentSource.curios("hunting_weapon", -1);
		});
		ResourceLocation extraId = id("test:main_hand");
		SkillEquipmentSource extra = SkillEquipmentSource.extra(extraId, 0);
		check(extra.getKind() == SkillEquipmentSource.Kind.EXTRA && extra.getId().equals(extraId)
				&& extra.getSlot() == 0, "extra source");
		check(extra.equals(SkillEquipmentSource.extra(extraId, 0)) && extra.hashCode() == SkillEquipmentSource.extra(extraId, 0).hashCode(),
				"source equality");
		check(!extra.equals(weapon), "source inequality");
	}

	private static ResourceLocation id(String value) {
		return ResourceLocation.parse(value);
	}

	private static void expect(Class<? extends Throwable> type, Runnable action) {
		try {
			action.run();
		} catch (Throwable error) {
			if (type.isInstance(error)) {
				checks++;
				return;
			}
			throw new AssertionError("Expected " + type.getSimpleName() + " but got " + error, error);
		}
		throw new AssertionError("Expected " + type.getSimpleName());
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

		private SkillAttributeModifier attribute(UUID uuid) {
			return attributes.get(uuid);
		}

		private SkillStateLimitModifier stateLimit(ResourceLocation sourceId) {
			return stateLimits.get(sourceId);
		}
	}
}