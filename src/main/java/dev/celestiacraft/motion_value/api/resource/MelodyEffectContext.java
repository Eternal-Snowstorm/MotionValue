package dev.celestiacraft.motion_value.api.resource;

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

	private final WeaponResourceContext context;
	private final ResourceLocation resourceId;
	private final MelodyDefinition melody;
	private final Phase phase;
	private final int remainingTicks;

	public MelodyEffectContext(WeaponResourceContext context, ResourceLocation resourceId,
			MelodyDefinition melody, Phase phase, int remainingTicks) {
		this.context = Objects.requireNonNull(context, "context");
		this.resourceId = Objects.requireNonNull(resourceId, "resourceId");
		this.melody = Objects.requireNonNull(melody, "melody");
		this.phase = Objects.requireNonNull(phase, "phase");
		this.remainingTicks = remainingTicks;
	}

	public WeaponResourceContext getContext() {
		return context;
	}

	public ResourceLocation getResourceId() {
		return resourceId;
	}

	public MelodyDefinition getMelody() {
		return melody;
	}

	public Phase getPhase() {
		return phase;
	}

	public int getRemainingTicks() {
		return remainingTicks;
	}
}