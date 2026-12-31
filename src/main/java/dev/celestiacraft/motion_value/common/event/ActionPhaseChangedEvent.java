package dev.celestiacraft.motion_value.common.event;

import dev.celestiacraft.motion_value.api.action.ActionContext;
import dev.celestiacraft.motion_value.api.action.ActionPhase;
import dev.celestiacraft.motion_value.api.action.ActionSnapshot;

import java.util.Objects;

public class ActionPhaseChangedEvent extends ActionEvent {
	private final ActionPhase previous;
	private final ActionPhase phase;

	// 动作在活动与命中停顿间切换时触发
	public ActionPhaseChangedEvent(ActionContext context, ActionSnapshot snapshot, ActionPhase previous, ActionPhase phase) {
		super(context, snapshot);
		this.previous = Objects.requireNonNull(previous, "previous");
		this.phase = Objects.requireNonNull(phase, "phase");
	}

	public ActionPhase getPreviousPhase() {
		return previous;
	}

	public ActionPhase getActionPhase() {
		return phase;
	}
}