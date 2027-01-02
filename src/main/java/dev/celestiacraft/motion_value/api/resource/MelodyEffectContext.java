package dev.celestiacraft.motion_value.api.resource;

import lombok.Getter;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

public class MelodyEffectContext {
	public enum Phase {
		ACTIVATE,
		REFRESH,
		ENCORE,
		TICK,
		END
	}

	@Getter
	private final WeaponResourceContext context;
	@Getter
	private final ResourceLocation resourceId;
	@Getter
	private final MelodyDefinition melody;
	@Getter
	private final Phase phase;
	@Getter
	private final int remainingTicks;

	public MelodyEffectContext(WeaponResourceContext context, ResourceLocation resourceId,
			MelodyDefinition melody, Phase phase, int remainingTicks) {
		this.context = Objects.requireNonNull(context, "context");
		this.resourceId = Objects.requireNonNull(resourceId, "resourceId");
		this.melody = Objects.requireNonNull(melody, "melody");
		this.phase = Objects.requireNonNull(phase, "phase");
		this.remainingTicks = remainingTicks;
	}
}