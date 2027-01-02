package dev.celestiacraft.motion_value.api.camera;

import com.google.gson.JsonParser;
import dev.celestiacraft.motion_value.api.action.ActionPhase;
import dev.celestiacraft.motion_value.api.action.ActionSnapshot;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class CameraApiTest {
	private static int checks;
	private static final ResourceLocation TRACK_MAIN = id("track_main");
	private static final ResourceLocation TRACK_ONCE = id("track_once");
	private static final ResourceLocation TRACK_THIRD = id("track_third");
	private static final ResourceLocation TRACK_FIRST = id("track_first");
	private static final ResourceLocation SHAKE_BACK = id("shake_back");
	private static final ResourceLocation SHAKE_FIRST = id("shake_first");

	public static void main(String[] args) throws Exception {
		registerDefinitions();
		testFacadeAndSignatures();
		testActiveAndActionTrack();
		testOneShotTracks();
		testFirstPersonAndFront();
		testShakesAndPause();
		testFocusAndAngles();
		testRevisionCleanup();
		testBinding();
		testModifiers();
		CameraApi.clear();
		CameraApi.pause(false);
		System.out.println("Camera runtime checks passed: " + checks);
	}

	private static void registerDefinitions() {
		CameraRegistry.registerTrack(CameraTrackDefinition.parse(TRACK_MAIN, json(
				"{\"duration\":10.0,\"tracks\":[{\"channel\":\"yaw\",\"keyframes\":[{\"time\":0.0,\"value\":0.0},{\"time\":10.0,\"value\":10.0}]},{\"channel\":\"fov_offset\",\"keyframes\":[{\"time\":0.0,\"value\":0.0},{\"time\":10.0,\"value\":4.0}]},{\"channel\":\"pivot\",\"keyframes\":[{\"time\":0.0,\"value\":[1.0,2.0,3.0]},{\"time\":10.0,\"value\":[1.0,2.0,3.0]}]},{\"channel\":\"boom\",\"keyframes\":[{\"time\":0.0,\"value\":2.0},{\"time\":10.0,\"value\":2.0}]}]}")));
		CameraRegistry.registerTrack(CameraTrackDefinition.parse(TRACK_ONCE, json(
				"{\"duration\":10.0,\"tracks\":[{\"channel\":\"yaw\",\"keyframes\":[{\"time\":0.0,\"value\":0.0},{\"time\":10.0,\"value\":10.0}]}]}")));
		CameraRegistry.registerTrack(CameraTrackDefinition.parse(TRACK_THIRD, json(
				"{\"duration\":10.0,\"first_person\":false,\"tracks\":[{\"channel\":\"yaw\",\"keyframes\":[{\"time\":0.0,\"value\":20.0},{\"time\":10.0,\"value\":20.0}]},{\"channel\":\"fov_offset\",\"keyframes\":[{\"time\":0.0,\"value\":10.0},{\"time\":10.0,\"value\":10.0}]},{\"channel\":\"pivot\",\"keyframes\":[{\"time\":0.0,\"value\":[1.0,2.0,3.0]},{\"time\":10.0,\"value\":[1.0,2.0,3.0]}]},{\"channel\":\"boom\",\"keyframes\":[{\"time\":0.0,\"value\":2.0},{\"time\":10.0,\"value\":2.0}]}]}")));
		CameraRegistry.registerTrack(CameraTrackDefinition.parse(TRACK_FIRST, json(
				"{\"duration\":10.0,\"first_person\":true,\"tracks\":[{\"channel\":\"yaw\",\"keyframes\":[{\"time\":0.0,\"value\":5.0},{\"time\":10.0,\"value\":5.0}]},{\"channel\":\"fov_offset\",\"keyframes\":[{\"time\":0.0,\"value\":2.0},{\"time\":10.0,\"value\":2.0}]},{\"channel\":\"pivot\",\"keyframes\":[{\"time\":0.0,\"value\":[4.0,5.0,6.0]},{\"time\":10.0,\"value\":[4.0,5.0,6.0]}]},{\"channel\":\"boom\",\"keyframes\":[{\"time\":0.0,\"value\":3.0},{\"time\":10.0,\"value\":3.0}]}]}")));
		CameraRegistry.registerShake(CameraShakeDefinition.parse(SHAKE_BACK, json(
				"{\"duration\":2.0,\"frequency\":1.0,\"position\":[0.2,0.0,0.0],\"roll\":2.0,\"max_single\":10.0,\"max_stack\":10.0,\"first_person\":false}")));
		CameraRegistry.registerShake(CameraShakeDefinition.parse(SHAKE_FIRST, json(
				"{\"duration\":2.0,\"frequency\":1.0,\"position\":[0.2,0.0,0.0],\"roll\":2.0,\"max_single\":10.0,\"max_stack\":10.0,\"first_person\":true}")));
	}

	private static void testFacadeAndSignatures() throws Exception {
		CameraApi.clear();
		CameraApi.pause(false);
		check(CameraApi.class.getMethod("active", ActionSnapshot.class).getReturnType() == boolean.class, "active signature");
		check(CameraApi.class.getMethod("frame", CameraContext.class, double.class, double.class, double.class).getReturnType() == CameraSample.class, "frame signature");
		check(CameraApi.class.getMethod("clear").getReturnType() == void.class, "clear signature");
		check(CameraApi.class.getMethod("receive", ResourceLocation.class, ResourceLocation.class, Vec3.class, double.class, boolean.class).getReturnType() == void.class, "receive signature");
		check(CameraApi.class.getMethod("now").getReturnType() == double.class, "now signature");
		check(CameraApi.class.getMethod("pause", boolean.class).getReturnType() == void.class, "pause signature");
		Method levelSend = CameraApi.class.getMethod("send", ServerLevel.class, Vec3.class, double.class,
				ResourceLocation.class, ResourceLocation.class, double.class, boolean.class);
		check(levelSend.getReturnType() == void.class, "level send proxy signature");
		Method playerSend = CameraApi.class.getMethod("send", ServerPlayer.class, Vec3.class, ResourceLocation.class,
				ResourceLocation.class, double.class, boolean.class);
		check(playerSend.getReturnType() == void.class, "player send proxy signature");
		double first = CameraApi.now();
		Thread.sleep(8L);
		double second = CameraApi.now();
		check(Double.isFinite(first) && second >= first, "monotonic now");
		CameraApi.pause(true);
		check(CameraApi.isPaused(), "pause state true");
		double frozenA = CameraApi.now();
		Thread.sleep(12L);
		double frozenB = CameraApi.now();
		check(frozenA == frozenB, "paused now frozen");
		CameraApi.pause(true);
		check(CameraApi.now() == frozenB, "idempotent pause");
		CameraApi.pause(false);
		Thread.sleep(8L);
		double resumed = CameraApi.now();
		check(resumed > frozenB, "resume advances now");
		check(!CameraApi.isPaused(), "pause state false");
		CameraApi.receive(id("unknown_source"), id("unknown_preset"), null, 1.0D, true);
		check(!CameraApi.shaking(), "unknown preset ignored");
		CameraApi.send((ServerLevel) null, Vec3.ZERO, 1.0D, TRACK_MAIN, SHAKE_BACK, 1.0D, false);
		CameraApi.send((ServerPlayer) null, Vec3.ZERO, TRACK_MAIN, SHAKE_BACK, 1.0D, true);
		check(!CameraApi.active(ActionSnapshot.NONE), "no action no transient inactive");
		CameraApi.TrackHandle unknown = CameraApi.playTrack(id("missing_track"), 1.0D);
		check(unknown.getToken() == 0L && !unknown.isValid(), "unknown track returns invalid handle");
		check(CameraApi.focus(null, 1.0D).getToken() == 0L, "null focus rejected");
		check(CameraApi.limitAngles(5.0D, 1.0D, -10.0D, 10.0D).getToken() == 0L, "reversed angle range rejected");
		CameraApi.clear();
	}

	private static void testActiveAndActionTrack() {
		CameraRuntime runtime = new CameraRuntime();
		ActionSnapshot active = action(TRACK_MAIN, 0.5D, 10, 10);
		check(runtime.active(active), "active action track");
		check(CameraApi.active(active), "CameraApi active action track");
		check(!runtime.active(action(TRACK_MAIN, 0.0D, 10, 0)), "zero strength inactive");
		check(!runtime.active(action(id("missing_action_track"), 1.0D, 10, 0)), "unknown track inactive");
		check(!runtime.active(ActionSnapshot.NONE), "empty action inactive");
		CameraContext context = context(CameraContext.Mode.BACK, active, 5.0D, TRACK_MAIN, Vec3.ZERO, 0.0D, 0.0D);
		CameraSample half = runtime.frame(context, 50.0D, 0.016D, 1.0D);
		approx(half.getYaw(), 2.5D, "mapped action yaw with strength");
		approx(half.getFovOffset(), 1.0D, "mapped action fov offset with strength");
		approx(half.getPivot().x, 0.5D, "mapped action pivot x");
		approx(half.getBoom(), 1.0D, "mapped action boom with strength");
		ActionSnapshot longer = action(TRACK_MAIN, 1.0D, 20, 10);
		CameraContext scaledContext = context(CameraContext.Mode.BACK, longer, 10.0D, TRACK_MAIN, Vec3.ZERO, 0.0D, 0.0D);
		CameraSample scaled = runtime.frame(scaledContext, 50.0D, 0.016D, 1.0D);
		approx(scaled.getYaw(), 5.0D, "action duration ratio mapping");
		CameraContext frozenContext = context(CameraContext.Mode.BACK, active, 5.0D, TRACK_MAIN, Vec3.ZERO, 0.0D, 0.0D);
		CameraSample frozen = runtime.frame(frozenContext, 50.5D, 0.016D, 1.0D);
		approx(frozen.getYaw(), half.getYaw(), "frozen action time holds pose");
		CameraContext clampedContext = context(CameraContext.Mode.BACK, active, 99.0D, TRACK_MAIN, Vec3.ZERO, 0.0D, 0.0D);
		CameraSample clamped = runtime.frame(clampedContext, 51.0D, 0.016D, 1.0D);
		approx(clamped.getYaw(), 5.0D, "action time clamps to track end");
		CameraContext override = context(CameraContext.Mode.BACK, active, 5.0D, TRACK_MAIN, Vec3.ZERO, 0.0D, 0.0D);
		CameraSample overrideSample = runtime.frame(override.withTrack(null), 51.0D, 0.016D, 1.0D);
		approx(overrideSample.getYaw(), 2.5D, "context fallback to action camera track");
	}

	private static void testOneShotTracks() {
		CameraRuntime runtime = new CameraRuntime();
		CameraApi.TrackHandle invalid = runtime.playTrack(id("missing_once"), 1.0D, 100.0D);
		check(invalid.getToken() == 0L && !runtime.isTrackHandleValid(invalid.getToken()), "missing one-shot invalid");
		check(runtime.playTrack(TRACK_ONCE, Double.NaN, 100.0D).getToken() == 0L, "non finite strength rejected");
		check(runtime.playTrack(TRACK_ONCE, 0.0D, 100.0D).getToken() == 0L, "zero strength rejected");
		CameraApi.TrackHandle handle = runtime.playTrack(TRACK_ONCE, 0.5D, 100.0D);
		check(handle.getToken() != 0L && runtime.isTrackHandleValid(handle.getToken()), "one-shot handle valid");
		check(runtime.isTrackActive(TRACK_ONCE) && runtime.hasActiveTracks(), "one-shot active queries");
		CameraContext context = context(CameraContext.Mode.BACK, ActionSnapshot.NONE, 0.0D, null, Vec3.ZERO, 0.0D, 0.0D);
		CameraSample start = runtime.frame(context, 100.0D, 0.016D, 1.0D);
		approx(start.getYaw(), 0.0D, "one-shot starts at zero");
		CameraSample middle = runtime.frame(context, 100.25D, 0.016D, 1.0D);
		approx(middle.getYaw(), 2.5D, "one-shot real seconds to ticks");
		CameraApi.TrackHandle second = runtime.playTrack(TRACK_ONCE, 1.0D, 100.25D);
		CameraSample sum = runtime.frame(context, 100.25D, 0.016D, 1.0D);
		approx(sum.getYaw(), 2.5D, "second one-shot at zero offset");
		check(runtime.stopTrack(handle), "stop one-shot by handle");
		check(!runtime.isTrackHandleValid(handle.getToken()), "stopped handle invalid");
		check(runtime.isTrackActive(TRACK_ONCE), "second one-shot still active");
		check(runtime.stopTrack(TRACK_ONCE), "stop one-shot by id");
		check(!runtime.isTrackActive(TRACK_ONCE) && !runtime.hasActiveTracks(), "all one-shots stopped");
		check(runtime.frame(context, 100.25D, 0.016D, 1.0D).finite(), "neutral frame finite");
		CameraApi.TrackHandle expiring = runtime.playTrack(TRACK_ONCE, 1.0D, 200.0D);
		check(runtime.isTrackHandleValid(expiring.getToken()), "expiring handle starts valid");
		runtime.frame(context, 200.4D, 0.016D, 1.0D);
		check(runtime.isTrackHandleValid(expiring.getToken()), "one-shot active before duration");
		runtime.frame(context, 200.5D, 0.016D, 1.0D);
		check(!runtime.isTrackHandleValid(expiring.getToken()), "one-shot expires at duration");
		CameraApi.TrackHandle cleared = runtime.playTrack(TRACK_ONCE, 1.0D, 300.0D);
		runtime.clear();
		check(!runtime.isTrackHandleValid(cleared.getToken()) && !runtime.hasActiveTracks(), "clear invalidates one-shot");
	}

	private static void testFirstPersonAndFront() {
		CameraRuntime runtime = new CameraRuntime();
		ActionSnapshot third = action(TRACK_THIRD, 1.0D, 10, 0);
		ActionSnapshot first = action(TRACK_FIRST, 1.0D, 10, 0);
		CameraContext back = context(CameraContext.Mode.BACK, third, 0.0D, TRACK_THIRD, Vec3.ZERO, 0.0D, 0.0D);
		CameraSample backSample = runtime.frame(back, 1.0D, 0.016D, 1.0D);
		approx(backSample.getYaw(), 20.0D, "third person track yaw");
		approx(backSample.getPivot().x, 1.0D, "third person pivot");
		approx(backSample.getBoom(), 2.0D, "third person boom");
		CameraContext firstThird = context(CameraContext.Mode.FIRST_PERSON, third, 0.0D, TRACK_THIRD, Vec3.ZERO, 0.0D, 0.0D);
		CameraSample ignored = runtime.frame(firstThird, 1.0D, 0.016D, 1.0D);
		check(isNeutral(ignored), "third person track ignored in first person");
		CameraContext firstAllowed = context(CameraContext.Mode.FIRST_PERSON, first, 0.0D, TRACK_FIRST, Vec3.ZERO, 0.0D, 0.0D);
		CameraSample landed = runtime.frame(firstAllowed, 1.0D, 0.016D, 1.0D);
		approx(landed.getYaw(), 2.0D, "first person track yaw limited");
		approx(landed.getFovOffset(), 0.0D, "first person track fov stripped");
		approx(landed.getPivot().length(), 0.0D, "first person pivot stripped");
		approx(landed.getBoom(), 0.0D, "first person boom stripped");
		CameraContext front = context(CameraContext.Mode.FRONT, first, 0.0D, TRACK_FIRST, Vec3.ZERO, 0.0D, 0.0D);
		check(isNeutral(runtime.frame(front, 1.0D, 0.016D, 1.0D)), "front camera neutral");
		CameraContext bad = context(CameraContext.Mode.BACK, third, Double.NaN, TRACK_THIRD, Vec3.ZERO, 0.0D, 0.0D);
		CameraSample badSample = runtime.frame(bad, 1.0D, 0.016D, 1.0D);
		approx(badSample.getYaw(), 20.0D, "non finite action time falls back to start");
		check(isNeutral(runtime.frame(null, 1.0D, 0.016D, 1.0D)), "null context neutral");
		check(isNeutral(runtime.frame(back, Double.NaN, 0.016D, 1.0D)), "non finite now neutral");
	}

	private static void testShakesAndPause() throws Exception {
		CameraRuntime runtime = new CameraRuntime();
		CameraContext back = context(CameraContext.Mode.BACK, ActionSnapshot.NONE, 0.0D, null, Vec3.ZERO, 0.0D, 0.0D);
		CameraContext first = context(CameraContext.Mode.FIRST_PERSON, ActionSnapshot.NONE, 0.0D, null, Vec3.ZERO, 0.0D, 0.0D);
		long before = System.nanoTime();
		runtime.receive(id("src"), SHAKE_BACK, null, 0.5D, true);
		check(runtime.hasActiveShakes() && runtime.active(ActionSnapshot.NONE), "shake activates runtime");
		double start = runtime.nowSeconds();
		CameraSample sample = runtime.frame(back, start + 0.02D, 0.016D, 1.0D);
		check(!isNeutral(sample), "back shake contributes sample");
		check(isNeutral(runtime.frame(first, start + 0.02D, 0.016D, 1.0D)), "back shake ignored in first person");
		check(isNeutral(runtime.frame(back, start + 0.02D, 0.016D, 0.0D)), "zero shake strength neutral");
		runtime.receive(id("src_first"), SHAKE_FIRST, null, 0.5D, false);
		double firstStart = runtime.nowSeconds();
		boolean firstShakeVisible = false;
		CameraSample firstOnly = CameraSample.NEUTRAL;
		for (int step = 1; step <= 6; step++) {
			firstOnly = runtime.frame(first, firstStart + step * 0.015D, 0.016D, 1.0D);
			if (!isNeutral(firstOnly)) {
				firstShakeVisible = true;
			}
		}
		check(firstShakeVisible, "first person shake contributes roll");
		approx(firstOnly.getPivot().length(), 0.0D, "first person shake pivot zero");
		runtime.frame(back, runtime.nowSeconds() + 1.0D, 0.016D, 1.0D);
		check(!runtime.hasActiveShakes(), "shakes expire after duration");
		runtime.receive(null, SHAKE_BACK, Vec3.ZERO, 0.5D, false);
		check(runtime.hasActiveShakes(), "null source falls back to preset");
		runtime.clear();
		check(!runtime.hasActiveShakes(), "clear removes shakes");
		runtime.pause(true);
		double pausedA = runtime.nowSeconds();
		Thread.sleep(12L);
		double pausedB = runtime.nowSeconds();
		check(pausedA == pausedB && runtime.isPaused(), "runtime now frozen while paused");
		CameraApi.TrackHandle pausedTrack = runtime.playTrack(TRACK_ONCE, 1.0D, pausedA);
		check(runtime.isTrackHandleValid(pausedTrack.getToken()), "one-shot can enqueue while paused");
		check(isNeutral(runtime.frame(back, pausedA + 0.1D, 0.016D, 1.0D)), "frame neutral while paused");
		runtime.pause(false);
		double afterResume = runtime.nowSeconds();
		check(afterResume >= pausedA && !runtime.isPaused(), "resume clock advances");
		CameraSample resumed = runtime.frame(back, pausedA + 0.25D, 0.016D, 1.0D);
		approx(resumed.getYaw(), 5.0D, "one-shot progresses after resume");
		runtime.clear();
	}

	private static void testFocusAndAngles() {
		CameraRuntime runtime = new CameraRuntime();
		CameraTrackDefinition track = CameraRegistry.getTrack(TRACK_MAIN);
		check(track != null, "registered track lookup");
		CameraApi.FocusHandle invalidTarget = runtime.focus(null, 1.0D);
		check(invalidTarget.getToken() == 0L, "null focus target invalid");
		CameraApi.FocusHandle nanWeight = runtime.focus(new Vec3(0.0D, 0.0D, 10.0D), Double.NaN);
		check(nanWeight.getToken() == 0L, "non finite focus weight invalid");
		CameraApi.FocusHandle forward = runtime.focus(new Vec3(0.0D, 0.0D, 10.0D), 1.0D);
		check(runtime.isFocusHandleValid(forward.getToken()) && runtime.active(ActionSnapshot.NONE), "focus activates runtime");
		CameraContext yawTrack = context(CameraContext.Mode.BACK, ActionSnapshot.NONE, 0.0D, null, Vec3.ZERO, 0.0D, 0.0D);
		CameraSample focusSample = runtime.frame(yawTrack, 1.0D, 0.016D, 1.0D);
		approx(focusSample.getYaw(), 0.0D, "focus forward yaw offset zero");
		approx(focusSample.getPitch(), 0.0D, "focus forward pitch offset zero");
		check(runtime.clearFocus(forward) && !runtime.isFocusHandleValid(forward.getToken()), "clear focus invalidates handle");
		CameraApi.FocusHandle right = runtime.focus(new Vec3(10.0D, 0.0D, 0.0D), 0.5D);
		CameraSample half = runtime.frame(yawTrack, 1.0D, 0.016D, 1.0D);
		approx(half.getYaw(), -45.0D, "focus right half weight yaw");
		CameraContext offsetContext = context(CameraContext.Mode.BACK, action(TRACK_MAIN, 1.0D, 10, 0), 10.0D, TRACK_MAIN, Vec3.ZERO, 0.0D, 0.0D);
		CameraSample blended = runtime.frame(offsetContext, 1.0D, 0.016D, 1.0D);
		approx(blended.getYaw(), -40.0D, "focus blends with track yaw");
		runtime.clearFocus(right);
		CameraApi.FocusHandle up = runtime.focus(new Vec3(0.0D, 10.0D, 10.0D), 0.5D);
		CameraSample upSample = runtime.frame(yawTrack, 1.0D, 0.016D, 1.0D);
		approx(upSample.getPitch(), -22.5D, "focus upward half weight pitch");
		runtime.clearFocus(up);
		CameraApi.AngleHandle invalidAngles = runtime.limitAngles(5.0D, 1.0D, -10.0D, 10.0D);
		check(invalidAngles.getToken() == 0L, "reversed angle limit invalid");
		CameraApi.AngleHandle nanAngles = runtime.limitAngles(Double.NaN, 1.0D, -10.0D, 10.0D);
		check(nanAngles.getToken() == 0L, "non finite angle limit invalid");
		CameraApi.AngleHandle limit = runtime.limitAngles(-15.0D, 15.0D, -10.0D, 10.0D);
		check(runtime.isAngleHandleValid(limit.getToken()), "angle limit handle valid");
		CameraContext extreme = new CameraContext(null, 0.0D, ActionSnapshot.NONE, 0.0D, null, false, true, true, 0,
				0.0D, CameraContext.Mode.BACK, Vec3.ZERO, 0.0D, 70.0D, Set.of(), Set.of());
		CameraSample limited = runtime.frame(extreme, 1.0D, 0.016D, 1.0D);
		approx(limited.getYaw(), 0.0D, "angle limit neutral yaw stays zero");
		approx(limited.getPitch(), 0.0D, "angle limit neutral pitch stays zero");
		runtime.clearAngleLimit(limit);
		CameraApi.AngleHandle narrow = runtime.limitAngles(-3.0D, 3.0D, -2.0D, 2.0D);
		CameraApi.FocusHandle rightFull = runtime.focus(new Vec3(10.0D, 0.0D, 0.0D), 1.0D);
		CameraSample clamped = runtime.frame(extreme, 1.0D, 0.016D, 1.0D);
		approx(clamped.getYaw(), -3.0D, "angle limit clamps focus yaw");
		runtime.clearAngleLimit(narrow);
		runtime.clearFocus(rightFull);
		CameraApi.FocusHandle rightAgain = runtime.focus(new Vec3(10.0D, 0.0D, 0.0D), 1.0D);
		check(!isNeutral(runtime.frame(extreme, 1.0D, 0.016D, 1.0D)), "focus non-neutral without limit");
		runtime.clearFocus(rightAgain);
		CameraApi.AngleHandle positiveYaw = runtime.limitAngles(10.0D, 20.0D, -5.0D, 5.0D);
		CameraSample posed = runtime.frame(extreme, 1.0D, 0.016D, 1.0D);
		approx(posed.getYaw(), 10.0D, "angle limit can impose minimum offset");
		runtime.clearAngleLimit(positiveYaw);
		runtime.clear();
	}

	private static void testRevisionCleanup() {
		CameraRuntime runtime = new CameraRuntime();
		CameraApi.TrackHandle track = runtime.playTrack(TRACK_ONCE, 1.0D, 10.0D);
		CameraApi.FocusHandle focus = runtime.focus(new Vec3(0.0D, 0.0D, 10.0D), 1.0D);
		CameraApi.AngleHandle limit = runtime.limitAngles(-5.0D, 5.0D, -5.0D, 5.0D);
		runtime.receive(id("revision_src"), SHAKE_BACK, null, 0.5D, false);
		check(runtime.isTrackHandleValid(track.getToken()) && runtime.isFocusHandleValid(focus.getToken())
				&& runtime.isAngleHandleValid(limit.getToken()) && runtime.hasActiveShakes(), "transients before reload");
		CameraRegistry.reload(Map.of(), Map.of());
		check(!runtime.isTrackHandleValid(track.getToken()), "revision invalidates track handle");
		check(!runtime.isFocusHandleValid(focus.getToken()), "revision invalidates focus handle");
		check(!runtime.isAngleHandleValid(limit.getToken()), "revision invalidates angle handle");
		check(!runtime.hasActiveShakes() && !runtime.hasActiveTracks(), "revision clears transients");
		CameraContext context = context(CameraContext.Mode.BACK, ActionSnapshot.NONE, 0.0D, null, Vec3.ZERO, 0.0D, 0.0D);
		check(isNeutral(runtime.frame(context, 10.0D, 0.016D, 1.0D)), "revision frame neutral");
		CameraApi.TrackHandle afterReload = runtime.playTrack(TRACK_ONCE, 1.0D, 20.0D);
		check(runtime.isTrackHandleValid(afterReload.getToken()), "code tracks survive client reload");
		runtime.clear();
	}

	private static void testBinding() {
		CameraApi.clear();
		ActionSnapshot action = action(null, 1.0, 20, 10);
		check(CameraApi.bindAction(action, TRACK_MAIN, 0.5), "bind active action");
		check(CameraApi.active(action), "bound action activates camera");
		CameraContext context = context(CameraContext.Mode.BACK, action, 10.0, null, Vec3.ZERO, 0.0, 0.0);
		CameraSample sample = CameraApi.frame(context, 1.0, 0.02, 1.0);
		approx(sample.getYaw(), 2.5, "binding strength and timeline");
		check(CameraApi.snapshot() == sample, "snapshot reuses immutable sample");
		check(!CameraApi.active(ActionSnapshot.NONE), "cancel removes binding");
		check(!CameraApi.active(action), "old binding cannot return");
		check(isNeutral(CameraApi.snapshot()), "idle snapshot cleared");
		check(!CameraApi.bindAction(ActionSnapshot.NONE, TRACK_MAIN, 1.0), "cannot bind idle action");
		CameraRuntime local = new CameraRuntime();
		CameraApi.FocusHandle focus = local.focus(new Vec3(1.0, 0.0, 0.0), 1.0);
		check(focus.isValid() && !CameraApi.clearFocus(focus), "handle belongs to its own runtime");
		check(focus.cancel() && !focus.isValid(), "handle cancels its own runtime");
	}

	private static void testModifiers() {
		CameraRuntime runtime = new CameraRuntime();
		List<String> order = new ArrayList<>();
		CameraSample nan = new CameraSample(Vec3.ZERO, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, Double.NaN, 0.0D, 1.0D);
		CameraRegistry.registerModifier(new TestModifier(id("mod_low"), 0, new CameraSample(Vec3.ZERO, 0.0D, 0.0D,
				0.0D, 0.0D, 0.0D, 2.0D, 0.0D, 1.0D), false, order));
		CameraRegistry.registerModifier(new TestModifier(id("mod_high"), 10, new CameraSample(new Vec3(1.0D, 0.0D, 0.0D),
				0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 5.0D, 0.0D, 1.0D), false, order));
		CameraRegistry.registerModifier(new TestModifier(id("mod_throw"), 5, CameraSample.NEUTRAL, true, order));
		CameraRegistry.registerModifier(new TestModifier(id("mod_nan"), 7, nan, false, order));
		CameraContext context = context(CameraContext.Mode.BACK, ActionSnapshot.NONE, 0.0D, null, Vec3.ZERO, 0.0D, 0.0D);
		CameraSample result = runtime.frame(context, 1.0D, 0.016D, 1.0D);
		testModifierOrder(order);
		approx(result.getYaw(), 7.0D, "modifiers contributions merge");
		approx(result.getPivot().x, 1.0D, "modifier pivot contribution merges");
		check(result.finite(), "modifier result finite");
		check(runtime.active(ActionSnapshot.NONE), "registered modifiers keep runtime active");
		CameraContext first = context(CameraContext.Mode.FIRST_PERSON, ActionSnapshot.NONE, 0.0D, null, Vec3.ZERO, 0.0D, 0.0D);
		CameraSample firstResult = runtime.frame(first, 1.0D, 0.016D, 1.0D);
		check(isNeutral(firstResult), "ordinary modifier disabled in first person");
	}

	private static void testModifierOrder(List<String> order) {
		check(order.size() == 4, "modifier execution count per frame");
		check("mod_high".equals(order.get(0)) && "mod_nan".equals(order.get(1)), "priority descending order");
		check("mod_throw".equals(order.get(2)) && "mod_low".equals(order.get(3)), "lower priority order");
		order.clear();
		CameraRuntime runtime = new CameraRuntime();
		CameraContext context = context(CameraContext.Mode.BACK, ActionSnapshot.NONE, 0.0D, null, Vec3.ZERO, 0.0D, 0.0D);
		runtime.frame(context, 2.0D, 0.016D, 0.0D);
		check(order.size() == 4, "modifier count after clear order");
		check("mod_high".equals(order.get(0)) && "mod_nan".equals(order.get(1)) && "mod_throw".equals(order.get(2))
				&& "mod_low".equals(order.get(3)), "stable priority order repeated");
	}

	private static CameraContext context(CameraContext.Mode mode, ActionSnapshot action, double actionTime,
			ResourceLocation trackId, Vec3 position, double yaw, double pitch) {
		return new CameraContext(null, 0.0D, action, actionTime, trackId, false, true, true, 0, pitch, mode,
				position, yaw, 70.0D, Set.of(), Set.of());
	}

	private static ActionSnapshot action(ResourceLocation trackId, double strength, int duration, int tick) {
		return new ActionSnapshot(true, 1, UUID.randomUUID(), id("move"), 1L, tick, duration, 0, ActionPhase.ACTIVE,
				null, 0, 0, 0, false, false, null, null, false, trackId, strength, Set.of());
	}

	private static com.google.gson.JsonObject json(String raw) {
		return JsonParser.parseString(raw).getAsJsonObject();
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("camera_runtime_test", path);
	}

	private static boolean isNeutral(CameraSample sample) {
		return sample != null && sample.getPivot().lengthSqr() == 0.0D && sample.getBoom() == 0.0D
				&& sample.getFovOffset() == 0.0D && sample.getFovWeight() == 0.0D && sample.getRoll() == 0.0D
				&& sample.getYaw() == 0.0D && sample.getPitch() == 0.0D && sample.getDamping() == 1.0D;
	}

	private static void approx(double actual, double expected, String label) {
		if (!Double.isFinite(actual) || Math.abs(actual - expected) > 0.0001D) {
			throw new AssertionError(label + ": " + actual + " != " + expected);
		}
		checks++;
	}

	private static void check(boolean condition, String label) {
		if (!condition) {
			throw new AssertionError(label);
		}
		checks++;
	}

	private static class TestModifier implements CameraModifier {
		private final ResourceLocation id;
		private final int priority;
		private final CameraSample contribution;
		private final boolean fail;
		private final List<String> order;

		// 保存测试修正器参数与调用顺序表
		private TestModifier(ResourceLocation id, int priority, CameraSample contribution, boolean fail,
				List<String> order) {
			this.id = id;
			this.priority = priority;
			this.contribution = contribution;
			this.fail = fail;
			this.order = order;
		}

		// 返回修正器唯一标识
		@Override
		public ResourceLocation getId() {
			return id;
		}

		// 返回修正器优先级
		@Override
		public int getPriority() {
			return priority;
		}

		// 记录调用并返回固定贡献或抛出异常
		@Override
		public CameraSample apply(CameraContext context, CameraSample current) {
			order.add(id.getPath());
			if (fail) {
				throw new IllegalStateException("modifier test failure");
			}
			return contribution;
		}
	}
}