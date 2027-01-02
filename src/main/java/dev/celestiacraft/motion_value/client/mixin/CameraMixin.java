package dev.celestiacraft.motion_value.client.mixin;

import dev.celestiacraft.motion_value.client.CameraRenderer;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
public abstract class CameraMixin {
	@Shadow
	protected abstract void setPosition(Vec3 position);

	// 在原版八角射线发出前更新起点和请求距离
	@ModifyVariable(method = "getMaxZoom", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private double motionValue$prepare(double distance) {
		Camera camera = (Camera) (Object) this;
		if (!CameraRenderer.moves(camera)) {
			return distance;
		}
		setPosition(CameraRenderer.pivot(camera));
		return CameraRenderer.boom(distance);
	}

	@Inject(method = "getMaxZoom", at = @At("RETURN"), cancellable = true)
	private void motionValue$recover(double distance, CallbackInfoReturnable<Double> result) {
		if (CameraRenderer.moves((Camera) (Object) this)) {
			result.setReturnValue(CameraRenderer.recover(distance, result.getReturnValue()));
		}
	}
}