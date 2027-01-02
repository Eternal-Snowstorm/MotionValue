package dev.celestiacraft.motion_value.client;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.action.ActionPhase;
import dev.celestiacraft.motion_value.api.action.ActionSnapshot;
import dev.celestiacraft.motion_value.api.camera.CameraApi;
import dev.celestiacraft.motion_value.api.camera.CameraContext;
import dev.celestiacraft.motion_value.api.camera.CameraSample;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeApi;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.Set;

@Mod.EventBusSubscriber(modid = MotionValue.MODID, value = Dist.CLIENT)
public class CameraRenderer {
	private static final CameraRecovery PIVOT = new CameraRecovery();
	private static final CameraRecovery BOOM = new CameraRecovery();
	private static LocalPlayer observer;
	private static Camera current;
	private static CameraSample sample = CameraSample.NEUTRAL;
	private static boolean sampled;
	private static boolean rotated;
	private static double previous = Double.NaN;
	private static double dt;

	private CameraRenderer() {
	}

	@SubscribeEvent
	public static void render(TickEvent.RenderTickEvent event) {
		if (event.phase == TickEvent.Phase.END) {
			current = null;
			return;
		}
		Minecraft game = Minecraft.getInstance();
		sampled = false;
		current = null;
		if (game.player == null && observer == null) {
			return;
		}
		CameraApi.pause(game.isPaused());
		LocalPlayer player = game.player;
		if (player == null || !player.isAlive() || player.isSpectator() || game.getCameraEntity() != player
				|| !CameraConfig.enabled.get()) {
			clear();
			return;
		}
		if (observer != null && observer != player) {
			clear();
		}
		observer = player;
	}

	// 世界投影先于 Camera.setup 求值，手部投影不参与
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void projection(ViewportEvent.ComputeFov event) {
		Minecraft game = Minecraft.getInstance();
		if (!event.usedConfiguredFov() || event.getCamera() != game.gameRenderer.getMainCamera()
				|| observer == null || game.player != observer || game.getCameraEntity() != observer
				|| game.screen != null || game.isPaused() || game.options.getCameraType() == CameraType.THIRD_PERSON_FRONT) {
			return;
		}
		if (!sampled) {
			sampled = true;
			evaluate(event);
		}
		if (current != null && (sample.getFovOffset() != 0.0 || sample.getFovWeight() > 0.0)) {
			event.setFOV(sample.resolveFov(event.getFOV()));
		}
	}

	private static void evaluate(ViewportEvent.ComputeFov event) {
		ActionSnapshot action = ActionClient.getSnapshot(observer.getId());
		if (action.isActive() && (!observer.getUUID().equals(action.getActorId()) || !HuntingModeApi.isActive(observer))) {
			action = ActionSnapshot.NONE;
		}
		if (!CameraApi.active(action)) {
			resetMotion();
			return;
		}
		double now = CameraApi.now();
		dt = Double.isFinite(previous) ? Mth.clamp(now - previous, 0.0, 0.1) : 0.0;
		previous = now;
		float partial = (float) event.getPartialTick();
		CameraContext.Mode mode = Minecraft.getInstance().options.getCameraType().isFirstPerson()
				? CameraContext.Mode.FIRST_PERSON : CameraContext.Mode.BACK;
		Set<ResourceLocation> keys = new HashSet<>(action.getCameraTags());
		if (action.getMode() != null) {
			keys.add(action.getMode());
		}
		if (action.getMoveId() != null) {
			keys.add(action.getMoveId());
		}
		boolean grounded = observer.onGround();
		boolean nearGround = grounded || observer.level().getBlockCollisions(observer,
				observer.getBoundingBox().move(0.0, -0.25, 0.0)).iterator().hasNext();
		double time = action.getTick();
		if (action.isActive() && action.getPhase() != ActionPhase.HIT_STOP && action.getHitStopRemaining() == 0) {
			time += partial;
		}
		CameraContext context = new CameraContext(observer, partial, action, time, action.getCameraTrack(),
				action.isAiming(), grounded, nearGround, action.getChargeLevel(), observer.getViewXRot(partial), mode,
				observer.getEyePosition(partial), observer.getViewYRot(partial), event.getFOV(), action.getCameraTags(), keys);
		CameraSample value = CameraApi.frame(context, now, dt, CameraConfig.shake.get());
		double position = mode == CameraContext.Mode.BACK ? CameraConfig.position.get() : 0.0;
		double angles = CameraConfig.angles.get();
		double fov = mode == CameraContext.Mode.BACK ? CameraConfig.fov.get() : 0.0;
		sample = new CameraSample(value.getPivot().scale(position), value.getBoom() * position,
				value.getFovOffset() * fov, value.getFovTarget(), value.getFovWeight() * fov,
				value.getRoll() * angles, value.getYaw() * angles, value.getPitch() * angles, value.getDamping()).clamp(context);
		current = event.getCamera();
		rotated = false;
		if (!moves(current)) {
			PIVOT.reset();
			BOOM.reset();
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void angles(ViewportEvent.ComputeCameraAngles event) {
		if (current != event.getCamera() || current.getEntity() != observer) {
			return;
		}
		if (!rotated) {
			event.setYaw((float) (event.getYaw() + sample.getYaw()));
			event.setPitch((float) Mth.clamp(event.getPitch() + sample.getPitch(), -90.0, 90.0));
		}
		event.setRoll((float) (event.getRoll() + sample.getRoll()));
	}

	public static boolean moves(Camera camera) {
		return current == camera && camera.getEntity() == observer && camera.isDetached()
				&& (sample.getBoom() != 0.0 || sample.getPivot().lengthSqr() > 0.0);
	}

	// 先沿最终朝向裁切枢轴，再由原版沿相同朝向计算镜头臂
	public static Vec3 pivot(Camera camera) {
		camera.setAnglesInternal((float) (camera.getYRot() + sample.getYaw()),
				(float) Mth.clamp(camera.getXRot() + sample.getPitch(), -90.0, 90.0));
		rotated = true;
		Vec3 base = camera.getPosition();
		Vec3 local = sample.getPivot();
		if (local.lengthSqr() == 0.0) {
			PIVOT.reset();
			return base;
		}
		Vec3 offset = new Vec3(camera.getLeftVector()).scale(-local.x)
				.add(new Vec3(camera.getUpVector()).scale(local.y)).add(new Vec3(camera.getLookVector()).scale(local.z));
		HitResult hit = observer.level().clip(new ClipContext(base, base.add(offset), ClipContext.Block.VISUAL,
				ClipContext.Fluid.NONE, observer));
		double distance = offset.length();
		double safe = hit.getType() == HitResult.Type.MISS ? distance : base.distanceTo(hit.getLocation()) - 0.05;
		double clipped = PIVOT.clip(distance, safe, dt, recovery());
		return base.add(offset.normalize().scale(clipped));
	}

	public static double boom(double distance) {
		return Math.max(0.0, distance + sample.getBoom());
	}

	public static double recover(double distance, double safe) {
		return BOOM.clip(distance, safe, dt, recovery());
	}

	private static double recovery() {
		return CameraConfig.recovery.get() * sample.getDamping();
	}

	private static void resetMotion() {
		previous = Double.NaN;
		PIVOT.reset();
		BOOM.reset();
	}

	private static void clear() {
		observer = null;
		current = null;
		resetMotion();
		CameraApi.clear();
	}

	@SubscribeEvent
	public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
		clear();
	}

	@SubscribeEvent
	public static void unload(LevelEvent.Unload event) {
		if (event.getLevel().isClientSide()) {
			clear();
		}
	}
}