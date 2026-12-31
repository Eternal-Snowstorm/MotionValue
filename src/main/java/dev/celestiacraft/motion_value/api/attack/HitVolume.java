package dev.celestiacraft.motion_value.api.attack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public class HitVolume {
	private final HitShapeType shape;
	private final double radius;
	private final Vec3 size;
	private final Vec3 end;
	private final Vec3 offset;
	private final List<HitKeyframe> keyframes;

	// 保存单个判定体积的形状、初始偏移与关键帧
	public HitVolume(HitShapeType shape, double radius, Vec3 size, Vec3 end, Vec3 offset, List<HitKeyframe> keyframes) {
		this.shape = Objects.requireNonNull(shape, "shape");
		Vec3 resolvedSize = size == null ? Vec3.ZERO : size;
		Vec3 resolvedEnd = end == null ? Vec3.ZERO : end;
		this.end = resolvedEnd;
		this.offset = Objects.requireNonNull(offset, "offset");
		HitKeyframe.requireFinite(this.offset);
		HitKeyframe.requireFinite(resolvedSize);
		HitKeyframe.requireFinite(this.end);
		double resolvedRadius;
		if (shape == HitShapeType.BOX) {
			if (resolvedSize.x <= 0.0D || resolvedSize.y <= 0.0D || resolvedSize.z <= 0.0D) {
				throw new IllegalArgumentException("Invalid box size");
			}
			resolvedRadius = 0.0D;
		} else {
			if (!Double.isFinite(radius) || radius <= 0.0D) {
				throw new IllegalArgumentException("Invalid hit radius");
			}
			resolvedRadius = radius;
			resolvedSize = Vec3.ZERO;
		}
		this.radius = resolvedRadius;
		this.size = resolvedSize;
		List<HitKeyframe> frames = new ArrayList<>();
		int previous = -1;
		for (HitKeyframe frame : keyframes) {
			Objects.requireNonNull(frame, "keyframe");
			if (frame.getTick() <= previous) {
				throw new IllegalArgumentException("Keyframe ticks must be strictly increasing");
			}
			previous = frame.getTick();
			frames.add(frame);
		}
		this.keyframes = List.copyOf(frames);
	}

	// 从招式数据的判定体积对象解析
	public static HitVolume fromJson(JsonObject data) {
		Objects.requireNonNull(data, "data");
		String rawShape = requireString(data, "shape");
		double radius = 0.0D;
		Vec3 size = Vec3.ZERO;
		Vec3 end = Vec3.ZERO;
		HitShapeType shape = HitShapeType.valueOf(rawShape.toUpperCase(Locale.ROOT));
		if (shape == HitShapeType.BOX) {
			size = requireVector(data, "size");
		} else {
			radius = requireNumber(data, "radius");
			if (shape == HitShapeType.CAPSULE) {
				end = requireVector(data, "end");
			}
		}
		Vec3 offset = data.has("offset") ? requireVector(data, "offset") : Vec3.ZERO;
		List<HitKeyframe> frames = new ArrayList<>();
		if (data.has("keyframes")) {
			JsonElement element = data.get("keyframes");
			if (element == null || !element.isJsonArray()) {
				throw new IllegalArgumentException("Expected array: keyframes");
			}
			JsonArray array = element.getAsJsonArray();
			for (JsonElement value : array) {
				if (value == null || !value.isJsonObject()) {
					throw new IllegalArgumentException("Expected object: keyframe");
				}
				JsonObject frame = value.getAsJsonObject();
				int tick = requireInt(frame, "tick");
				Vec3 frameOffset = requireVector(frame, "offset");
				frames.add(new HitKeyframe(tick, frameOffset));
			}
		}
		return new HitVolume(shape, radius, size, end, offset, frames);
	}

	// 批量解析招式段的全部判定体积
	public static List<HitVolume> parseAll(List<JsonObject> volumes) {
		Objects.requireNonNull(volumes, "volumes");
		List<HitVolume> result = new ArrayList<>(volumes.size());
		for (JsonObject volume : volumes) {
			result.add(fromJson(volume));
		}
		return List.copyOf(result);
	}

	public HitShapeType getShape() {
		return shape;
	}

	public double getRadius() {
		return radius;
	}

	public Vec3 getSize() {
		return size;
	}

	public Vec3 getEnd() {
		return end;
	}

	public Vec3 getOffset() {
		return offset;
	}

	public List<HitKeyframe> getKeyframes() {
		return keyframes;
	}

	// 按当前 tick 线性插值局部偏移
	public Vec3 offsetAt(int tick) {
		Vec3 fromOffset = offset;
		int fromTick = 0;
		int start = 0;
		if (!keyframes.isEmpty() && keyframes.get(0).getTick() == 0) {
			fromOffset = keyframes.get(0).getOffset();
			start = 1;
		}
		if (tick <= 0) {
			return fromOffset;
		}
		for (int index = start; index < keyframes.size(); index++) {
			HitKeyframe frame = keyframes.get(index);
			int frameTick = frame.getTick();
			if (tick == frameTick) {
				return frame.getOffset();
			}
			if (tick < frameTick) {
				double ratio = (double) (tick - fromTick) / (double) (frameTick - fromTick);
				return fromOffset.add(frame.getOffset().subtract(fromOffset).scale(ratio));
			}
			fromOffset = frame.getOffset();
			fromTick = frameTick;
		}
		return fromOffset;
	}

	// 以给定局部原点生成世界空间形状
	public WorldVolume worldAt(Vec3 worldOrigin) {
		Objects.requireNonNull(worldOrigin, "worldOrigin");
		HitKeyframe.requireFinite(worldOrigin);
		if (shape == HitShapeType.SPHERE) {
			return WorldVolume.sphere(worldOrigin, radius);
		}
		if (shape == HitShapeType.BOX) {
			return WorldVolume.box(worldOrigin, size);
		}
		return WorldVolume.capsule(worldOrigin, worldOrigin.add(end), radius);
	}

	// 按默认锚点与本体积偏移采样世界空间形状
	public WorldVolume sample(int tick, Vec3 anchor) {
		Objects.requireNonNull(anchor, "anchor");
		return worldAt(anchor.add(offsetAt(tick)));
	}

	private static String requireString(JsonObject data, String name) {
		JsonElement element = data.get(name);
		if (element == null || !element.isJsonPrimitive()) {
			throw new IllegalArgumentException("Missing string field: " + name);
		}
		return element.getAsString();
	}

	private static double requireNumber(JsonObject data, String name) {
		JsonElement element = data.get(name);
		if (element == null || !element.isJsonPrimitive()) {
			throw new IllegalArgumentException("Missing number field: " + name);
		}
		try {
			return element.getAsDouble();
		} catch (RuntimeException exception) {
			throw new IllegalArgumentException("Invalid number: " + name, exception);
		}
	}

	private static int requireInt(JsonObject data, String name) {
		JsonElement element = data.get(name);
		if (element == null || !element.isJsonPrimitive()) {
			throw new IllegalArgumentException("Missing integer field: " + name);
		}
		try {
			return element.getAsInt();
		} catch (RuntimeException exception) {
			throw new IllegalArgumentException("Invalid integer: " + name, exception);
		}
	}

	private static Vec3 requireVector(JsonObject data, String name) {
		JsonElement element = data.get(name);
		if (element == null || !element.isJsonArray()) {
			throw new IllegalArgumentException("Missing vector field: " + name);
		}
		JsonArray array = element.getAsJsonArray();
		if (array.size() < 3) {
			throw new IllegalArgumentException("Vector requires three components: " + name);
		}
		try {
			Vec3 vector = new Vec3(array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble());
			HitKeyframe.requireFinite(vector);
			return vector;
		} catch (RuntimeException exception) {
			throw new IllegalArgumentException("Invalid vector: " + name, exception);
		}
	}
}