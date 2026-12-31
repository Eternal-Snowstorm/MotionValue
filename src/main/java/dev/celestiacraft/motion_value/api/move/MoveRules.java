package dev.celestiacraft.motion_value.api.move;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.api.rule.Condition;
import dev.celestiacraft.motion_value.api.rule.ConditionRegistry;
import dev.celestiacraft.motion_value.api.rule.EffectRegistry;
import dev.celestiacraft.motion_value.api.rule.Rule;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MoveRules {
	private final Set<ResourceLocation> modes;
	private final Set<ResourceLocation> enhancements;

	MoveRules(AttackerDefinition owner) {
		this(owner.getModes(), owner.getEnhancements());
	}

	private MoveRules(Set<ResourceLocation> modes, Set<ResourceLocation> enhancements) {
		this.modes = modes;
		this.enhancements = enhancements;
	}

	// 装备技能没有固定攻击者，其条件在触发时读取当前武器
	public static List<Rule> readSkillRules(JsonArray rules) {
		return new MoveRules(null, null).read(rules);
	}

	static ResourceLocation requireMember(ResourceLocation id, Set<ResourceLocation> allowed) {
		if (allowed != null && !allowed.contains(id)) {
			throw new IllegalArgumentException("Not declared by attacker: " + id);
		}
		return id;
	}

	// 数据仅描述条件树，求值和短路行为沿用共用规则
	Condition condition(JsonElement value) {
		JsonObject node = MoveJson.object(value, "condition");
		String type = MoveJson.string(node.get("type"), "type");
		switch (type) {
			case "all":
			case "any":
				MoveJson.fields(node, "type", "children");
				List<Condition> children = new ArrayList<>();
				for (JsonElement child : MoveJson.array(node, "children")) {
					children.add(condition(child));
				}
				if (children.isEmpty()) {
					throw new IllegalArgumentException("Empty condition group");
				}
				return type.equals("all") ? Condition.all(children) : Condition.any(children);
			case "not":
				MoveJson.fields(node, "type", "child");
				return condition(node.get("child")).not();
			case "mode":
				MoveJson.fields(node, "type", "id");
				return Condition.mode(requireMember(MoveJson.id(node, "id"), modes));
			case "chance":
				MoveJson.fields(node, "type", "value");
				return Condition.chance(MoveJson.number(node.get("value"), "value"));
			case "custom":
				MoveJson.fields(node, "type", "id", "args");
				return ConditionRegistry.bind(MoveJson.id(node, "id"), MoveJson.optionalObject(node, "args"));
			default:
				return comparison(type, node);
		}
	}

	private Condition comparison(String type, JsonObject node) {
		MoveJson.fields(node, "type", "id", "op", "value");
		Condition.Comparison op = Condition.Comparison.valueOf(MoveJson.string(node.get("op"), "op").toUpperCase(Locale.ROOT));
		switch (type) {
			case "resource":
				return Condition.resource(MoveJson.id(node, "id"), op, MoveJson.number(node.get("value"), "value"));
			case "enhancement":
				ResourceLocation id = requireMember(MoveJson.id(node, "id"), enhancements);
				return Condition.enhancement(id, op, MoveJson.integer(node, "value"));
			case "charge":
				return Condition.charge(op, MoveJson.integer(node, "value"));
			case "cooldown":
				return Condition.cooldown(MoveJson.id(node, "id"), op, MoveJson.integer(node, "value"));
			default:
				throw new IllegalArgumentException("Unknown condition: " + type);
		}
	}

	List<Rule> read(JsonObject data) {
		return read(MoveJson.array(data, "rules"));
	}

	private List<Rule> read(JsonArray entries) {
		List<Rule> rules = new ArrayList<>();
		for (JsonElement value : entries) {
			JsonObject rule = MoveJson.object(value, "rule");
			MoveJson.fields(rule, "trigger", "priority", "when", "effects");
			List<EffectRegistry.Effect> effects = new ArrayList<>();
			for (JsonElement entry : MoveJson.array(rule, "effects")) {
				JsonObject effect = MoveJson.object(entry, "effect");
				MoveJson.fields(effect, "id", "args");
				effects.add(EffectRegistry.bind(MoveJson.id(effect, "id"), MoveJson.optionalObject(effect, "args")));
			}
			int priority = rule.has("priority") ? MoveJson.integer(rule, "priority") : 0;
			Condition when = rule.has("when") ? condition(rule.get("when")) : Condition.ALWAYS;
			rules.add(new Rule(MoveJson.id(rule, "trigger"), priority, when, effects));
		}
		return List.copyOf(rules);
	}
}