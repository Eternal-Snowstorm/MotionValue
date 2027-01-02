package dev.celestiacraft.motion_value.api.camera;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

class CameraConditionParser {
	private CameraConditionParser() {
	}

	// 解析相机条件树, 未知类型或非法参数抛异常
	static CameraCondition parse(JsonElement element, Map<ResourceLocation, CameraCondition> custom) {
		if (element == null || element.isJsonNull()) {
			throw new IllegalArgumentException("Missing camera condition");
		}
		if (element.isJsonPrimitive()) {
			JsonPrimitive primitive = element.getAsJsonPrimitive();
			if (primitive.isBoolean()) {
				return primitive.getAsBoolean() ? new AlwaysCondition() : new NeverCondition();
			}
			if (primitive.isString()) {
				return resolveCustom(primitive.getAsString(), custom);
			}
			throw new IllegalArgumentException("Invalid camera condition literal");
		}
		if (!element.isJsonObject()) {
			throw new IllegalArgumentException("Camera condition must be object");
		}
		JsonObject object = element.getAsJsonObject();
		if (object.has("and") || object.has("or") || object.has("not")) {
			return parseComposite(object, custom);
		}
		if (!object.has("type")) {
			throw new IllegalArgumentException("Missing camera condition type");
		}
		String type = readString(object.get("type"), "type").toLowerCase(Locale.ROOT);
		switch (type) {
			case "aiming":
				return new FlagCondition(type, object, 0);
			case "grounded":
				return new FlagCondition(type, object, 1);
			case "near_ground":
				return new FlagCondition(type, object, 2);
			case "charge_level":
				return new ChargeCondition(object);
			case "pitch":
				return new PitchCondition(object);
			case "mode":
				return new ModeCondition(object);
			case "tag":
			case "action_tag":
				return new SetCondition("tag", object, false);
			case "key":
				return new SetCondition("key", object, true);
			default:
				return resolveCustom(type, custom);
		}
	}

	// 解析与或非组合节点
	private static CameraCondition parseComposite(JsonObject object, Map<ResourceLocation, CameraCondition> custom) {
		int operators = (object.has("and") ? 1 : 0) + (object.has("or") ? 1 : 0) + (object.has("not") ? 1 : 0);
		if (operators != 1 || object.size() != 1) {
			throw new IllegalArgumentException("Invalid camera condition composite");
		}
		if (object.has("not")) {
			return new NotCondition(parse(object.get("not"), custom));
		}
		String key = object.has("and") ? "and" : "or";
		JsonElement child = object.get(key);
		if (!child.isJsonArray() || child.getAsJsonArray().isEmpty()) {
			throw new IllegalArgumentException("Camera condition group must be non-empty array");
		}
		List<CameraCondition> conditions = new ArrayList<>();
		for (JsonElement entry : child.getAsJsonArray()) {
			conditions.add(parse(entry, custom));
		}
		return object.has("and") ? new AndCondition(conditions) : new OrCondition(conditions);
	}

	// 解析代码注册的自定义条件 id
	private static CameraCondition resolveCustom(String type, Map<ResourceLocation, CameraCondition> custom) {
		ResourceLocation id = ResourceLocation.parse(type);
		CameraCondition condition = custom.get(id);
		if (condition == null) {
			throw new IllegalArgumentException("Unknown camera condition: " + type);
		}
		return condition;
	}

	// 读取字符串字段
	private static String readString(@Nullable JsonElement element, String name) {
		if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()
				|| element.getAsString().isBlank()) {
			throw new IllegalArgumentException("Expected non-empty string: " + name);
		}
		return element.getAsString();
	}

	// 读取布尔字段
	private static boolean readBoolean(@Nullable JsonElement element, String name) {
		if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isBoolean()) {
			throw new IllegalArgumentException("Expected boolean: " + name);
		}
		return element.getAsBoolean();
	}

	// 读取有限数字字段
	private static double readNumber(@Nullable JsonElement element, String name) {
		if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
			throw new IllegalArgumentException("Expected finite number: " + name);
		}
		double value = element.getAsDouble();
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException("Expected finite number: " + name);
		}
		return value;
	}

	// 校验节点只含允许字段
	private static void requireFields(JsonObject object, String... allowed) {
		List<String> names = List.of(allowed);
		for (String key : object.keySet()) {
			if (!names.contains(key)) {
				throw new IllegalArgumentException("Unknown camera condition field: " + key);
			}
		}
	}

	private static class AlwaysCondition implements CameraCondition {
		// 恒为真
		@Override
		public boolean test(CameraContext context) {
			return true;
		}
	}

	private static class NeverCondition implements CameraCondition {
		// 恒为假
		@Override
		public boolean test(CameraContext context) {
			return false;
		}
	}

	private static class NotCondition implements CameraCondition {
		private final CameraCondition child;

		// 保存取反子节点
		private NotCondition(CameraCondition child) {
			this.child = Objects.requireNonNull(child, "child");
		}

		// 对子条件取反
		@Override
		public boolean test(CameraContext context) {
			return !child.test(context);
		}
	}

	private static class AndCondition implements CameraCondition {
		private final List<CameraCondition> children;

		// 保存与组合子节点
		private AndCondition(List<CameraCondition> children) {
			this.children = List.copyOf(children);
		}

		// 所有子条件都为真
		@Override
		public boolean test(CameraContext context) {
			for (CameraCondition condition : children) {
				if (!condition.test(context)) {
					return false;
				}
			}
			return true;
		}
	}

	private static class OrCondition implements CameraCondition {
		private final List<CameraCondition> children;

		// 保存或组合子节点
		private OrCondition(List<CameraCondition> children) {
			this.children = List.copyOf(children);
		}

		// 任一子条件为真
		@Override
		public boolean test(CameraContext context) {
			for (CameraCondition condition : children) {
				if (condition.test(context)) {
					return true;
				}
			}
			return false;
		}
	}

	private static class FlagCondition implements CameraCondition {
		private final int flag;
		private final boolean expected;

		// 解析布尔状态条件
		private FlagCondition(String type, JsonObject object, int flag) {
			requireFields(object, "type", "value");
			this.flag = flag;
			this.expected = object.has("value") ? readBoolean(object.get("value"), "value") : true;
		}

		// 比较上下文布尔状态
		@Override
		public boolean test(CameraContext context) {
			boolean actual;
			if (flag == 0) {
				actual = context.isAiming();
			} else if (flag == 1) {
				actual = context.isGrounded();
			} else {
				actual = context.isNearGround();
			}
			return actual == expected;
		}
	}

	private static class ChargeCondition implements CameraCondition {
		private final @Nullable Double min;
		private final @Nullable Double max;

		// 解析蓄力等级区间
		private ChargeCondition(JsonObject object) {
			requireFields(object, "type", "min", "max");
			Double low = object.has("min") ? Double.valueOf(readNumber(object.get("min"), "min")) : null;
			Double high = object.has("max") ? Double.valueOf(readNumber(object.get("max"), "max")) : null;
			if (low == null && high == null) {
				throw new IllegalArgumentException("Charge condition requires min or max");
			}
			if (low != null && high != null && low.doubleValue() > high.doubleValue()) {
				throw new IllegalArgumentException("Charge condition min exceeds max");
			}
			this.min = low;
			this.max = high;
		}

		// 判断蓄力等级是否在区间内
		@Override
		public boolean test(CameraContext context) {
			double level = context.getChargeLevel();
			if (min != null && level < min.doubleValue()) {
				return false;
			}
			if (max != null && level > max.doubleValue()) {
				return false;
			}
			return true;
		}
	}

	private static class PitchCondition implements CameraCondition {
		private final @Nullable Double min;
		private final @Nullable Double max;

		// 解析视角俯仰区间
		private PitchCondition(JsonObject object) {
			requireFields(object, "type", "min", "max");
			Double low = object.has("min") ? Double.valueOf(readNumber(object.get("min"), "min")) : null;
			Double high = object.has("max") ? Double.valueOf(readNumber(object.get("max"), "max")) : null;
			if (low == null && high == null) {
				throw new IllegalArgumentException("Pitch condition requires min or max");
			}
			if (low != null && high != null && low.doubleValue() > high.doubleValue()) {
				throw new IllegalArgumentException("Pitch condition min exceeds max");
			}
			this.min = low;
			this.max = high;
		}

		// 判断俯仰角是否在区间内
		@Override
		public boolean test(CameraContext context) {
			double pitch = context.getPitch();
			if (min != null && pitch < min.doubleValue()) {
				return false;
			}
			if (max != null && pitch > max.doubleValue()) {
				return false;
			}
			return true;
		}
	}

	private static class ModeCondition implements CameraCondition {
		private final List<CameraContext.Mode> modes;

		// 解析镜头模式集合
		private ModeCondition(JsonObject object) {
			requireFields(object, "type", "value");
			JsonElement value = object.get("value");
			List<CameraContext.Mode> parsed = new ArrayList<>();
			if (value != null && value.isJsonArray()) {
				JsonArray array = value.getAsJsonArray();
				if (array.isEmpty()) {
					throw new IllegalArgumentException("Mode condition requires modes");
				}
				for (JsonElement entry : array) {
					parsed.add(parseMode(readString(entry, "mode")));
				}
			} else {
				parsed.add(parseMode(readString(value, "value")));
			}
			this.modes = List.copyOf(parsed);
		}

		// 判断当前镜头模式是否命中
		@Override
		public boolean test(CameraContext context) {
			return modes.contains(context.getMode());
		}

		// 解析模式名称
		private static CameraContext.Mode parseMode(String raw) {
			String normalized = raw.trim().toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
			switch (normalized) {
				case "first_person":
				case "first":
					return CameraContext.Mode.FIRST_PERSON;
				case "back":
				case "third_person":
				case "third_person_back":
					return CameraContext.Mode.BACK;
				case "front":
				case "third_person_front":
					return CameraContext.Mode.FRONT;
				default:
					throw new IllegalArgumentException("Unknown camera mode: " + raw);
			}
		}
	}

	private static class SetCondition implements CameraCondition {
		private final ResourceLocation id;
		private final boolean keys;

		// 解析标签或按键条件
		private SetCondition(String type, JsonObject object, boolean keys) {
			requireFields(object, "type", "id", "value");
			JsonElement element = object.has("id") ? object.get("id") : object.get("value");
			this.id = ResourceLocation.parse(readString(element, "id"));
			this.keys = keys;
		}

		// 判断标签或按键集合是否包含目标 id
		@Override
		public boolean test(CameraContext context) {
			if (keys) {
				return context.getKeys().contains(id);
			}
			return context.getTags().contains(id);
		}
	}
}