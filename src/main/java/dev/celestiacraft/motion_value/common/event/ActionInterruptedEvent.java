package dev.celestiacraft.motion_value.common.event;

import dev.celestiacraft.motion_value.api.action.ActionContext;
import dev.celestiacraft.motion_value.api.action.ActionInterruptReason;
import dev.celestiacraft.motion_value.api.action.ActionSnapshot;

import java.util.Objects;

public class ActionInterruptedEvent extends ActionEvent {
	private final ActionInterruptReason reason;

	// 动作提前结束时携带打断原因
	public ActionInterruptedEvent(ActionContext context, ActionSnapshot snapshot, ActionInterruptReason reason) {
		super(context, snapshot);
		this.reason = Objects.requireNonNull(reason, "reason");
	}

	public ActionInterruptReason getReason() {
		return reason;
	}
}