package dev.celestiacraft.motion_value.api.camera;

import net.minecraft.resources.ResourceLocation;

public interface CameraModifier {
	ResourceLocation getId();

	int getPriority();

	CameraSample apply(CameraContext context, CameraSample current);
}