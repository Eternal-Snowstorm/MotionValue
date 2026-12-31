package dev.celestiacraft.motion_value.common.event;

import dev.celestiacraft.motion_value.api.action.ActionContext;
import dev.celestiacraft.motion_value.api.action.ActionSnapshot;
import net.minecraftforge.eventbus.api.Event;

import java.util.Objects;

public abstract class ActionEvent extends Event {
	private final ActionContext context;
	private final ActionSnapshot snapshot;

	// 保存动作上下文与事件时刻快照
	protected ActionEvent(ActionContext context, ActionSnapshot snapshot) {
		this.context = Objects.requireNonNull(context, "context");
		this.snapshot = Objects.requireNonNull(snapshot, "snapshot");
	}

	public ActionContext getContext() {
		return context;
	}

	public ActionSnapshot getSnapshot() {
		return snapshot;
	}
}