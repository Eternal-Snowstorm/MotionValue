package dev.celestiacraft.motion_value.api.move;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.api.rule.Condition;
import dev.celestiacraft.motion_value.api.rule.Rule;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import dev.celestiacraft.motion_value.api.rule.TriggerRegistry;
import lombok.Getter;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

public class MoveDefinition {
	@Getter
	private final ResourceLocation id;
	@Getter
	private final AttackerDefinition attacker;
	@Getter
	private final ResourceLocation type;
	@Getter
	private final @Nullable ResourceLocation mode;
	@Getter
	private final @Nullable ResourceLocation targetMode;
	@Getter
	private final Set<ResourceLocation> enhancements;
	@Getter
	private final Map<ResourceLocation, Double> costs;
	@Getter
	private final int cooldown;
	@Getter
	private final MoveAction action;
	@Getter
	private final List<HitSegment> segments;
	@Getter
	private final TriggerRegistry triggers;
	@Getter
	private final Map<String, ResourceLocation> presentation;
	@Getter
	private final double cameraStrength;
	@Getter
	private final Set<ResourceLocation> cameraTags;
	private final JsonObject extension;
	private final List<Variant> variants;
	private final List<ResourceLocation> branchTargets;

	// 重载时编译全部分支，执行时只选择已校验的定义
	MoveDefinition(ResourceLocation id, AttackerDefinition attacker, JsonObject data) {
		MoveJson.fields(data, "attacker", "type", "mode", "target_mode", "enhancements", "costs", "cooldown",
				"action", "segments", "rules", "presentation", "extension", "variants", "camera_strength",
				"camera_tags");
		this.id = id;
		this.attacker = attacker;
		type = MoveJson.id(data, "type");
		mode = mode(data, "mode");
		targetMode = mode(data, "target_mode");
		enhancements = MoveJson.ids(data, "enhancements");
		for (ResourceLocation required : enhancements) {
			MoveRules.requireMember(required, attacker.getEnhancements());
		}
		costs = MoveJson.amounts(data, "costs");
		cooldown = MoveJson.ticks(data, "cooldown", 0);
		MoveRules parser = new MoveRules(attacker);
		action = new MoveAction(MoveJson.object(data.get("action"), "action"), parser);
		List<Rule> rules = parser.read(data);
		triggers = new TriggerRegistry(rules);
		List<HitSegment> hits = new ArrayList<>();
		for (JsonElement value : MoveJson.array(data, "segments")) {
			hits.add(new HitSegment(MoveJson.object(value, "segment"), action.getDuration(), parser, rules));
		}
		segments = List.copyOf(hits);
		presentation = presentation(MoveJson.optionalObject(data, "presentation"));
		cameraStrength = data.has("camera_strength")
				? MoveJson.number(data.get("camera_strength"), "camera_strength") : 1.0D;
		cameraTags = MoveJson.ids(data, "camera_tags");
		extension = MoveJson.optionalObject(data, "extension").deepCopy();
		Set<ResourceLocation> targets = new TreeSet<>();
		for (MoveAction.Branch branch : action.getBranches()) {
			targets.add(branch.getMove());
		}
		List<Variant> compiled = new ArrayList<>();
		for (JsonElement value : MoveJson.array(data, "variants")) {
			JsonObject variant = MoveJson.object(value, "variant");
			MoveJson.fields(variant, "when", "override");
			Condition condition = parser.condition(variant.get("when"));
			JsonObject changes = MoveJson.object(variant.get("override"), "override");
			MoveJson.fields(changes, "costs", "cooldown", "action", "segments", "target_mode", "presentation",
					"extension", "camera_strength", "camera_tags");
			JsonObject merged = new JsonObject();
			for (String field : data.keySet()) {
				if (!field.equals("variants")) {
					merged.add(field, data.get(field).deepCopy());
				}
			}
			merge(merged, changes);
			MoveDefinition definition = new MoveDefinition(id, attacker, merged);
			compiled.add(new Variant(condition, definition));
			targets.addAll(definition.branchTargets);
		}
		variants = List.copyOf(compiled);
		branchTargets = List.copyOf(targets);
	}

	// 对象逐字段合并，数组整体替换，不把前一个变体带入下一个
	private static void merge(JsonObject result, JsonObject changes) {
		for (String key : changes.keySet()) {
			JsonElement value = changes.get(key);
			if (result.has(key) && result.get(key).isJsonObject() && value.isJsonObject()) {
				merge(result.getAsJsonObject(key), value.getAsJsonObject());
			} else {
				result.add(key, value.deepCopy());
			}
		}
	}

	@Nullable
	private ResourceLocation mode(JsonObject data, String name) {
		if (!data.has(name)) {
			return null;
		}
		return MoveRules.requireMember(MoveJson.id(data, name), attacker.getModes());
	}

	private static Map<String, ResourceLocation> presentation(JsonObject data) {
		Map<String, ResourceLocation> ids = new HashMap<>();
		for (String key : data.keySet()) {
			ids.put(key, MoveJson.id(data, key));
		}
		return Map.copyOf(ids);
	}

	public MoveDefinition select(RuleContext context) {
		return firstMatch((condition) -> {
			return condition.test(context);
		});
	}

	MoveDefinition firstMatch(Predicate<Condition> matches) {
		for (Variant variant : variants) {
			if (matches.test(variant.condition)) {
				return variant.definition;
			}
		}
		return this;
	}

	List<ResourceLocation> branchTargets() {
		return branchTargets;
	}

	public JsonObject getExtension() {
		return extension.deepCopy();
	}

	private static class Variant {
		private final Condition condition;
		private final MoveDefinition definition;

		private Variant(Condition condition, MoveDefinition definition) {
			this.condition = condition;
			this.definition = definition;
		}
	}
}