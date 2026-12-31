package dev.celestiacraft.motion_value.api.resource;

@FunctionalInterface
public interface MelodyEffect {
	void apply(MelodyEffectContext context);
}