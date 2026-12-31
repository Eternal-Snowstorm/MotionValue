package dev.celestiacraft.motion_value.api.reaction;

import dev.celestiacraft.motion_value.api.rule.TriggerRegistry;

public enum ReactionOutcome {
	FAILURE,
	SUCCESS,
	BLOCKED,
	EVADED,
	CONSUMED;

	// 映射为共享规则的受击分类
	public TriggerRegistry.Reaction toReaction() {
		if (this == FAILURE) {
			return TriggerRegistry.Reaction.FAILURE;
		}
		if (this == SUCCESS) {
			return TriggerRegistry.Reaction.SUCCESS;
		}
		if (this == BLOCKED) {
			return TriggerRegistry.Reaction.BLOCKED;
		}
		if (this == EVADED) {
			return TriggerRegistry.Reaction.EVADED;
		}
		if (this == CONSUMED) {
			return TriggerRegistry.Reaction.CONSUMED;
		}
		throw new IllegalStateException("Unknown reaction outcome: " + name());
	}

	// 判断是否属于成功承接分类
	public boolean isSuccess() {
		return this != FAILURE;
	}
}