package dev.celestiacraft.motion_value.common.event;

import dev.celestiacraft.motion_value.api.action.ActionContext;
import dev.celestiacraft.motion_value.api.action.ActionSnapshot;
import net.minecraftforge.eventbus.api.Cancelable;

@Cancelable
public class ActionStartEvent extends ActionEvent {
	// 启动前事件, 取消后不扣消耗与冷却
	public ActionStartEvent(ActionContext context, ActionSnapshot snapshot) {
		super(context, snapshot);
	}
}