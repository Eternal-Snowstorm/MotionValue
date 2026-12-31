package dev.celestiacraft.motion_value.api.reaction;

import org.jetbrains.annotations.Nullable;

public interface ReactionHandler {
	// 返回空表示当前窗口不适用并继续检查
	@Nullable
	ReactionOutcome evaluate(ReactionContext context);
}