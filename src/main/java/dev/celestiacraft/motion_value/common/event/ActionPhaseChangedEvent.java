package dev.celestiacraft.motion_value.common.event;

import dev.celestiacraft.motion_value.api.action.ActionContext;
import dev.celestiacraft.motion_value.api.action.ActionPhase;
import dev.celestiacraft.motion_value.api.action.ActionSnapshot;
import lombok.Getter;

import java.util.Objects;

public class ActionPhaseChangedEvent extends ActionEvent {
	@Getter
	private final ActionPhase previousPhase;
	@Getter
	private final ActionPhase actionPhase;

	// 动作在活动与命中停顿间切换时触发
	public ActionPhaseChangedEvent(ActionContext context, ActionSnapshot snapshot, ActionPhase previous, ActionPhase phase) {
		super(context, snapshot);
		this.previousPhase = Objects.requireNonNull(previous, "previous");
		this.actionPhase = Objects.requireNonNull(phase, "phase");
	}
}