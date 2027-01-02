package dev.celestiacraft.motion_value.api.camera;

import dev.celestiacraft.motion_value.api.action.ActionSnapshot;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.With;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import org.jetbrains.annotations.Nullable;
import java.util.Set;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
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
	@With
	private final double deltaSeconds;

	public CameraContext(@Nullable Player observer, double partialTick, ActionSnapshot action, double actionTime,
			@Nullable ResourceLocation trackId, boolean aiming, boolean grounded, boolean nearGround, int chargeLevel,
			double pitch, Mode mode, Vec3 position, double yaw, double fov, Set<ResourceLocation> tags, Set<ResourceLocation> keys) {
		this(observer, partialTick, action, actionTime, trackId, aiming, grounded, nearGround, chargeLevel,
				pitch, mode, position, yaw, fov, Set.copyOf(tags), Set.copyOf(keys), 0.0);
	}

	public CameraContext withTrack(@Nullable ResourceLocation id) {
		return withTrackId(id);
	}

	public static CameraContext empty() {
		return new CameraContext(null, 0.0, ActionSnapshot.NONE, 0.0, null, false, false, false,
				0, 0.0, Mode.BACK, Vec3.ZERO, 0.0, 70.0, Set.of(), Set.of());
	}
}