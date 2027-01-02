package dev.celestiacraft.motion_value.api.action;

import lombok.Getter;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public class ActionSnapshot {
	public static final ActionSnapshot NONE = new ActionSnapshot(false, -1, null, null, 0L, 0, 0, 0,
			ActionPhase.IDLE, null, 0, 0, 0, false, false, null, null, false);

	@Getter
	private final boolean active;
	@Getter
	private final int entityId;
	@Getter
	private final @Nullable UUID actorId;
	@Getter
	private final @Nullable ResourceLocation moveId;
	@Getter
	private final long instanceId;
	@Getter
	private final int tick;
	@Getter
	private final int duration;
	@Getter
	private final int hitStopRemaining;
	@Getter
	private final ActionPhase phase;
	@Getter
	private final @Nullable ResourceLocation mode;
	@Getter
	private final int chargeLevel;
	@Getter
	private final int chargeTicks;
	@Getter
	private final int chargeMax;
	@Getter
	private final boolean charging;
	@Getter
	private final boolean channeling;
	@Getter
	private final @Nullable ResourceLocation bufferedInput;
	@Getter
	private final @Nullable ResourceLocation pendingMove;
	@Getter
	private final boolean aiming;
	@Getter
	private final @Nullable ResourceLocation cameraTrack;
	@Getter
	private final double cameraStrength;
	@Getter
	private final Set<ResourceLocation> cameraTags;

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
		this(active, entityId, actorId, moveId, instanceId, tick, duration, hitStopRemaining, phase, mode, chargeLevel,
				chargeTicks, chargeMax, charging, channeling, bufferedInput, pendingMove, aiming, null, 1.0D, Set.of());
	}

	// 保存包含相机引用的只读动作快照
	public ActionSnapshot(boolean active, int entityId, @Nullable UUID actorId, @Nullable ResourceLocation moveId,
			long instanceId, int tick, int duration, int hitStopRemaining, ActionPhase phase,
			@Nullable ResourceLocation mode, int chargeLevel, int chargeTicks, int chargeMax, boolean charging,
			boolean channeling, @Nullable ResourceLocation bufferedInput, @Nullable ResourceLocation pendingMove,
			boolean aiming, @Nullable ResourceLocation cameraTrack, double cameraStrength,
			Set<ResourceLocation> cameraTags) {
		if (!Double.isFinite(cameraStrength)) {
			throw new IllegalArgumentException("cameraStrength must be finite");
		}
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
		this.cameraTrack = cameraTrack;
		this.cameraStrength = cameraStrength;
		this.cameraTags = Set.copyOf(Objects.requireNonNull(cameraTags, "cameraTags"));
	}

	// 构造未在行动状态的空快照
	public static ActionSnapshot idle(int entityId, @Nullable UUID actorId) {
		return new ActionSnapshot(false, entityId, actorId, null, 0L, 0, 0, 0, ActionPhase.IDLE,
				null, 0, 0, 0, false, false, null, null, false);
	}
}