package dev.celestiacraft.motion_value.api.action;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.api.move.MoveJson;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class MotionConfig {
	private static final List<String> EASINGS = List.of("linear", "smooth", "ease_in", "ease_out");

	final double speed;
	final double acceleration;
	final double deceleration;
	final double turnRate;
	final double shiftMultiplier;
	final double controlMultiplier;
	final boolean lockMove;
	final boolean lockTurn;
	final boolean faceInput;
	final boolean gravity;
	final @Nullable RootMotion rootMotion;
	final @Nullable Displacement displacement;
	final @Nullable Invulnerable invulnerable;
	final @Nullable Attach attach;

	// 保存解析后的完整运动配置
	private MotionConfig(double speed, double acceleration, double deceleration, double turnRate,
			double shiftMultiplier, double controlMultiplier, boolean lockMove, boolean lockTurn,
			boolean faceInput, boolean gravity, @Nullable RootMotion rootMotion,
			@Nullable Displacement displacement, @Nullable Invulnerable invulnerable, @Nullable Attach attach) {
		this.speed = speed;
		this.acceleration = acceleration;
		this.deceleration = deceleration;
		this.turnRate = turnRate;
		this.shiftMultiplier = shiftMultiplier;
		this.controlMultiplier = controlMultiplier;
		this.lockMove = lockMove;
		this.lockTurn = lockTurn;
		this.faceInput = faceInput;
		this.gravity = gravity;
		this.rootMotion = rootMotion;
		this.displacement = displacement;
		this.invulnerable = invulnerable;
		this.attach = attach;
	}

	// 返回未配置时的默认运动参数
	static MotionConfig defaults() {
		return new MotionConfig(0.1D, 0.02D, 0.05D, 360.0D, 1.0D, 1.0D, false, false, false, true,
				null, null, null, null);
	}

	// 校验 motion 对象并返回解析结果
	static MotionConfig parse(JsonObject motion, int duration, MotionConfig base) {
		MoveJson.fields(motion, "speed", "acceleration", "deceleration", "turn_rate", "shift_multiplier",
				"control_multiplier", "lock_move", "lock_turn", "face_input", "gravity", "root_motion",
				"displacement", "invulnerable", "attach");
		if (duration <= 0) {
			throw new IllegalArgumentException("Action duration must be positive");
		}
		double speed = nonNegative(motion, "speed", base.speed, "Motion speed");
		double acceleration = nonNegative(motion, "acceleration", base.acceleration, "Motion acceleration");
		double deceleration = nonNegative(motion, "deceleration", base.deceleration, "Motion deceleration");
		double turnRate = nonNegative(motion, "turn_rate", base.turnRate, "Motion turn_rate");
		double shiftMultiplier = nonNegative(motion, "shift_multiplier", base.shiftMultiplier, "Motion shift_multiplier");
		double controlMultiplier = nonNegative(motion, "control_multiplier", base.controlMultiplier, "Motion control_multiplier");
		boolean lockMove = MoveJson.flag(motion, "lock_move", base.lockMove);
		boolean lockTurn = MoveJson.flag(motion, "lock_turn", base.lockTurn);
		boolean faceInput = MoveJson.flag(motion, "face_input", base.faceInput);
		boolean gravity = MoveJson.flag(motion, "gravity", base.gravity);
		RootMotion rootMotion = parseRootMotion(motion, duration);
		Displacement displacement = parseDisplacement(motion, duration);
		Invulnerable invulnerable = parseInvulnerable(motion, duration);
		Attach attach = parseAttach(motion, duration);
		return new MotionConfig(speed, acceleration, deceleration, turnRate, shiftMultiplier, controlMultiplier,
				lockMove, lockTurn, faceInput, gravity, rootMotion, displacement, invulnerable, attach);
	}

	// 读取必填及可选数值并检查非负
	private static double nonNegative(JsonObject data, String name, double fallback, String label) {
		double value = number(data, name, fallback);
		if (value < 0.0D) {
			throw new IllegalArgumentException(label + " must be non-negative");
		}
		return value;
	}

	// 读取可选有限数值
	private static double number(JsonObject data, String name, double fallback) {
		if (!data.has(name)) {
			return fallback;
		}
		return MoveJson.number(data.get(name), name);
	}

	// 校验并解析根运动关键帧
	private static @Nullable RootMotion parseRootMotion(JsonObject motion, int duration) {
		if (!motion.has("root_motion")) {
			return null;
		}
		JsonElement element = motion.get("root_motion");
		if (!element.isJsonArray()) {
			throw new IllegalArgumentException("Expected array: root_motion");
		}
		JsonArray array = element.getAsJsonArray();
		if (array.size() == 0) {
			return null;
		}
		List<RootKey> keys = new ArrayList<>();
		boolean hasYaw = false;
		int previousTick = -1;
		for (JsonElement entry : array) {
			JsonObject key = MoveJson.object(entry, "root_motion key");
			MoveJson.fields(key, "tick", "forward", "side", "up", "yaw");
			int tick = MoveJson.integer(key, "tick");
			if (keys.isEmpty() && tick != 0) {
				throw new IllegalArgumentException("Root motion must start at tick 0");
			}
			if (!keys.isEmpty() && tick <= previousTick) {
				throw new IllegalArgumentException("Root motion ticks must be strictly increasing");
			}
			if (tick > duration) {
				throw new IllegalArgumentException("Root motion tick outside action: " + tick);
			}
			double forward = number(key, "forward", 0.0D);
			double side = number(key, "side", 0.0D);
			double up = number(key, "up", 0.0D);
			double yaw = number(key, "yaw", 0.0D);
			if (key.has("yaw")) {
				hasYaw = true;
			}
			keys.add(new RootKey(tick, forward, side, up, yaw));
			previousTick = tick;
		}
		return new RootMotion(List.copyOf(keys), hasYaw);
	}

	// 校验并解析一次位移段
	private static @Nullable Displacement parseDisplacement(JsonObject motion, int duration) {
		if (!motion.has("displacement")) {
			return null;
		}
		JsonObject data = MoveJson.object(motion.get("displacement"), "displacement");
		MoveJson.fields(data, "forward", "side", "up", "start", "end", "easing");
		double forward = number(data, "forward", 0.0D);
		double side = number(data, "side", 0.0D);
		double up = number(data, "up", 0.0D);
		int start = MoveJson.ticks(data, "start", 0);
		int end = data.has("end") ? MoveJson.integer(data, "end") : duration;
		if (start >= end || end > duration) {
			throw new IllegalArgumentException("Invalid displacement window [" + start + ", " + end + ")");
		}
		String easing = data.has("easing") ? MoveJson.string(data.get("easing"), "easing") : "linear";
		if (!EASINGS.contains(easing)) {
			throw new IllegalArgumentException("Unknown displacement easing: " + easing);
		}
		return new Displacement(forward, side, up, start, end, easing);
	}

	// 校验并解析无敌帧窗口
	private static @Nullable Invulnerable parseInvulnerable(JsonObject motion, int duration) {
		if (!motion.has("invulnerable")) {
			return null;
		}
		JsonObject data = MoveJson.object(motion.get("invulnerable"), "invulnerable");
		MoveJson.fields(data, "start", "end");
		int start = MoveJson.ticks(data, "start", 0);
		int end = data.has("end") ? MoveJson.integer(data, "end") : duration;
		if (start >= end || end > duration) {
			throw new IllegalArgumentException("Invalid invulnerable window [" + start + ", " + end + ")");
		}
		return new Invulnerable(start, end);
	}

	// 校验并解析附着抓取配置
	private static @Nullable Attach parseAttach(JsonObject motion, int duration) {
		if (!motion.has("attach")) {
			return null;
		}
		JsonObject data = MoveJson.object(motion.get("attach"), "attach");
		MoveJson.fields(data, "range", "angle", "offset", "part", "start", "end", "max_distance", "face_target");
		double range = number(data, "range", 3.0D);
		if (range <= 0.0D) {
			throw new IllegalArgumentException("Attach range must be positive");
		}
		double angle = number(data, "angle", 90.0D);
		if (angle < 0.0D || angle > 180.0D) {
			throw new IllegalArgumentException("Attach angle must be within 0..180");
		}
		Vec3 offset = new Vec3(0.0D, 0.0D, 0.0D);
		if (data.has("offset")) {
			JsonObject offsetData = MoveJson.object(data.get("offset"), "offset");
			MoveJson.fields(offsetData, "forward", "side", "up");
			offset = new Vec3(number(offsetData, "side", 0.0D), number(offsetData, "up", 0.0D),
					number(offsetData, "forward", 0.0D));
		}
		@Nullable ResourceLocation part = null;
		if (data.has("part")) {
			String raw = MoveJson.string(data.get("part"), "part");
			part = ResourceLocation.tryParse(raw);
			if (part == null) {
				throw new IllegalArgumentException("Invalid attach part: " + raw);
			}
		}
		int start = MoveJson.ticks(data, "start", 0);
		int end = data.has("end") ? MoveJson.integer(data, "end") : duration;
		if (start >= end || end > duration) {
			throw new IllegalArgumentException("Invalid attach window [" + start + ", " + end + ")");
		}
		double maxDistance = number(data, "max_distance", 8.0D);
		if (maxDistance <= 0.0D) {
			throw new IllegalArgumentException("Attach max_distance must be positive");
		}
		boolean faceTarget = MoveJson.flag(data, "face_target", true);
		return new Attach(range, angle, offset, part, start, end, maxDistance, faceTarget);
	}

	// 采样指定时刻的本地累计偏移 x 侧移 y 高度 z 前进
	Vec3 offsetAt(double time) {
		double side = 0.0D;
		double up = 0.0D;
		double forward = 0.0D;
		if (rootMotion != null) {
			Vec3 value = rootMotion.offsetAt(time);
			side += value.x;
			up += value.y;
			forward += value.z;
		}
		if (displacement != null) {
			Vec3 value = displacement.offsetAt(time);
			side += value.x;
			up += value.y;
			forward += value.z;
		}
		return new Vec3(side, up, forward);
	}

	// 判断根运动关键帧是否携带朝向
	boolean hasYawKeys() {
		return rootMotion != null && rootMotion.hasYaw;
	}

	// 将本地偏移按朝向转换为世界位移向量
	static Vec3 toWorld(Vec3 local, float yaw) {
		double radians = Math.toRadians(yaw);
		double sin = Math.sin(radians);
		double cos = Math.cos(radians);
		double forward = local.z;
		double side = local.x;
		return new Vec3(forward * -sin + side * cos, local.y, forward * cos + side * sin);
	}

	// 按水平方向计算朝向角
	static float yawFromDirection(double x, double z) {
		return wrapDegrees(Math.toDegrees(Math.atan2(-x, z)));
	}

	// 将角度归一到 -180 到 180
	static float wrapDegrees(double degrees) {
		double wrapped = ((degrees % 360.0D) + 360.0D) % 360.0D;
		if (wrapped > 180.0D) {
			wrapped -= 360.0D;
		}
		return (float) wrapped;
	}

	// 每 tick 按最大角速度转向目标朝向
	static float rotateToward(float current, float desired, double maxStep) {
		double delta = wrapDegrees(desired - current);
		if (Math.abs(delta) <= maxStep) {
			return wrapDegrees(desired);
		}
		if (delta > 0.0D) {
			return wrapDegrees(current + maxStep);
		}
		return wrapDegrees(current - maxStep);
	}

	// 保存单个根运动关键帧
	static class RootKey {
		final int tick;
		final double forward;
		final double side;
		final double up;
		final double yaw;

		// 创建指定时刻的姿态
		private RootKey(int tick, double forward, double side, double up, double yaw) {
			this.tick = tick;
			this.forward = forward;
			this.side = side;
			this.up = up;
			this.yaw = yaw;
		}
	}

	// 保存根运动关键帧序列及线性采样
	static class RootMotion {
		final List<RootKey> keys;
		final boolean hasYaw;

		// 保存已校验的关键帧快照
		private RootMotion(List<RootKey> keys, boolean hasYaw) {
			this.keys = keys;
			this.hasYaw = hasYaw;
		}

		// 线性插值采样指定时刻的本地偏移
		Vec3 offsetAt(double time) {
			RootKey first = keys.get(0);
			RootKey last = keys.get(keys.size() - 1);
			if (time <= first.tick) {
				return new Vec3(first.side, first.up, first.forward);
			}
			if (time >= last.tick) {
				return new Vec3(last.side, last.up, last.forward);
			}
			for (int index = 1; index < keys.size(); index++) {
				RootKey right = keys.get(index);
				if (time <= right.tick) {
					RootKey left = keys.get(index - 1);
					double fraction = (time - left.tick) / (right.tick - left.tick);
					return new Vec3(interpolate(left.side, right.side, fraction),
							interpolate(left.up, right.up, fraction),
							interpolate(left.forward, right.forward, fraction));
				}
			}
			return new Vec3(last.side, last.up, last.forward);
		}

		// 线性插值采样指定时刻的朝向偏移
		double yawAt(double time) {
			RootKey first = keys.get(0);
			RootKey last = keys.get(keys.size() - 1);
			if (time <= first.tick) {
				return first.yaw;
			}
			if (time >= last.tick) {
				return last.yaw;
			}
			for (int index = 1; index < keys.size(); index++) {
				RootKey right = keys.get(index);
				if (time <= right.tick) {
					RootKey left = keys.get(index - 1);
					double fraction = (time - left.tick) / (right.tick - left.tick);
					return interpolate(left.yaw, right.yaw, fraction);
				}
			}
			return last.yaw;
		}
	}

	// 保存单段位移及其缓动曲线
	static class Displacement {
		final double forward;
		final double side;
		final double up;
		final int start;
		final int end;
		final String easing;

		// 保存已校验的位移参数
		private Displacement(double forward, double side, double up, int start, int end, String easing) {
			this.forward = forward;
			this.side = side;
			this.up = up;
			this.start = start;
			this.end = end;
			this.easing = easing;
		}

		// 按时间比例采样位移本地偏移
		Vec3 offsetAt(double time) {
			double fraction = (time - start) / (double) (end - start);
			fraction = Math.max(0.0D, Math.min(1.0D, fraction));
			double eased = ease(fraction);
			return new Vec3(side * eased, up * eased, forward * eased);
		}

		// 对进度应用配置的缓动曲线
		private double ease(double fraction) {
			if ("smooth".equals(easing)) {
				return fraction * fraction * (3.0D - 2.0D * fraction);
			}
			if ("ease_in".equals(easing)) {
				return fraction * fraction;
			}
			if ("ease_out".equals(easing)) {
				double inverse = 1.0D - fraction;
				return 1.0D - inverse * inverse;
			}
			return fraction;
		}
	}

	// 保存半开区间的无敌帧窗口
	static class Invulnerable {
		final int start;
		final int end;

		// 保存已校验的无敌帧起止
		private Invulnerable(int start, int end) {
			this.start = start;
			this.end = end;
		}

		// 判断动作 tick 是否落在无敌窗口内
		boolean contains(int tick) {
			return tick >= start && tick < end;
		}
	}

	// 保存附着抓取的目标选择与偏移配置
	static class Attach {
		final double range;
		final double angle;
		final Vec3 offset;
		final @Nullable ResourceLocation part;
		final int start;
		final int end;
		final double maxDistance;
		final boolean faceTarget;

		// 保存已校验的附着参数
		private Attach(double range, double angle, Vec3 offset, @Nullable ResourceLocation part, int start,
				int end, double maxDistance, boolean faceTarget) {
			this.range = range;
			this.angle = angle;
			this.offset = offset;
			this.part = part;
			this.start = start;
			this.end = end;
			this.maxDistance = maxDistance;
			this.faceTarget = faceTarget;
		}

		// 判断动作 tick 是否落在附着窗口内
		boolean contains(int tick) {
			return tick >= start && tick < end;
		}
	}

	// 计算两个数值的线性插值
	private static double interpolate(double from, double to, double fraction) {
		return from + (to - from) * fraction;
	}
}