package dev.celestiacraft.motion_value.api.action;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

public class MotionTest {
	private static int checks;

	public static void main(String[] args) {
		testConfigValidation();
		testDefaultConfigOverrides();
		testInputDirectionAndTimeout();
		testAccelerationAndFlags();
		testGravity();
		testTurning();
		testRootMotionAndDisplacement();
		testRootYawAndFacing();
		testHitStopFreezeAndInvulnerability();
		testEndInterruptAndCleanup();
		testAttachment();
		testLockMoveAndInheritance();
		System.out.println("Motion checks passed: " + checks);
	}

	// 验证 motion 配置的合法与非法字段
	private static void testConfigValidation() {
		MotionControl.validate(json("{}"), 10);
		checks++;
		String full = "{\"speed\":0.25,\"acceleration\":0.05,\"deceleration\":0.1,\"turn_rate\":30,"
				+ "\"lock_move\":true,\"lock_turn\":false,\"face_input\":true,\"shift_multiplier\":0.5,"
				+ "\"control_multiplier\":1.5,\"gravity\":false,"
				+ "\"root_motion\":[{\"tick\":0,\"forward\":0,\"yaw\":0},{\"tick\":10,\"forward\":3,\"yaw\":90}],"
				+ "\"displacement\":{\"forward\":1,\"start\":0,\"end\":5,\"easing\":\"smooth\"},"
				+ "\"invulnerable\":{\"start\":1,\"end\":4},"
				+ "\"attach\":{\"range\":3.5,\"angle\":60,\"offset\":{\"forward\":0.5,\"up\":0.2},"
				+ "\"part\":\"somatics_core:head\",\"start\":0,\"end\":10,\"max_distance\":6,\"face_target\":true}}";
		MotionConfig config = MotionConfig.parse(json(full), 10, MotionConfig.defaults());
		check(close(config.speed, 0.25D) && close(config.acceleration, 0.05D) && close(config.deceleration, 0.1D),
				"movement numbers parsed");
		check(close(config.turnRate, 30.0D) && close(config.shiftMultiplier, 0.5D)
				&& close(config.controlMultiplier, 1.5D), "turn and multipliers parsed");
		check(config.lockMove && !config.lockTurn && config.faceInput && !config.gravity, "flags parsed");
		check(config.rootMotion != null && config.rootMotion.hasYaw && config.hasYawKeys(), "root yaw parsed");
		check(close(config.rootMotion.offsetAt(5.0D).z, 1.5D), "root linear sample midpoint");
		check(close(config.rootMotion.yawAt(5.0D), 45.0D), "root yaw sample midpoint");
		check(config.displacement != null && "smooth".equals(config.displacement.easing), "easing parsed");
		check(close(config.displacement.offsetAt(2.5D).z, 0.5D), "displacement smooth midpoint");
		check(config.invulnerable != null && config.invulnerable.contains(1) && config.invulnerable.contains(3)
				&& !config.invulnerable.contains(0) && !config.invulnerable.contains(4), "invulnerable window");
		check(config.attach != null && close(config.attach.range, 3.5D) && close(config.attach.angle, 60.0D),
				"attach range and angle");
		check(close(config.attach.offset.x, 0.0D) && close(config.attach.offset.y, 0.2D)
				&& close(config.attach.offset.z, 0.5D), "attach offset axes");
		check(config.attach.contains(0) && config.attach.contains(9) && !config.attach.contains(10),
				"attach window");
		check(MotionConfig.parse(json("{\"root_motion\":[]}"), 10, MotionConfig.defaults()).rootMotion == null,
				"empty root motion ignored");
		expectInvalid("{\"bogus\":1}", 10, "unknown field");
		expectInvalid("{\"speed\":-0.1}", 10, "negative speed");
		expectInvalid("{\"lock_move\":1}", 10, "non boolean flag");
		expectInvalid("{\"root_motion\":{}}", 10, "root not array");
		expectInvalid("{\"root_motion\":[{\"tick\":1}]}", 10, "root not starting at 0");
		expectInvalid("{\"root_motion\":[{\"tick\":0},{\"tick\":2},{\"tick\":2}]}", 10, "root duplicate tick");
		expectInvalid("{\"root_motion\":[{\"tick\":0},{\"tick\":11}]}", 10, "root outside duration");
		expectInvalid("{\"root_motion\":[{\"tick\":0,\"x\":1}]}", 10, "root unknown field");
		expectInvalid("{\"displacement\":{\"forward\":1,\"start\":5,\"end\":5}}", 10, "empty displacement window");
		expectInvalid("{\"displacement\":{\"forward\":1,\"start\":0,\"end\":11}}", 10, "displacement outside duration");
		expectInvalid("{\"displacement\":{\"forward\":1,\"easing\":\"bounce\"}}", 10, "unknown easing");
		expectInvalid("{\"invulnerable\":{\"start\":4,\"end\":4}}", 10, "empty invulnerable window");
		expectInvalid("{\"invulnerable\":{\"start\":0,\"end\":11}}", 10, "invulnerable outside duration");
		expectInvalid("{\"attach\":{\"range\":0}}", 10, "attach zero range");
		expectInvalid("{\"attach\":{\"angle\":181}}", 10, "attach angle out of range");
		expectInvalid("{\"attach\":{\"part\":\"BAD PART!\"}}", 10, "invalid attach part");
		expectInvalid("{\"attach\":{\"start\":5,\"end\":5}}", 10, "empty attach window");
		expectInvalid("{\"attach\":{\"max_distance\":0}}", 10, "attach zero max distance");
		expectInvalid("{}", 0, "non positive duration");
	}

	// 验证默认配置继承与部分覆盖
	private static void testDefaultConfigOverrides() {
		MotionConfig base = MotionConfig.parse(json("{\"speed\":0.2,\"turn_rate\":20}"), Integer.MAX_VALUE,
				MotionConfig.defaults());
		check(close(base.speed, 0.2D) && close(base.turnRate, 20.0D) && close(base.acceleration, 0.02D)
				&& !base.faceInput && base.gravity, "strafe preserves camera by default");
		MotionConfig merged = MotionConfig.parse(json("{\"turn_rate\":30}"), Integer.MAX_VALUE, base);
		check(close(merged.speed, 0.2D) && close(merged.turnRate, 30.0D), "partial configure keeps prior fields");
		MotionCore core = new MotionCore();
		core.setDefaultConfig(base);
		check(close(core.getDefaultConfig().speed, 0.2D), "core stores default config");
	}

	// 验证方向符号归一超时与归零
	private static void testInputDirectionAndTimeout() {
		MotionCore core = new MotionCore();
		core.setDefaultConfig(parseConfig("{\"speed\":0.2,\"acceleration\":1.0,\"deceleration\":0.5,"
				+ "\"gravity\":false,\"face_input\":false,\"turn_rate\":360}", Integer.MAX_VALUE));
		UUID id = new UUID(1L, 1L);
		check(core.accept(id, 0.0F, 1.0F, false, false, 0.0F, 0L), "accept forward");
		MotionState state = core.state(id);
		check(close(state.wishX, 0.0D) && close(state.wishZ, 1.0D), "W positive forward at yaw 0");
		core.accept(id, 1.0F, 0.0F, false, false, 0.0F, 0L);
		check(close(state.wishX, 1.0D) && close(state.wishZ, 0.0D), "A positive strafe at yaw 0");
		core.accept(id, 0.0F, 1.0F, false, false, 90.0F, 0L);
		check(close(state.wishX, -1.0D) && close(state.wishZ, 0.0D), "forward at yaw 90");
		core.accept(id, 1.0F, 0.0F, false, false, 90.0F, 0L);
		check(close(state.wishX, 0.0D) && close(state.wishZ, 1.0D), "strafe left at yaw 90");
		core.accept(id, 1.0F, 1.0F, false, false, 0.0F, 0L);
		check(close(Math.sqrt(state.wishX * state.wishX + state.wishZ * state.wishZ), 1.0D), "diagonal normalized");
		check(close(state.strafe, Math.sqrt(0.5D)) && close(state.forward, Math.sqrt(0.5D)), "diagonal local axis");
		core.accept(id, 5.0F, 0.0F, false, false, 0.0F, 0L);
		check(close(state.strafe, 1.0D) && close(state.wishX, 1.0D), "positive axis clamped");
		core.accept(id, 0.0F, -5.0F, false, false, 0.0F, 0L);
		check(close(state.forward, -1.0D) && close(state.wishZ, -1.0D), "negative axis clamped");
		UUID timeoutId = new UUID(2L, 1L);
		long timeout = MotionControl.INPUT_TIMEOUT_TICKS;
		core.accept(timeoutId, 0.0F, 1.0F, true, false, 0.0F, 10L);
		MotionOutput out = core.tick(timeoutId, 10L, 0.0F, false, 0L, ActionPhase.IDLE, 0, true);
		check(close(out.velocityZ, 0.2D) && close(out.deltaZ, 0.2D), "fresh input moves at speed");
		out = core.tick(timeoutId, 10L + timeout - 1L, 0.0F, false, 0L, ActionPhase.IDLE, 0, true);
		check(close(out.velocityZ, 0.2D) && close(out.deltaZ, 0.2D), "input stays valid within timeout");
		out = core.tick(timeoutId, 10L + timeout, 0.0F, false, 0L, ActionPhase.IDLE, 0, true);
		MotionState expired = core.state(timeoutId);
		check(!expired.accepted && !expired.hasDirection && expired.strafe == 0.0F && expired.forward == 0.0F
				&& !expired.shift && !expired.control && close(out.deltaZ, 0.0D) && close(out.velocityZ, 0.0D),
				"timeout zeroes input and snaps deceleration");
		MotionCore slowing = new MotionCore();
		slowing.setDefaultConfig(parseConfig("{\"speed\":0.2,\"acceleration\":1.0,\"deceleration\":0.1,"
				+ "\"gravity\":false,\"face_input\":false}", Integer.MAX_VALUE));
		UUID slowId = new UUID(3L, 1L);
		slowing.accept(slowId, 0.0F, 1.0F, false, false, 0.0F, 0L);
		check(close(slowing.tick(slowId, 0L, 0.0F, false, 0L, ActionPhase.IDLE, 0, true).velocityZ, 0.2D),
				"reached full speed");
		slowing.tick(slowId, timeout - 1L, 0.0F, false, 0L, ActionPhase.IDLE, 0, true);
		MotionOutput slow = slowing.tick(slowId, timeout, 0.0F, false, 0L, ActionPhase.IDLE, 0, true);
		check(close(slow.velocityZ, 0.1D) && close(slow.deltaZ, 0.1D), "deceleration step one");
		slow = slowing.tick(slowId, timeout + 1L, 0.0F, false, 0L, ActionPhase.IDLE, 0, true);
		check(close(slow.velocityZ, 0.0D) && close(slow.deltaZ, 0.0D), "deceleration reaches zero");
	}

	// 验证加减速步进与修饰键倍率
	private static void testAccelerationAndFlags() {
		MotionCore core = new MotionCore();
		core.setDefaultConfig(parseConfig("{\"speed\":0.2,\"acceleration\":0.05,\"deceleration\":0.1,"
				+ "\"gravity\":false,\"face_input\":false,\"shift_multiplier\":0.5,"
				+ "\"control_multiplier\":0.25}", Integer.MAX_VALUE));
		UUID id = new UUID(4L, 1L);
		double[] expected = {0.05D, 0.10D, 0.15D, 0.20D, 0.20D};
		for (int tick = 0; tick < expected.length; tick++) {
			core.accept(id, 0.0F, 1.0F, false, false, 0.0F, tick);
			MotionOutput out = core.tick(id, tick, 0.0F, false, 0L, ActionPhase.IDLE, 0, true);
			check(close(out.velocityZ, expected[tick]) && close(out.deltaZ, expected[tick]),
					"acceleration step " + tick);
		}
		core.accept(id, 0.0F, 1.0F, true, false, 0.0F, 5L);
		MotionOutput shift = core.tick(id, 5L, 0.0F, false, 0L, ActionPhase.IDLE, 0, true);
		check(close(shift.velocityZ, 0.15D) && close(shift.deltaZ, 0.15D), "shift decelerates to half speed");
		core.accept(id, 0.0F, 1.0F, true, false, 0.0F, 6L);
		shift = core.tick(id, 6L, 0.0F, false, 0L, ActionPhase.IDLE, 0, true);
		check(close(shift.velocityZ, 0.10D), "shift speed reached");
		MotionCore flags = new MotionCore();
		flags.setDefaultConfig(parseConfig("{\"speed\":0.2,\"acceleration\":1.0,\"deceleration\":1.0,"
				+ "\"gravity\":false,\"face_input\":false,\"shift_multiplier\":0.5,"
				+ "\"control_multiplier\":0.25}", Integer.MAX_VALUE));
		UUID flagId = new UUID(5L, 1L);
		flags.accept(flagId, 0.0F, 1.0F, false, true, 0.0F, 0L);
		check(close(flags.tick(flagId, 0L, 0.0F, false, 0L, ActionPhase.IDLE, 0, true).velocityZ, 0.05D),
				"control multiplier");
		flags.accept(flagId, 0.0F, 1.0F, true, true, 0.0F, 1L);
		check(close(flags.tick(flagId, 1L, 0.0F, false, 0L, ActionPhase.IDLE, 0, true).velocityZ, 0.025D),
				"both multipliers combine");
		flags.accept(flagId, 0.0F, 1.0F, true, false, 0.0F, 2L);
		check(close(flags.tick(flagId, 2L, 0.0F, false, 0L, ActionPhase.IDLE, 0, true).velocityZ, 0.10D),
				"shift multiplier only");
		flags.accept(flagId, 1.0F, 1.0F, false, false, 0.0F, 3L);
		MotionOutput diagonal = flags.tick(flagId, 3L, 0.0F, false, 0L, ActionPhase.IDLE, 0, true);
		check(close(diagonal.velocityX * diagonal.velocityX + diagonal.velocityZ * diagonal.velocityZ, 0.04D),
				"diagonal speed magnitude preserved");
	}

	// 验证简化重力与落地归零
	private static void testGravity() {
		MotionCore core = new MotionCore();
		core.setDefaultConfig(parseConfig("{\"speed\":0,\"gravity\":true,\"face_input\":false}", Integer.MAX_VALUE));
		UUID id = new UUID(6L, 1L);
		core.accept(id, 0.0F, 0.0F, false, false, 0.0F, 0L);
		check(close(core.tick(id, 0L, 0.0F, false, 0L, ActionPhase.IDLE, 0, true).deltaY, 0.0D), "grounded zero");
		MotionOutput air = core.tick(id, 1L, 0.0F, false, 0L, ActionPhase.IDLE, 0, false);
		check(close(air.velocityY, -0.0784D) && close(air.deltaY, -0.0784D), "gravity first air tick");
		MotionOutput air2 = core.tick(id, 2L, 0.0F, false, 0L, ActionPhase.IDLE, 0, false);
		check(close(air2.velocityY, -0.155232D) && close(air2.deltaY, -0.155232D), "gravity accelerates");
		MotionOutput land = core.tick(id, 3L, 0.0F, false, 0L, ActionPhase.IDLE, 0, true);
		check(close(land.velocityY, 0.0D) && close(land.deltaY, 0.0D), "landing resets fall speed");
		MotionCore noGravity = new MotionCore();
		noGravity.setDefaultConfig(parseConfig("{\"speed\":0,\"gravity\":false,\"face_input\":false}",
				Integer.MAX_VALUE));
		UUID flat = new UUID(7L, 1L);
		noGravity.accept(flat, 0.0F, 0.0F, false, false, 0.0F, 0L);
		MotionOutput none = noGravity.tick(flat, 1L, 0.0F, false, 0L, ActionPhase.IDLE, 0, false);
		check(close(none.velocityY, 0.0D) && close(none.deltaY, 0.0D), "gravity disabled");
	}

	// 验证转向速度锁向与输入朝向
	private static void testTurning() {
		MotionCore core = new MotionCore();
		core.setDefaultConfig(parseConfig("{\"speed\":0,\"gravity\":false,\"turn_rate\":10,\"face_input\":true}",
				Integer.MAX_VALUE));
		UUID id = new UUID(8L, 1L);
		core.accept(id, 1.0F, 0.0F, false, false, 0.0F, 0L);
		float yaw = 0.0F;
		for (int step = 1; step <= 9; step++) {
			MotionOutput out = core.tick(id, 0L, yaw, false, 0L, ActionPhase.IDLE, 0, true);
			yaw = out.yaw;
			check(out.rotated && close(yaw, -10.0D * step), "turn step " + step);
		}
		MotionOutput capped = core.tick(id, 0L, yaw, false, 0L, ActionPhase.IDLE, 0, true);
		check(close(capped.yaw, -90.0D) && !capped.rotated, "turn stops at desired yaw");
		MotionCore instant = new MotionCore();
		instant.setDefaultConfig(parseConfig("{\"speed\":0,\"gravity\":false,\"turn_rate\":360,"
				+ "\"face_input\":true}", Integer.MAX_VALUE));
		UUID fast = new UUID(9L, 1L);
		instant.accept(fast, 1.0F, 0.0F, false, false, 0.0F, 0L);
		check(close(instant.tick(fast, 0L, 0.0F, false, 0L, ActionPhase.IDLE, 0, true).yaw, -90.0D),
				"instant turn with 360 rate");
		MotionCore locked = new MotionCore();
		locked.setDefaultConfig(parseConfig("{\"speed\":0,\"gravity\":false,\"turn_rate\":360,"
				+ "\"lock_turn\":true,\"face_input\":true}", Integer.MAX_VALUE));
		UUID lockId = new UUID(10L, 1L);
		locked.accept(lockId, 1.0F, 0.0F, false, false, 0.0F, 0L);
		MotionOutput fixed = locked.tick(lockId, 0L, 25.0F, false, 0L, ActionPhase.IDLE, 0, true);
		check(close(fixed.yaw, 25.0D) && !fixed.rotated, "lock_turn keeps yaw");
		locked.startAction(lockId, 88L, 3, parseConfig("{\"lock_turn\":true}", 3), 25.0F);
		MotionOutput turn = locked.tick(lockId, 1L, 70.0F, true, 88L, ActionPhase.ACTIVE, 1, true);
		check(turn.rotated && close(turn.yaw, 25.0D), "action lock restores initial yaw");
		MotionCore noFace = new MotionCore();
		noFace.setDefaultConfig(parseConfig("{\"speed\":0,\"gravity\":false,\"turn_rate\":360,"
				+ "\"face_input\":false}", Integer.MAX_VALUE));
		UUID noFaceId = new UUID(11L, 1L);
		noFace.accept(noFaceId, 1.0F, 0.0F, false, false, 0.0F, 0L);
		check(close(noFace.tick(noFaceId, 0L, 25.0F, false, 0L, ActionPhase.IDLE, 0, true).yaw, 25.0D),
				"face_input false keeps yaw");
	}

	// 验证根运动位移段与末帧补算
	private static void testRootMotionAndDisplacement() {
		MotionCore core = new MotionCore();
		MotionConfig root = parseConfig("{\"root_motion\":[{\"tick\":0,\"forward\":0},"
				+ "{\"tick\":2,\"forward\":2},{\"tick\":4,\"forward\":2}],\"gravity\":false,"
				+ "\"speed\":0,\"face_input\":false,\"turn_rate\":360}", 4);
		UUID id = new UUID(12L, 1L);
		core.startAction(id, 7L, 4, root, 0.0F);
		check(core.state(id).bound && close(core.state(id).appliedTime, 0.0D), "root action bound");
		double[] forward = {1.0D, 1.0D, 0.0D, 0.0D};
		for (int tick = 1; tick <= 4; tick++) {
			MotionOutput out = core.tick(id, tick, 0.0F, true, 7L, ActionPhase.ACTIVE, tick, true);
			check(close(out.deltaZ, forward[tick - 1]) && close(out.deltaX, 0.0D), "root tick " + tick);
		}
		check(close(core.state(id).appliedTime, 4.0D), "root completed time");
		core.endAction(id, 7L, 4);
		check(core.state(id).pending == null, "root fully applied has no pending");
		UUID finalizeId = new UUID(13L, 1L);
		core.startAction(finalizeId, 8L, 4, root, 0.0F);
		MotionOutput first = core.tick(finalizeId, 0L, 0.0F, true, 8L, ActionPhase.ACTIVE, 1, true);
		check(close(first.deltaZ, 1.0D), "finalize first tick applied");
		core.endAction(finalizeId, 8L, 4);
		check(!core.state(finalizeId).bound && core.state(finalizeId).pending != null, "normal end pending");
		MotionOutput tail = core.tick(finalizeId, 1L, 0.0F, false, 0L, ActionPhase.IDLE, 0, true);
		check(close(tail.deltaZ, 1.0D) && core.state(finalizeId).pending == null, "normal end applies tail");
		UUID earlyId = new UUID(26L, 1L);
		core.startAction(earlyId, 30L, 4, root, 0.0F);
		core.tick(earlyId, 0L, 0.0F, true, 30L, ActionPhase.ACTIVE, 1, true);
		core.endAction(earlyId, 30L, 2);
		MotionOutput early = core.tick(earlyId, 1L, 0.0F, false, 0L, ActionPhase.IDLE, 0, true);
		check(close(early.deltaZ, 1.0D) && core.state(earlyId).pending == null, "early finish applies only reached tick");
		MotionOutput earlyAfter = core.tick(earlyId, 2L, 0.0F, false, 0L, ActionPhase.IDLE, 0, true);
		check(close(earlyAfter.deltaZ, 0.0D), "early finish drops later root motion");
		MotionConfig linear = parseConfig("{\"displacement\":{\"forward\":2,\"start\":0,\"end\":4,"
				+ "\"easing\":\"linear\"},\"gravity\":false,\"speed\":0,\"face_input\":false}", 4);
		UUID linearId = new UUID(14L, 1L);
		core.startAction(linearId, 9L, 4, linear, 0.0F);
		for (int tick = 1; tick <= 4; tick++) {
			MotionOutput out = core.tick(linearId, tick, 0.0F, true, 9L, ActionPhase.ACTIVE, tick, true);
			check(close(out.deltaZ, 0.5D), "linear displacement tick " + tick);
		}
		MotionConfig window = parseConfig("{\"displacement\":{\"forward\":2,\"start\":1,\"end\":3,"
				+ "\"easing\":\"smooth\"},\"gravity\":false,\"speed\":0,\"face_input\":false}", 4);
		UUID windowId = new UUID(15L, 1L);
		core.startAction(windowId, 10L, 4, window, 0.0F);
		MotionOutput w0 = core.tick(windowId, 0L, 0.0F, true, 10L, ActionPhase.ACTIVE, 1, true);
		MotionOutput w1 = core.tick(windowId, 1L, 0.0F, true, 10L, ActionPhase.ACTIVE, 2, true);
		MotionOutput w2 = core.tick(windowId, 2L, 0.0F, true, 10L, ActionPhase.ACTIVE, 3, true);
		MotionOutput w3 = core.tick(windowId, 3L, 0.0F, true, 10L, ActionPhase.ACTIVE, 4, true);
		check(close(w0.deltaZ, 0.0D) && close(w1.deltaZ, 1.0D) && close(w2.deltaZ, 1.0D)
				&& close(w3.deltaZ, 0.0D), "displacement window and smooth easing");
		MotionConfig up = parseConfig("{\"root_motion\":[{\"tick\":0,\"side\":0,\"up\":0},"
				+ "{\"tick\":2,\"side\":1,\"up\":2}],\"gravity\":false,\"speed\":0,\"face_input\":false}", 2);
		UUID upId = new UUID(16L, 1L);
		core.startAction(upId, 11L, 2, up, 0.0F);
		MotionOutput u0 = core.tick(upId, 0L, 0.0F, true, 11L, ActionPhase.ACTIVE, 1, true);
		MotionOutput u1 = core.tick(upId, 1L, 0.0F, true, 11L, ActionPhase.ACTIVE, 2, true);
		check(close(u0.deltaX, 0.5D) && close(u0.deltaY, 1.0D) && close(u0.deltaZ, 0.0D), "side up first tick");
		check(close(u1.deltaX, 0.5D) && close(u1.deltaY, 1.0D), "side up second tick");
	}

	// 验证根运动朝向驱动与输入朝向
	private static void testRootYawAndFacing() {
		MotionCore core = new MotionCore();
		MotionConfig yawConfig = parseConfig("{\"root_motion\":[{\"tick\":0,\"forward\":0,\"yaw\":0},"
				+ "{\"tick\":2,\"forward\":2,\"yaw\":90}],\"gravity\":false,\"speed\":0,"
				+ "\"turn_rate\":5,\"face_input\":true}", 2);
		UUID id = new UUID(17L, 1L);
		core.accept(id, 1.0F, 0.0F, false, false, 0.0F, 0L);
		core.startAction(id, 12L, 2, yawConfig, 0.0F);
		MotionOutput first = core.tick(id, 0L, 0.0F, true, 12L, ActionPhase.ACTIVE, 1, true);
		check(close(first.yaw, 45.0D) && first.rotated, "root yaw overrides input turn");
		check(close(first.deltaX, -Math.sqrt(0.5D)) && close(first.deltaZ, Math.sqrt(0.5D)),
				"root delta rotated by sampled yaw");
		MotionOutput second = core.tick(id, 1L, first.yaw, true, 12L, ActionPhase.ACTIVE, 2, true);
		check(close(second.yaw, 90.0D) && close(second.deltaX, -1.0D) && close(second.deltaZ, 0.0D),
				"root yaw end sample");
		MotionCore roll = new MotionCore();
		MotionConfig rollConfig = parseConfig("{\"displacement\":{\"forward\":3,\"start\":0,"
				+ "\"end\":3,\"easing\":\"linear\"},\"lock_move\":true,\"gravity\":false,"
				+ "\"face_input\":true,\"turn_rate\":360}", 3);
		UUID rollId = new UUID(18L, 1L);
		roll.accept(rollId, 1.0F, 0.0F, false, false, 0.0F, 0L);
		roll.startAction(rollId, 13L, 3, rollConfig, 0.0F);
		MotionOutput rollOut = roll.tick(rollId, 0L, 0.0F, true, 13L, ActionPhase.ACTIVE, 1, true);
		check(close(rollOut.yaw, -90.0D) && close(rollOut.deltaX, 1.0D) && close(rollOut.deltaZ, 0.0D),
				"roll faces input and moves along it");
	}

	// 验证卡肉冻结与无敌帧窗口
	private static void testHitStopFreezeAndInvulnerability() {
		MotionCore core = new MotionCore();
		MotionConfig config = parseConfig("{\"root_motion\":[{\"tick\":0,\"forward\":0},"
				+ "{\"tick\":4,\"forward\":4}],\"invulnerable\":{\"start\":1,\"end\":3},"
				+ "\"gravity\":false,\"speed\":0,\"face_input\":false,\"turn_rate\":360,"
				+ "\"lock_move\":true}", 4);
		UUID id = new UUID(19L, 1L);
		core.startAction(id, 11L, 4, config, 0.0F);
		check(!core.isInvulnerable(id), "tick 0 outside invulnerable window");
		MotionOutput first = core.tick(id, 0L, 0.0F, true, 11L, ActionPhase.ACTIVE, 1, true);
		check(close(first.deltaZ, 1.0D) && close(core.state(id).appliedTime, 1.0D) && core.isInvulnerable(id),
				"tick 0 applied and tick 1 protected");
		MotionOutput stop = core.tick(id, 1L, 0.0F, true, 11L, ActionPhase.HIT_STOP, 2, true);
		check(stop.frozen && close(stop.deltaZ, 0.0D) && close(core.state(id).appliedTime, 1.0D)
				&& core.isInvulnerable(id) && core.state(id).actionTick == 1, "hit stop freezes motion");
		MotionOutput stopAgain = core.tick(id, 2L, 0.0F, true, 11L, ActionPhase.HIT_STOP, 2, true);
		check(stopAgain.frozen && close(core.state(id).appliedTime, 1.0D), "hit stop stays frozen");
		MotionOutput resume = core.tick(id, 3L, 0.0F, true, 11L, ActionPhase.ACTIVE, 2, true);
		check(!resume.frozen && close(resume.deltaZ, 1.0D) && close(core.state(id).appliedTime, 2.0D)
				&& core.isInvulnerable(id), "resume applies frozen tick once");
		MotionOutput third = core.tick(id, 4L, 0.0F, true, 11L, ActionPhase.ACTIVE, 3, true);
		check(close(third.deltaZ, 1.0D) && close(core.state(id).appliedTime, 3.0D) && !core.isInvulnerable(id),
				"window ends before tick 3");
		MotionOutput fourth = core.tick(id, 5L, 0.0F, true, 11L, ActionPhase.ACTIVE, 4, true);
		check(close(fourth.deltaZ, 1.0D) && close(core.state(id).appliedTime, 4.0D), "final tick applied");
		core.endAction(id, 11L, 4);
		check(!core.isInvulnerable(id) && core.state(id).pending == null, "end clears protection");
		MotionConfig fromZero = parseConfig("{\"invulnerable\":{\"start\":0,\"end\":2}}", 3);
		UUID zeroId = new UUID(20L, 1L);
		core.startAction(zeroId, 12L, 3, fromZero, 0.0F);
		check(core.isInvulnerable(zeroId), "window from zero protects immediately");
		core.tick(zeroId, 0L, 0.0F, true, 12L, ActionPhase.ACTIVE, 1, true);
		check(core.isInvulnerable(zeroId), "tick 1 protected");
		core.tick(zeroId, 1L, 0.0F, true, 12L, ActionPhase.ACTIVE, 2, true);
		check(!core.isInvulnerable(zeroId), "half-open end excludes tick 2");
		core.endAction(zeroId, 999L, 0);
		check(core.state(zeroId).bound, "wrong instance end ignored");
		core.endAction(zeroId, 12L, 0);
		check(!core.state(zeroId).bound && !core.isInvulnerable(zeroId), "interrupt clears binding");
	}

	// 验证中断丢弃剩余位移与清理入口
	private static void testEndInterruptAndCleanup() {
		MotionCore core = new MotionCore();
		MotionConfig config = parseConfig("{\"root_motion\":[{\"tick\":0,\"forward\":0},"
				+ "{\"tick\":4,\"forward\":4}],\"gravity\":false,\"speed\":0,\"face_input\":false}", 4);
		UUID id = new UUID(21L, 1L);
		core.startAction(id, 14L, 4, config, 0.0F);
		MotionOutput first = core.tick(id, 0L, 0.0F, true, 14L, ActionPhase.ACTIVE, 1, true);
		check(close(first.deltaZ, 1.0D), "interrupt setup first tick");
		core.endAction(id, 14L, 0);
		MotionState state = core.state(id);
		check(!state.bound && state.pending == null && !core.isInvulnerable(id), "interrupt drops pending");
		MotionOutput after = core.tick(id, 1L, 0.0F, false, 0L, ActionPhase.IDLE, 0, true);
		check(close(after.deltaZ, 0.0D), "interrupt leaves no residual root motion");
		UUID free = new UUID(22L, 1L);
		core.setDefaultConfig(parseConfig("{\"speed\":0.2,\"acceleration\":1.0,\"deceleration\":1.0,"
				+ "\"gravity\":false,\"face_input\":false}", Integer.MAX_VALUE));
		core.accept(free, 0.0F, 1.0F, false, false, 0.0F, 0L);
		check(close(core.tick(free, 0L, 0.0F, false, 0L, ActionPhase.IDLE, 0, true).velocityZ, 0.2D),
				"free movement before action");
		core.startAction(free, 15L, 2, config, 0.0F);
		check(close(core.state(free).velocityZ, 0.0D), "action start resets horizontal velocity");
		MotionOutput mismatch = core.tick(free, 1L, 0.0F, false, 0L, ActionPhase.IDLE, 0, true);
		check(!core.state(free).bound && core.state(free).pending == null && close(mismatch.deltaZ, 0.2D),
				"missing snapshot drops root and resumes free move");
		core.clear(free);
		check(core.state(free) == null, "clear removes state");
		UUID other = new UUID(23L, 1L);
		core.accept(other, 0.0F, 1.0F, false, false, 0.0F, 0L);
		core.clearAll();
		check(core.state(other) == null, "clearAll removes states");
	}

	// 验证附着几何锥形筛选与窗口
	private static void testAttachment() {
		Vec3 base = new Vec3(10.0D, 64.0D, 10.0D);
		Vec3 forward = new Vec3(0.0D, 0.5D, 1.0D);
		Vec3 anchored = MotionAttachment.anchor(base, 0.0F, forward);
		check(close(anchored.x, 10.0D) && close(anchored.y, 64.5D) && close(anchored.z, 11.0D),
				"anchor forward at yaw 0");
		Vec3 west = MotionAttachment.anchor(base, 90.0F, forward);
		check(close(west.x, 9.0D) && close(west.y, 64.5D) && close(west.z, 10.0D), "anchor forward at yaw 90");
		Vec3 left = MotionAttachment.anchor(base, 0.0F, new Vec3(1.0D, 0.0D, 0.0D));
		check(close(left.x, 11.0D) && close(left.z, 10.0D), "anchor side offset");
		Vec3 origin = new Vec3(0.0D, 0.0D, 0.0D);
		Vec3 look = new Vec3(0.0D, 0.0D, 1.0D);
		check(MotionAttachment.inCone(origin, look, new Vec3(0.0D, 0.0D, 2.0D), 3.0D, 60.0D),
				"cone center target");
		check(MotionAttachment.inCone(origin, look, new Vec3(2.0D, 0.0D, 2.0D), 5.0D, 60.0D),
				"cone 45 degrees inside 60");
		check(!MotionAttachment.inCone(origin, look, new Vec3(2.0D, 0.0D, 2.0D), 5.0D, 30.0D),
				"cone 45 degrees outside 30");
		check(!MotionAttachment.inCone(origin, look, new Vec3(0.0D, 0.0D, 4.0D), 3.0D, 180.0D),
				"cone range limit");
		check(MotionAttachment.inCone(origin, look, origin, 3.0D, 0.0D), "cone zero distance");
		MotionConfig config = MotionConfig.parse(json("{\"attach\":{\"range\":4,\"angle\":45,"
				+ "\"offset\":{\"forward\":0.5,\"side\":0.25,\"up\":1},\"part\":\"somatics_core:head\","
				+ "\"start\":1,\"end\":3,\"max_distance\":5,\"face_target\":false}}"), 4,
				MotionConfig.defaults());
		check(config.attach != null && config.attach.contains(1) && config.attach.contains(2)
				&& !config.attach.contains(0) && !config.attach.contains(3), "attach window half-open");
		check(close(config.attach.offset.x, 0.25D) && close(config.attach.offset.y, 1.0D)
				&& close(config.attach.offset.z, 0.5D), "attach offset parsed");
		check(!config.attach.faceTarget && close(config.attach.maxDistance, 5.0D), "attach optional fields");
	}

	// 验证动作移动锁定与参数继承
	private static void testLockMoveAndInheritance() {
		MotionCore core = new MotionCore();
		MotionConfig action = parseConfig("{\"lock_move\":true,\"gravity\":false,\"speed\":0.2,"
				+ "\"acceleration\":1.0,\"deceleration\":1.0,\"face_input\":false,\"turn_rate\":360}", 3);
		UUID id = new UUID(24L, 1L);
		core.accept(id, 0.0F, 1.0F, false, false, 0.0F, 0L);
		core.startAction(id, 16L, 3, action, 0.0F);
		MotionOutput out = core.tick(id, 0L, 0.0F, true, 16L, ActionPhase.ACTIVE, 1, true);
		check(close(out.deltaZ, 0.0D) && close(out.velocityZ, 0.0D), "lock_move ignores fresh input");
		core.endAction(id, 16L, 0);
		MotionCore inherit = new MotionCore();
		inherit.setDefaultConfig(parseConfig("{\"speed\":0.2,\"acceleration\":0.05,\"deceleration\":0.1,"
				+ "\"gravity\":false,\"face_input\":false,\"turn_rate\":360}", Integer.MAX_VALUE));
		MotionConfig child = MotionConfig.parse(json("{\"turn_rate\":30}"), 3, inherit.getDefaultConfig());
		UUID childId = new UUID(25L, 1L);
		inherit.accept(childId, 0.0F, 1.0F, false, false, 0.0F, 0L);
		inherit.startAction(childId, 17L, 3, child, 0.0F);
		MotionOutput childOut = inherit.tick(childId, 0L, 0.0F, true, 17L, ActionPhase.ACTIVE, 1, true);
		check(close(childOut.velocityZ, 0.05D) && close(childOut.deltaZ, 0.05D), "action inherits default speed");
		check(close(child.turnRate, 30.0D) && close(child.speed, 0.2D), "action overrides one field");
	}

	// 解析固定时长配置
	private static MotionConfig parseConfig(String text, int duration) {
		return MotionConfig.parse(json(text), duration, MotionConfig.defaults());
	}

	// 断言无效配置抛出参数异常
	private static void expectInvalid(String text, int duration, String label) {
		try {
			MotionControl.validate(json(text), duration);
		} catch (IllegalArgumentException expected) {
			checks++;
			return;
		}
		throw new AssertionError("expected invalid: " + label);
	}

	// 解析 JSON 对象文本
	private static JsonObject json(String text) {
		return JsonParser.parseString(text).getAsJsonObject();
	}

	// 判断浮点数值是否近似相等
	private static boolean close(double left, double right) {
		return Math.abs(left - right) < 1.0E-6D;
	}

	// 断言并通过时累计检查数量
	private static void check(boolean ok, String label) {
		if (!ok) {
			throw new AssertionError(label);
		}
		checks++;
	}
}