package dev.celestiacraft.motion_value.api.enhancement;

import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.rule.Condition;
import net.minecraft.resources.ResourceLocation;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class LevelEnhancementDefinition extends EnhancementDefinition {
	private final int maxLevel;
	private final Map<Integer, List<ModifierEntry>> modifiersByLevel;

	// 保存最大等级与每级绑定的修正条目
	private LevelEnhancementDefinition(ResourceLocation id, int maxLevel, Condition enterCondition,
			boolean focusModeCapable, Map<Integer, List<ModifierEntry>> modifiersByLevel) {
		super(id, enterCondition, focusModeCapable);
		if (maxLevel < 1) {
			throw new IllegalArgumentException("maxLevel must be positive");
		}
		this.maxLevel = maxLevel;
		Map<Integer, List<ModifierEntry>> copy = new HashMap<>();
		for (Map.Entry<Integer, List<ModifierEntry>> entry : modifiersByLevel.entrySet()) {
			copy.put(entry.getKey(), List.copyOf(entry.getValue()));
		}
		this.modifiersByLevel = Map.copyOf(copy);
	}

	public static Builder builder(ResourceLocation id, int maxLevel) {
		return new Builder(id, maxLevel);
	}

	public int getMaxLevel() {
		return maxLevel;
	}

	// 读取指定等级的不可变修正条目集合
	public List<ModifierEntry> getModifiers(int level) {
		if (level < 0 || level > maxLevel) {
			throw new IllegalArgumentException("level out of range: " + level);
		}
		if (level == 0) {
			return List.of();
		}
		return modifiersByLevel.getOrDefault(level, List.of());
	}

	@Override
	public Type getType() {
		return Type.LEVEL;
	}

	public static class Builder {
		private final ResourceLocation id;
		private final int maxLevel;
		private Condition enterCondition = Condition.ALWAYS;
		private boolean focusModeCapable;
		private final Map<Integer, List<ModifierEntry>> modifiersByLevel = new HashMap<>();

		// 绑定定义标识与最大等级
		private Builder(ResourceLocation id, int maxLevel) {
			this.id = Objects.requireNonNull(id, "id");
			if (maxLevel < 1) {
				throw new IllegalArgumentException("maxLevel must be positive");
			}
			this.maxLevel = maxLevel;
		}

		public Builder enterCondition(Condition enterCondition) {
			this.enterCondition = Objects.requireNonNull(enterCondition, "enterCondition");
			return this;
		}

		public Builder focusMode(boolean focusModeCapable) {
			this.focusModeCapable = focusModeCapable;
			return this;
		}

		public Builder levelModifiers(int level, ModifierEntry... entries) {
			return levelModifiers(level, Arrays.asList(Objects.requireNonNull(entries, "entries")));
		}

		public Builder levelModifiers(int level, Collection<ModifierEntry> entries) {
			if (level < 1 || level > maxLevel) {
				throw new IllegalArgumentException("level out of range: " + level);
			}
			this.modifiersByLevel.put(level, List.copyOf(Objects.requireNonNull(entries, "entries")));
			return this;
		}

		public LevelEnhancementDefinition build() {
			return new LevelEnhancementDefinition(id, maxLevel, enterCondition, focusModeCapable, modifiersByLevel);
		}
	}
}