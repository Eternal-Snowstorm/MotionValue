package dev.celestiacraft.motion_value.common.event;

import dev.celestiacraft.motion_value.api.action.ActionContext;
import dev.celestiacraft.motion_value.api.action.ActionSnapshot;

public class ActionEndedEvent extends ActionEvent {
	// 动作正常完成全部 tick 后触发
	public ActionEndedEvent(ActionContext context, ActionSnapshot snapshot) {
		super(context, snapshot);
	}
}