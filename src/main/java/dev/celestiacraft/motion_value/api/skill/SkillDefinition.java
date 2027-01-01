package dev.celestiacraft.motion_value.api.skill;

import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.rule.Rule;
import dev.celestiacraft.motion_value.api.rule.TriggerRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import top.matcha.somatics.api.modifier.ModifierOperation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class SkillDefinition {
	private final ResourceLocation id;
	private final int maxLevel;
	private final List<Integer> thresholds;
	private final Map<Integer, List<ModifierEntry>> modifiersByLevel;
	private final Map<Integer, List<SkillAttributeModifier>> attributesByLevel;
	private final Map<Integer, List<SkillStateLimitModifier>> stateLimitsByLevel;
	private final Map<Integer, List<Rule>> rulesByLevel;
	private final int cooldownTicks;
	private final int internalCooldownTicks;
	private final int durationTicks;
	private final int maxStacks;

	private SkillDefinition(Builder builder) {
		this.id = builder.id;
		this.maxLevel = builder.maxLevel;
		List<Integer> thresholdCopy = new ArrayList<>();
		int previous = 0;
		for (int level = 1; level <= maxLevel; level++) {
			int points = builder.thresholds[level - 1];
			if (points <= 0 || points <= previous) {
				throw new IllegalArgumentException("Skill thresholds must be positive and strictly increasing");
			}
			previous = points;
			thresholdCopy.add(points);
		}
		this.thresholds = List.copyOf(thresholdCopy);
		this.modifiersByLevel = copyModifiers(builder.modifiersByLevel, maxLevel);
		this.attributesByLevel = copyValues(builder.attributesByLevel, maxLevel);
		this.stateLimitsByLevel = copyValues(builder.stateLimitsByLevel, maxLevel);
		this.rulesByLevel = copyRules(builder.rulesByLevel, maxLevel);
		if (builder.cooldownTicks < 0 || builder.internalCooldownTicks < 0 || builder.durationTicks < 0) {
			throw new IllegalArgumentException("Skill cooldown and duration must be non-negative");
		}
		if (builder.maxStacks < 1) {
			throw new IllegalArgumentException("Skill maxStacks must be positive");
		}
		this.cooldownTicks = builder.cooldownTicks;
		this.internalCooldownTicks = builder.internalCooldownTicks;
		this.durationTicks = builder.durationTicks;
		this.maxStacks = builder.maxStacks;
	}

	public static Builder builder(ResourceLocation id, int maxLevel) {
		return new Builder(id, maxLevel);
	}

	public ResourceLocation getId() {
		return id;
	}

	public int getMaxLevel() {
		return maxLevel;
	}

	public List<Integer> getThresholds() {
		return thresholds;
	}

	// 读取指定等级的技能点阈值
	public int getThreshold(int level) {
		requireActiveLevel(level);
		return thresholds.get(level - 1);
	}

	// 按累计点数换算当前有效等级，超出上限时截断
	public int levelFor(int points) {
		if (points < 0) {
			throw new IllegalArgumentException("Skill points must be non-negative");
		}
		int level = 0;
		for (int index = 0; index < thresholds.size(); index++) {
			if (points < thresholds.get(index)) {
				break;
			}
			level = index + 1;
		}
		return level;
	}

	public List<ModifierEntry> getModifiers(int level) {
		return levelValues(modifiersByLevel, level);
	}

	public List<SkillAttributeModifier> getAttributeModifiers(int level) {
		return levelValues(attributesByLevel, level);
	}

	public List<SkillStateLimitModifier> getStateLimitModifiers(int level) {
		return levelValues(stateLimitsByLevel, level);
	}

	public List<Rule> getRules(int level) {
		return levelValues(rulesByLevel, level);
	}

	public int getCooldownTicks() {
		return cooldownTicks;
	}

	public int getInternalCooldownTicks() {
		return internalCooldownTicks;
	}

	public int getDurationTicks() {
		return durationTicks;
	}

	public int getMaxStacks() {
		return maxStacks;
	}

	private void requireActiveLevel(int level) {
		if (level < 1 || level > maxLevel) {
			throw new IllegalArgumentException("Skill level out of range: " + level);
		}
	}

	private <T> List<T> levelValues(Map<Integer, List<T>> values, int level) {
		if (level < 0 || level > maxLevel) {
			throw new IllegalArgumentException("Skill level out of range: " + level);
		}
		if (level == 0) {
			return List.of();
		}
		return values.getOrDefault(level, List.of());
	}

	private static Map<Integer, List<ModifierEntry>> copyModifiers(Map<Integer, List<ModifierEntry>> input, int maxLevel) {
		Map<Integer, List<ModifierEntry>> copy = new HashMap<>();
		for (Map.Entry<Integer, List<ModifierEntry>> entry : input.entrySet()) {
			int level = entry.getKey();
			if (level < 1 || level > maxLevel) {
				throw new IllegalArgumentException("Skill level out of range: " + level);
			}
			List<ModifierEntry> entries = new ArrayList<>();
			for (ModifierEntry modifier : entry.getValue()) {
				if (modifier == null || !Double.isFinite(modifier.getValue())) {
					throw new IllegalArgumentException("Skill modifier must be finite");
				}
				entries.add(modifier);
			}
			copy.put(level, List.copyOf(entries));
		}
		return Map.copyOf(copy);
	}

	private static <T> Map<Integer, List<T>> copyValues(Map<Integer, List<T>> input, int maxLevel) {
		Map<Integer, List<T>> copy = new HashMap<>();
		for (Map.Entry<Integer, List<T>> entry : input.entrySet()) {
			int level = entry.getKey();
			if (level < 1 || level > maxLevel) {
				throw new IllegalArgumentException("Skill level out of range: " + level);
			}
			List<T> values = new ArrayList<>();
			for (T value : entry.getValue()) {
				if (value == null) {
					throw new IllegalArgumentException("Skill value must not be null");
				}
				values.add(value);
			}
			copy.put(level, List.copyOf(values));
		}
		return Map.copyOf(copy);
	}

	private static Map<Integer, List<Rule>> copyRules(Map<Integer, List<Rule>> input, int maxLevel) {
		Map<Integer, List<Rule>> copy = new HashMap<>();
		List<Rule> allRules = new ArrayList<>();
		for (Map.Entry<Integer, List<Rule>> entry : input.entrySet()) {
			int level = entry.getKey();
			if (level < 1 || level > maxLevel) {
				throw new IllegalArgumentException("Skill level out of range: " + level);
			}
			List<Rule> rules = new ArrayList<>();
			for (Rule rule : entry.getValue()) {
				if (rule == null) {
					throw new IllegalArgumentException("Skill rule must not be null");
				}
				rules.add(rule);
				allRules.add(rule);
			}
			copy.put(level, List.copyOf(rules));
		}
		if (!allRules.isEmpty()) {
			SkillTriggers.ensureRegistered();
			new TriggerRegistry(allRules);
		}
		return Map.copyOf(copy);
	}

	public static class Builder {
		private final ResourceLocation id;
		private final int maxLevel;
		private final int[] thresholds;
		private final Map<Integer, List<ModifierEntry>> modifiersByLevel = new HashMap<>();
		private final Map<Integer, List<SkillAttributeModifier>> attributesByLevel = new HashMap<>();
		private final Map<Integer, List<SkillStateLimitModifier>> stateLimitsByLevel = new HashMap<>();
		private final Map<Integer, List<Rule>> rulesByLevel = new HashMap<>();
		private int cooldownTicks;
		private int internalCooldownTicks;
		private int durationTicks;
		private int maxStacks = 1;

		// 绑定技能标识与最大等级
		private Builder(ResourceLocation id, int maxLevel) {
			this.id = Objects.requireNonNull(id, "id");
			if (maxLevel < 1) {
				throw new IllegalArgumentException("Skill maxLevel must be positive");
			}
			this.maxLevel = maxLevel;
			this.thresholds = new int[maxLevel];
		}

		public Builder threshold(int level, int points) {
			requireBuilderLevel(level);
			if (points <= 0) {
				throw new IllegalArgumentException("Skill threshold must be positive");
			}
			this.thresholds[level - 1] = points;
			return this;
		}

		public Builder thresholds(int... points) {
			Objects.requireNonNull(points, "points");
			if (points.length != maxLevel) {
				throw new IllegalArgumentException("Threshold count must match max level");
			}
			for (int index = 0; index < points.length; index++) {
				if (points[index] <= 0) {
					throw new IllegalArgumentException("Skill threshold must be positive");
				}
				this.thresholds[index] = points[index];
			}
			return this;
		}

		public Builder modifiers(int level, ModifierEntry... entries) {
			return modifiers(level, Arrays.asList(Objects.requireNonNull(entries, "entries")));
		}

		public Builder modifiers(int level, Collection<ModifierEntry> entries) {
			requireBuilderLevel(level);
			Objects.requireNonNull(entries, "entries");
			List<ModifierEntry> list = modifiersByLevel.get(level);
			if (list == null) {
				list = new ArrayList<>();
				modifiersByLevel.put(level, list);
			}
			for (ModifierEntry entry : entries) {
				list.add(Objects.requireNonNull(entry, "entry"));
			}
			return this;
		}

		public Builder attribute(int level, Attribute attribute, AttributeModifier.Operation operation, double amount) {
			requireBuilderLevel(level);
			List<SkillAttributeModifier> list = attributesByLevel.get(level);
			if (list == null) {
				list = new ArrayList<>();
				attributesByLevel.put(level, list);
			}
			list.add(new SkillAttributeModifier(id, list.size(), attribute, operation, amount));
			return this;
		}

		public Builder stateLimit(int level, ResourceLocation valueId, ModifierOperation operation, double value) {
			return stateLimit(level, valueId, operation, value, 0);
		}

		public Builder stateLimit(int level, ResourceLocation valueId, ModifierOperation operation, double value,
				int priority) {
			requireBuilderLevel(level);
			List<SkillStateLimitModifier> list = stateLimitsByLevel.get(level);
			if (list == null) {
				list = new ArrayList<>();
				stateLimitsByLevel.put(level, list);
			}
			list.add(new SkillStateLimitModifier(id, list.size(), valueId, operation, value, priority));
			return this;
		}

		public Builder rules(int level, Rule... rules) {
			return rules(level, Arrays.asList(Objects.requireNonNull(rules, "rules")));
		}

		public Builder rules(int level, Collection<Rule> rules) {
			requireBuilderLevel(level);
			Objects.requireNonNull(rules, "rules");
			List<Rule> list = rulesByLevel.get(level);
			if (list == null) {
				list = new ArrayList<>();
				rulesByLevel.put(level, list);
			}
			for (Rule rule : rules) {
				list.add(Objects.requireNonNull(rule, "rule"));
			}
			return this;
		}

		public Builder cooldownTicks(int cooldownTicks) {
			this.cooldownTicks = cooldownTicks;
			return this;
		}

		public Builder internalCooldownTicks(int internalCooldownTicks) {
			this.internalCooldownTicks = internalCooldownTicks;
			return this;
		}

		public Builder durationTicks(int durationTicks) {
			this.durationTicks = durationTicks;
			return this;
		}

		public Builder maxStacks(int maxStacks) {
			this.maxStacks = maxStacks;
			return this;
		}

		private void requireBuilderLevel(int level) {
			if (level < 1 || level > maxLevel) {
				throw new IllegalArgumentException("Skill level out of range: " + level);
			}
		}

		public SkillDefinition build() {
			return new SkillDefinition(this);
		}
	}
}