package dev.celestiacraft.motion_value.common.event;

import dev.celestiacraft.motion_value.api.action.ActionContext;
import dev.celestiacraft.motion_value.api.action.ActionSnapshot;

public class ActionStartedEvent extends ActionEvent {
	// 动作启动完成后触发
	public ActionStartedEvent(ActionContext context, ActionSnapshot snapshot) {
		super(context, snapshot);
	}
}