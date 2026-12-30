package dev.celestiacraft.motion_value.api.modifier;

import java.util.Objects;

public class ModifierEntry {
	private final String statKey;
	private final ModifierStage stage;
	private final double value;
	private final int priority;

	// 绑定统计键、修正阶段、数值与优先级
	public ModifierEntry(String statKey, ModifierStage stage, double value, int priority) {
		if (statKey == null || statKey.isBlank()) {
			throw new IllegalArgumentException("statKey must not be null or empty");
		}
		this.statKey = statKey;
		this.stage = Objects.requireNonNull(stage, "stage");
		this.value = value;
		this.priority = priority;
	}

	public final String getStatKey() {
		return statKey;
	}

	public final ModifierStage getStage() {
		return stage;
	}

	public final double getValue() {
		return value;
	}

	public final int getPriority() {
		return priority;
	}
}