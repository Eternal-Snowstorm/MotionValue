package dev.celestiacraft.motion_value.api.camera;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import lombok.Getter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Getter
public class CameraShakeDefinition {
	public static final ResourceLocation LINEAR_CURVE = ResourceLocation.fromNamespaceAndPath("motion_value", "linear");
	public static final double DEFAULT_MAX_SINGLE = 1.0D;
	public static final double DEFAULT_MAX_STACK = 2.0D;
	private static final List<String> ENVELOPE_FIELDS = List.of("curve", "start", "end");
	private static final List<String> ALLOWED_FIELDS = List.of("duration", "time_unit", "unit", "position",
			"roll", "frequency", "envelope", "envelope_curve", "envelope_start", "envelope_end",
			"max_distance", "attenuation_curve", "direction", "max_single", "max_stack",
			"first_person", "policy");
	private final ResourceLocation id;
	private final double duration;
	private final Vec3 position;
	private final double roll;
	private final double frequency;
	private final ResourceLocation envelopeCurve;
	private final double envelopeStart;
	private final double envelopeEnd;
	private final double maxDistance;
	private final ResourceLocation attenuationCurve;
	private final Direction direction;
	private final double maxSingle;
	private final double maxStack;
	private final boolean firstPerson;
	private final Policy policy;

	// 用默认包络与上限构造基础震动定义
	public CameraShakeDefinition(ResourceLocation id, double duration, Vec3 position, double roll, double frequency) {
		this(id, duration, position, roll, frequency, LINEAR_CURVE, 0.0D, duration, 0.0D, LINEAR_CURVE,
				Direction.CAMERA, DEFAULT_MAX_SINGLE, DEFAULT_MAX_STACK, false, Policy.REPLACE);
	}

	// 保存全部定义字段, 由 validate 统一校验
	public CameraShakeDefinition(ResourceLocation id, double duration, Vec3 position, double roll, double frequency,
			ResourceLocation envelopeCurve, double envelopeStart, double envelopeEnd, double maxDistance,
			ResourceLocation attenuationCurve, Direction direction, double maxSingle, double maxStack,
			boolean firstPerson, Policy policy) {
		this.id = id;
		this.duration = duration;
		this.position = position;
		this.roll = roll;
		this.frequency = frequency;
		this.envelopeCurve = envelopeCurve;
		this.envelopeStart = envelopeStart;
		this.envelopeEnd = envelopeEnd;
		this.maxDistance = maxDistance;
		this.attenuationCurve = attenuationCurve;
		this.direction = direction;
		this.maxSingle = maxSingle;
		this.maxStack = maxStack;
		this.firstPerson = firstPerson;
		this.policy = policy;
	}

	// 解析并校验震动定义 JSON
	public static CameraShakeDefinition parse(ResourceLocation id, JsonObject json) {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(json, "json");
		for (String key : json.keySet()) {
			if (!ALLOWED_FIELDS.contains(key)) {
				throw new IllegalArgumentException("Unknown camera shake field: " + key);
			}
		}
		double scale = timeScale(json);
		double duration = requiredNumber(json, "duration") * scale;
		double frequency = requiredNumber(json, "frequency");
		Vec3 position = json.has("position") ? vector(json.get("position"), "position") : Vec3.ZERO;
		double roll = optionalNumber(json, "roll", 0.0D);
		ResourceLocation envelopeCurve = LINEAR_CURVE;
		double envelopeStart = 0.0D;
		double envelopeEnd = duration;
		if (json.has("envelope")) {
			JsonElement envelope = json.get("envelope");
			if (envelope.isJsonPrimitive() && envelope.getAsJsonPrimitive().isString()) {
				envelopeCurve = parseId(envelope, "envelope");
			} else if (envelope.isJsonObject()) {
				JsonObject object = envelope.getAsJsonObject();
				for (String key : object.keySet()) {
					if (!ENVELOPE_FIELDS.contains(key)) {
						throw new IllegalArgumentException("Unknown camera shake envelope field: " + key);
					}
				}
				if (object.has("curve")) {
					envelopeCurve = parseId(object.get("curve"), "envelope.curve");
				}
				if (object.has("start")) {
					envelopeStart = number(object.get("start"), "envelope.start") * scale;
				}
				if (object.has("end")) {
					envelopeEnd = number(object.get("end"), "envelope.end") * scale;
				}
			} else {
				throw new IllegalArgumentException("Expected string or object: envelope");
			}
		}
		if (json.has("envelope_curve")) {
			envelopeCurve = parseId(json.get("envelope_curve"), "envelope_curve");
		}
		if (json.has("envelope_start")) {
			envelopeStart = number(json.get("envelope_start"), "envelope_start") * scale;
		}
		if (json.has("envelope_end")) {
			envelopeEnd = number(json.get("envelope_end"), "envelope_end") * scale;
		}
		double maxDistance = optionalNumber(json, "max_distance", 0.0D);
		ResourceLocation attenuationCurve = json.has("attenuation_curve")
				? parseId(json.get("attenuation_curve"), "attenuation_curve") : LINEAR_CURVE;
		Direction direction = json.has("direction")
				? Direction.parse(string(json.get("direction"), "direction")) : Direction.CAMERA;
		double maxSingle = optionalNumber(json, "max_single", DEFAULT_MAX_SINGLE);
		double maxStack = optionalNumber(json, "max_stack", DEFAULT_MAX_STACK);
		boolean firstPerson = flag(json, "first_person", false);
		Policy policy = json.has("policy")
				? Policy.parse(string(json.get("policy"), "policy")) : Policy.REPLACE;
		CameraShakeDefinition definition = new CameraShakeDefinition(id, duration, position, roll, frequency,
				envelopeCurve, envelopeStart, envelopeEnd, maxDistance, attenuationCurve, direction,
				maxSingle, maxStack, firstPerson, policy);
		definition.validate();
		return definition;
	}

	// 校验定义字段与全部边界条件
	public void validate() {
		if (id == null) {
			throw new IllegalArgumentException("Camera shake id is required");
		}
		if (!Double.isFinite(duration) || duration <= 0.0D) {
			throw new IllegalArgumentException("Camera shake duration must be finite and positive");
		}
		if (position == null || !finite(position) || position.x < 0.0D || position.y < 0.0D || position.z < 0.0D) {
			throw new IllegalArgumentException("Camera shake position must be finite and non-negative");
		}
		if (!Double.isFinite(roll) || roll < 0.0D) {
			throw new IllegalArgumentException("Camera shake roll must be finite and non-negative");
		}
		if (!Double.isFinite(frequency) || frequency <= 0.0D) {
			throw new IllegalArgumentException("Camera shake frequency must be finite and positive");
		}
		if (envelopeCurve == null) {
			throw new IllegalArgumentException("Camera shake envelope curve is required");
		}
		if (!Double.isFinite(envelopeStart) || !Double.isFinite(envelopeEnd)) {
			throw new IllegalArgumentException("Camera shake envelope time must be finite");
		}
		if (envelopeStart < 0.0D || envelopeEnd <= envelopeStart || envelopeEnd > duration) {
			throw new IllegalArgumentException("Camera shake envelope must lie within duration");
		}
		if (!Double.isFinite(maxDistance) || maxDistance < 0.0D) {
			throw new IllegalArgumentException("Camera shake max distance must be finite and non-negative");
		}
		if (attenuationCurve == null) {
			throw new IllegalArgumentException("Camera shake attenuation curve is required");
		}
		if (direction == null) {
			throw new IllegalArgumentException("Camera shake direction is required");
		}
		if (!Double.isFinite(maxSingle) || maxSingle <= 0.0D) {
			throw new IllegalArgumentException("Camera shake max single must be finite and positive");
		}
		if (!Double.isFinite(maxStack) || maxStack <= 0.0D) {
			throw new IllegalArgumentException("Camera shake max stack must be finite and positive");
		}
		if (policy == null) {
			throw new IllegalArgumentException("Camera shake policy is required");
		}
	}

	// 解析 JSON 时间单位换算比例
	private static double timeScale(JsonObject json) {
		String unit = null;
		if (json.has("time_unit")) {
			unit = string(json.get("time_unit"), "time_unit");
		} else if (json.has("unit")) {
			unit = string(json.get("unit"), "unit");
		}
		if (unit == null) {
			return 1.0D;
		}
		if (unit.equalsIgnoreCase("ticks")) {
			return 1.0D;
		}
		if (unit.equalsIgnoreCase("seconds")) {
			return 20.0D;
		}
		throw new IllegalArgumentException("Unknown camera shake time unit: " + unit);
	}

	// 读取必填有限数值
	private static double requiredNumber(JsonObject json, String name) {
		if (!json.has(name)) {
			throw new IllegalArgumentException("Missing camera shake field: " + name);
		}
		return number(json.get(name), name);
	}

	// 读取可选有限数值
	private static double optionalNumber(JsonObject json, String name, double fallback) {
		if (!json.has(name)) {
			return fallback;
		}
		return number(json.get(name), name);
	}

	// 校验有限数值类型
	private static double number(JsonElement value, String name) {
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
			throw new IllegalArgumentException("Expected finite number: " + name);
		}
		double result = value.getAsDouble();
		if (!Double.isFinite(result)) {
			throw new IllegalArgumentException("Expected finite number: " + name);
		}
		return result;
	}

	// 读取非空字符串
	private static String string(JsonElement value, String name) {
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
				|| value.getAsString().isBlank()) {
			throw new IllegalArgumentException("Expected non-empty string: " + name);
		}
		return value.getAsString();
	}

	// 读取资源位置
	private static ResourceLocation parseId(JsonElement value, String name) {
		return ResourceLocation.parse(string(value, name));
	}

	// 读取布尔标记
	private static boolean flag(JsonObject json, String name, boolean fallback) {
		if (!json.has(name)) {
			return fallback;
		}
		JsonElement value = json.get(name);
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
			throw new IllegalArgumentException("Expected boolean: " + name);
		}
		return value.getAsBoolean();
	}

	// 读取三维向量振幅
	private static Vec3 vector(JsonElement value, String name) {
		if (value == null || !value.isJsonArray()) {
			throw new IllegalArgumentException("Expected 3 coordinates: " + name);
		}
		JsonArray array = value.getAsJsonArray();
		if (array.size() != 3) {
			throw new IllegalArgumentException("Expected 3 coordinates: " + name);
		}
		return new Vec3(number(array.get(0), name), number(array.get(1), name), number(array.get(2), name));
	}

	// 校验三维向量有限
	private static boolean finite(Vec3 value) {
		return Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
	}

	public enum Direction {
		WORLD,
		CAMERA;

		// 解析方向语义名称
		public static Direction parse(String value) {
			if (value == null || value.isBlank()) {
				throw new IllegalArgumentException("Expected camera shake direction: world or camera");
			}
			try {
				return Direction.valueOf(value.trim().toUpperCase(Locale.ROOT));
			} catch (IllegalArgumentException exception) {
				throw new IllegalArgumentException("Unknown camera shake direction: " + value);
			}
		}
	}

	public enum Policy {
		REPLACE,
		REFRESH;

		// 解析重复触发策略名称
		public static Policy parse(String value) {
			if (value == null || value.isBlank()) {
				throw new IllegalArgumentException("Expected camera shake policy: replace or refresh");
			}
			try {
				return Policy.valueOf(value.trim().toUpperCase(Locale.ROOT));
			} catch (IllegalArgumentException exception) {
				throw new IllegalArgumentException("Unknown camera shake policy: " + value);
			}
		}
	}
}