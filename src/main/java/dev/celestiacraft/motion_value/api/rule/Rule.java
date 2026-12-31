package dev.celestiacraft.motion_value.api.rule;

import dev.celestiacraft.motion_value.api.event.RuleEvent;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Objects;

public class Rule {
	private final ResourceLocation trigger;
	private final int priority;
	private final Condition condition;
	private final List<EffectRegistry.Effect> effects;

	// 使用方按动作、装备或持有者等来源组合规则
	public Rule(ResourceLocation trigger, int priority, Condition condition, List<EffectRegistry.Effect> effects) {
		this.trigger = Objects.requireNonNull(trigger, "trigger");
		this.priority = priority;
		this.condition = Objects.requireNonNull(condition, "condition");
		this.effects = List.copyOf(effects);
		if (this.effects.isEmpty()) {
			throw new IllegalArgumentException("Rule requires at least one effect");
		}
	}

	public ResourceLocation getTrigger() {
		return trigger;
	}

	public int getPriority() {
		return priority;
	}

	void execute(RuleEvent event) {
		if (!condition.matches(event.getContext())) {
			return;
		}
		for (EffectRegistry.Effect effect : effects) {
			effect.apply(event);
			if (event.isCanceled()) {
				break;
			}
		}
	}
}