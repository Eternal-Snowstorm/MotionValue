package dev.celestiacraft.motion_value.api.action;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.UUID;

public class ActionSnapshot {
	public static final ActionSnapshot NONE = new ActionSnapshot(false, -1, null, null, 0L, 0, 0, 0, ActionPhase.IDLE);

	private final boolean active;
	private final int entityId;
	private final @Nullable UUID actorId;
	private final @Nullable ResourceLocation moveId;
	private final long instanceId;
	private final int tick;
	private final int duration;
	private final int hitStopRemaining;
	private final ActionPhase phase;

	// 保存只读的动作实例字段
	public ActionSnapshot(boolean active, int entityId, @Nullable UUID actorId, @Nullable ResourceLocation moveId,
			long instanceId, int tick, int duration, int hitStopRemaining, ActionPhase phase) {
		this.active = active;
		this.entityId = entityId;
		this.actorId = actorId;
		this.moveId = moveId;
		this.instanceId = instanceId;
		this.tick = tick;
		this.duration = duration;
		this.hitStopRemaining = hitStopRemaining;
		this.phase = Objects.requireNonNull(phase, "phase");
	}

	// 构造未在行动状态的空快照
	public static ActionSnapshot idle(int entityId, @Nullable UUID actorId) {
		return new ActionSnapshot(false, entityId, actorId, null, 0L, 0, 0, 0, ActionPhase.IDLE);
	}

	public boolean isActive() {
		return active;
	}

	public int getEntityId() {
		return entityId;
	}

	@Nullable
	public UUID getActorId() {
		return actorId;
	}

	@Nullable
	public ResourceLocation getMoveId() {
		return moveId;
	}

	public long getInstanceId() {
		return instanceId;
	}

	public int getTick() {
		return tick;
	}

	public int getDuration() {
		return duration;
	}

	public int getHitStopRemaining() {
		return hitStopRemaining;
	}

	public ActionPhase getPhase() {
		return phase;
	}
}