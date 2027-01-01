package dev.celestiacraft.motion_value.api.skill;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.modifier.ModifierStage;
import dev.celestiacraft.motion_value.api.move.MoveJson;
import dev.celestiacraft.motion_value.api.move.MoveRules;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.api.modifier.ModifierOperation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class SkillRegistry {
	private static final Object LOCK = new Object();
	private static final Map<ResourceLocation, SkillDefinition> CODE = new LinkedHashMap<>();
	private static final Map<ResourceLocation, SkillDefinition> PACK = new LinkedHashMap<>();
	private static final Map<Item, EquipmentSkillProvider> PROVIDERS = new ConcurrentHashMap<>();
	private static final Map<ResourceLocation, ExtraSkillSource> EXTRA_SOURCES = new LinkedHashMap<>();
	private static volatile Snapshot snapshot = new Snapshot(List.of(), Map.of());

	private SkillRegistry() {
	}

	// 注册代码默认技能定义，重复 id 拒绝
	public static void register(SkillDefinition definition) {
		Objects.requireNonNull(definition, "definition");
		synchronized (LOCK) {
			if (CODE.containsKey(definition.getId())) {
				throw new IllegalArgumentException("Duplicate skill definition: " + definition.getId());
			}
			CODE.put(definition.getId(), definition);
			publish();
		}
	}

	// 数据包技能覆盖代码定义，非法条目报错并回退代码定义
	public static void reload(Map<ResourceLocation, JsonElement> packSkills, Consumer<String> error) {
		Objects.requireNonNull(packSkills, "packSkills");
		Objects.requireNonNull(error, "error");
		List<ResourceLocation> ids = new ArrayList<>(packSkills.keySet());
		ids.sort((left, right) -> {
			return left.toString().compareTo(right.toString());
		});
		Map<ResourceLocation, SkillDefinition> loaded = new LinkedHashMap<>();
		for (ResourceLocation id : ids) {
			try {
				JsonObject data = MoveJson.object(packSkills.get(id), "skill");
				loaded.put(id, parse(id, data));
			} catch (RuntimeException exception) {
				error.accept("skill " + id + ": " + exception.getMessage());
			}
		}
		synchronized (LOCK) {
			PACK.clear();
			PACK.putAll(loaded);
			publish();
		}
	}

	// 解析数据包技能 JSON 并构造不可变定义
	static SkillDefinition parse(ResourceLocation id, JsonObject data) {
		SkillTriggers.ensureRegistered();
		MoveJson.fields(data, "thresholds", "modifiers", "attributes", "state_limits", "rules", "cooldown",
				"internal_cooldown", "duration", "max_stacks");
		JsonArray thresholdArray = MoveJson.array(data, "thresholds");
		if (thresholdArray.isEmpty()) {
			throw new IllegalArgumentException("Skill thresholds are required");
		}
		int maxLevel = thresholdArray.size();
		SkillDefinition.Builder builder = SkillDefinition.builder(id, maxLevel);
		for (int index = 0; index < thresholdArray.size(); index++) {
			JsonElement value = thresholdArray.get(index);
			if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
				throw new IllegalArgumentException("Expected threshold number");
			}
			int points = MoveJson.integer(value, "thresholds");
			builder.threshold(index + 1, points);
		}
		parseModifiers(builder, data, maxLevel);
		parseAttributes(builder, data, maxLevel);
		parseStateLimits(builder, data, maxLevel);
		parseRules(builder, data, maxLevel);
		builder.cooldownTicks(MoveJson.ticks(data, "cooldown", 0));
		builder.internalCooldownTicks(MoveJson.ticks(data, "internal_cooldown", 0));
		builder.durationTicks(MoveJson.ticks(data, "duration", 0));
		int maxStacks = data.has("max_stacks") ? MoveJson.integer(data, "max_stacks") : 1;
		builder.maxStacks(maxStacks);
		return builder.build();
	}

	private static void parseModifiers(SkillDefinition.Builder builder, JsonObject data, int maxLevel) {
		JsonObject levels = MoveJson.optionalObject(data, "modifiers");
		for (String key : levels.keySet()) {
			int level = parseLevel(key, maxLevel);
			JsonElement value = levels.get(key);
			if (!value.isJsonArray()) {
				throw new IllegalArgumentException("Expected modifier array for level " + key);
			}
			for (JsonElement element : value.getAsJsonArray()) {
				JsonObject modifier = MoveJson.object(element, "modifier");
				MoveJson.fields(modifier, "stat", "stage", "value", "priority");
				String stat = MoveJson.string(modifier.get("stat"), "stat");
				ModifierStage stage = ModifierStage.valueOf(
						MoveJson.string(modifier.get("stage"), "stage").toUpperCase(Locale.ROOT));
				double amount = MoveJson.number(modifier.get("value"), "value");
				int priority = modifier.has("priority") ? MoveJson.integer(modifier, "priority") : 0;
				builder.modifiers(level, new ModifierEntry(stat, stage, amount, priority));
			}
		}
	}

	private static void parseAttributes(SkillDefinition.Builder builder, JsonObject data, int maxLevel) {
		JsonObject levels = MoveJson.optionalObject(data, "attributes");
		for (String key : levels.keySet()) {
			int level = parseLevel(key, maxLevel);
			JsonElement value = levels.get(key);
			if (!value.isJsonArray()) {
				throw new IllegalArgumentException("Expected attribute array for level " + key);
			}
			for (JsonElement element : value.getAsJsonArray()) {
				JsonObject modifier = MoveJson.object(element, "attribute");
				MoveJson.fields(modifier, "attribute", "operation", "amount");
				ResourceLocation attributeId = MoveJson.id(modifier, "attribute");
				Attribute attribute = ForgeRegistries.ATTRIBUTES.getValue(attributeId);
				if (attribute == null) {
					throw new IllegalArgumentException("Unknown attribute: " + attributeId);
				}
				AttributeModifier.Operation operation = AttributeModifier.Operation.valueOf(
						MoveJson.string(modifier.get("operation"), "operation").toUpperCase(Locale.ROOT));
				double amount = MoveJson.number(modifier.get("amount"), "amount");
				builder.attribute(level, attribute, operation, amount);
			}
		}
	}

	private static void parseStateLimits(SkillDefinition.Builder builder, JsonObject data, int maxLevel) {
		JsonObject levels = MoveJson.optionalObject(data, "state_limits");
		for (String key : levels.keySet()) {
			int level = parseLevel(key, maxLevel);
			JsonElement value = levels.get(key);
			if (!value.isJsonArray()) {
				throw new IllegalArgumentException("Expected state limit array for level " + key);
			}
			for (JsonElement element : value.getAsJsonArray()) {
				JsonObject modifier = MoveJson.object(element, "state_limit");
				MoveJson.fields(modifier, "value", "operation", "amount", "priority");
				ResourceLocation valueId = MoveJson.id(modifier, "value");
				ModifierOperation operation = ModifierOperation.valueOf(
						MoveJson.string(modifier.get("operation"), "operation").toUpperCase(Locale.ROOT));
				double amount = MoveJson.number(modifier.get("amount"), "amount");
				int priority = modifier.has("priority") ? MoveJson.integer(modifier, "priority") : 0;
				builder.stateLimit(level, valueId, operation, amount, priority);
			}
		}
	}

	private static void parseRules(SkillDefinition.Builder builder, JsonObject data, int maxLevel) {
		JsonObject levels = MoveJson.optionalObject(data, "rules");
		for (String key : levels.keySet()) {
			int level = parseLevel(key, maxLevel);
			JsonElement value = levels.get(key);
			if (!value.isJsonArray()) {
				throw new IllegalArgumentException("Expected rule array for level " + key);
			}
			builder.rules(level, MoveRules.readSkillRules(value.getAsJsonArray()));
		}
	}

	private static int parseLevel(String key, int maxLevel) {
		int level;
		try {
			level = Integer.parseInt(key);
		} catch (NumberFormatException exception) {
			throw new IllegalArgumentException("Invalid skill level: " + key, exception);
		}
		if (level < 1 || level > maxLevel) {
			throw new IllegalArgumentException("Skill level out of range: " + level);
		}
		return level;
	}

	private static void publish() {
		Map<ResourceLocation, SkillDefinition> merged = new LinkedHashMap<>(CODE);
		merged.putAll(PACK);
		List<SkillDefinition> ordered = new ArrayList<>(merged.values());
		ordered.sort((left, right) -> {
			return left.getId().toString().compareTo(right.getId().toString());
		});
		Map<ResourceLocation, SkillDefinition> byId = new LinkedHashMap<>();
		for (SkillDefinition definition : ordered) {
			byId.put(definition.getId(), definition);
		}
		snapshot = new Snapshot(List.copyOf(ordered), Collections.unmodifiableMap(byId));
	}

	@Nullable
	public static SkillDefinition getDefinition(ResourceLocation id) {
		if (id == null) {
			return null;
		}
		return snapshot.byId.get(id);
	}

	public static List<SkillDefinition> getDefinitions() {
		return snapshot.definitions;
	}

	// 按物品注册装备技能来源，重复物品拒绝
	public static void registerProvider(Item item, EquipmentSkillProvider provider) {
		Objects.requireNonNull(item, "item");
		Objects.requireNonNull(provider, "provider");
		EquipmentSkillProvider existing = PROVIDERS.putIfAbsent(item, provider);
		if (existing != null) {
			throw new IllegalArgumentException("Duplicate skill provider for item");
		}
	}

	@Nullable
	public static EquipmentSkillProvider getProvider(Item item) {
		if (item == null) {
			return null;
		}
		return PROVIDERS.get(item);
	}

	// 注册额外装备来源，调用方需自行避免重复计入
	public static void registerExtraSource(ResourceLocation id, ExtraSkillSource source) {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(source, "source");
		synchronized (EXTRA_SOURCES) {
			if (EXTRA_SOURCES.containsKey(id)) {
				throw new IllegalArgumentException("Duplicate extra skill source: " + id);
			}
			EXTRA_SOURCES.put(id, source);
		}
	}

	public static Map<ResourceLocation, ExtraSkillSource> getExtraSources() {
		synchronized (EXTRA_SOURCES) {
			return Collections.unmodifiableMap(new LinkedHashMap<>(EXTRA_SOURCES));
		}
	}

	private static class Snapshot {
		private final List<SkillDefinition> definitions;
		private final Map<ResourceLocation, SkillDefinition> byId;

		private Snapshot(List<SkillDefinition> definitions, Map<ResourceLocation, SkillDefinition> byId) {
			this.definitions = definitions;
			this.byId = byId;
		}
	}
}