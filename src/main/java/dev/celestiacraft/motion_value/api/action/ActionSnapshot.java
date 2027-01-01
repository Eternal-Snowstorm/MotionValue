package dev.celestiacraft.motion_value.api.action;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.UUID;

public class ActionSnapshot {
	public static final ActionSnapshot NONE = new ActionSnapshot(false, -1, null, null, 0L, 0, 0, 0,
			ActionPhase.IDLE, null, 0, 0, 0, false, false, null, null, false);

	private final boolean active;
	private final int entityId;
	private final @Nullable UUID actorId;
	private final @Nullable ResourceLocation moveId;
	private final long instanceId;
	private final int tick;
	private final int duration;
	private final int hitStopRemaining;
	private final ActionPhase phase;
	private final @Nullable ResourceLocation mode;
	private final int chargeLevel;
	private final int chargeTicks;
	private final int chargeMax;
	private final boolean charging;
	private final boolean channeling;
	private final @Nullable ResourceLocation bufferedInput;
	private final @Nullable ResourceLocation pendingMove;
	private final boolean aiming;

	// 保存只读的动作实例字段
	public ActionSnapshot(boolean active, int entityId, @Nullable UUID actorId, @Nullable ResourceLocation moveId,
			long instanceId, int tick, int duration, int hitStopRemaining, ActionPhase phase) {
		this(active, entityId, actorId, moveId, instanceId, tick, duration, hitStopRemaining, phase,
				null, 0, 0, 0, false, false, null, null, false);
	}

	// 保存包含蓄力与输入状态的只读动作字段
	public ActionSnapshot(boolean active, int entityId, @Nullable UUID actorId, @Nullable ResourceLocation moveId,
			long instanceId, int tick, int duration, int hitStopRemaining, ActionPhase phase,
			@Nullable ResourceLocation mode, int chargeLevel, int chargeTicks, int chargeMax, boolean charging,
			boolean channeling, @Nullable ResourceLocation bufferedInput, @Nullable ResourceLocation pendingMove) {
		this(active, entityId, actorId, moveId, instanceId, tick, duration, hitStopRemaining, phase,
				mode, chargeLevel, chargeTicks, chargeMax, charging, channeling, bufferedInput, pendingMove, false);
	}

	// 保存包含瞄准状态的只读动作快照
	public ActionSnapshot(boolean active, int entityId, @Nullable UUID actorId, @Nullable ResourceLocation moveId,
			long instanceId, int tick, int duration, int hitStopRemaining, ActionPhase phase,
			@Nullable ResourceLocation mode, int chargeLevel, int chargeTicks, int chargeMax, boolean charging,
			boolean channeling, @Nullable ResourceLocation bufferedInput, @Nullable ResourceLocation pendingMove,
			boolean aiming) {
		this.active = active;
		this.entityId = entityId;
		this.actorId = actorId;
		this.moveId = moveId;
		this.instanceId = instanceId;
		this.tick = tick;
		this.duration = duration;
		this.hitStopRemaining = hitStopRemaining;
		this.phase = Objects.requireNonNull(phase, "phase");
		this.mode = mode;
		this.chargeLevel = chargeLevel;
		this.chargeTicks = chargeTicks;
		this.chargeMax = chargeMax;
		this.charging = charging;
		this.channeling = channeling;
		this.bufferedInput = bufferedInput;
		this.pendingMove = pendingMove;
		this.aiming = aiming;
	}

	// 构造未在行动状态的空快照
	public static ActionSnapshot idle(int entityId, @Nullable UUID actorId) {
		return new ActionSnapshot(false, entityId, actorId, null, 0L, 0, 0, 0, ActionPhase.IDLE,
				null, 0, 0, 0, false, false, null, null, false);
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

	@Nullable
	public ResourceLocation getMode() {
		return mode;
	}

	public int getChargeLevel() {
		return chargeLevel;
	}

	public int getChargeTicks() {
		return chargeTicks;
	}

	public int getChargeMax() {
		return chargeMax;
	}

	public boolean isCharging() {
		return charging;
	}

	public boolean isChanneling() {
		return channeling;
	}

	@Nullable
	public ResourceLocation getBufferedInput() {
		return bufferedInput;
	}

	@Nullable
	public ResourceLocation getPendingMove() {
		return pendingMove;
	}

	public boolean isAiming() {
		return aiming;
	}
}