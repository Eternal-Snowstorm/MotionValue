package dev.celestiacraft.motion_value.api.camera;

import dev.celestiacraft.motion_value.api.action.ActionSnapshot;
import lombok.Getter;
import lombok.With;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Set;

@Getter
public class CameraContext {
	public enum Mode {
		FIRST_PERSON, BACK, FRONT
	}

	@Nullable
	private final Player observer;
	private final double partialTick;
	private final ActionSnapshot action;
	private final double actionTime;
	@With
	@Nullable
	private final ResourceLocation trackId;
	private final boolean aiming;
	private final boolean grounded;
	private final boolean nearGround;
	private final int chargeLevel;
	private final double pitch;
	private final Mode mode;
	private final Vec3 position;
	private final double yaw;
	private final double fov;
	private final Set<ResourceLocation> tags;
	private final Set<ResourceLocation> keys;

	public CameraContext(@Nullable Player observer, double partialTick, ActionSnapshot action, double actionTime,
			@Nullable ResourceLocation trackId, boolean aiming, boolean grounded, boolean nearGround, int chargeLevel,
			double pitch, Mode mode, Vec3 position, double yaw, double fov, Set<ResourceLocation> tags, Set<ResourceLocation> keys) {
		this.observer = observer;
		this.partialTick = partialTick;
		this.action = action;
		this.actionTime = actionTime;
		this.trackId = trackId;
		this.aiming = aiming;
		this.grounded = grounded;
		this.nearGround = nearGround;
		this.chargeLevel = chargeLevel;
		this.pitch = pitch;
		this.mode = mode;
		this.position = position;
		this.yaw = yaw;
		this.fov = fov;
		this.tags = Set.copyOf(tags);
		this.keys = Set.copyOf(keys);
	}

	public CameraContext withTrack(@Nullable ResourceLocation id) {
		return withTrackId(id);
	}

	public static CameraContext empty() {
		return new CameraContext(null, 0.0, ActionSnapshot.NONE, 0.0, null, false, false, false,
				0, 0.0, Mode.BACK, Vec3.ZERO, 0.0, 70.0, Set.of(), Set.of());
	}
}