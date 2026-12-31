package dev.celestiacraft.motion_value.api.move;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class MoveJson {
	private MoveJson() {
	}

	public static void fields(JsonObject data, String... names) {
		List<String> allowed = List.of(names);
		for (String name : data.keySet()) {
			if (!allowed.contains(name)) {
				throw new IllegalArgumentException("Unknown field: " + name);
			}
		}
	}

	public static JsonObject object(JsonElement value, String name) {
		if (value == null || !value.isJsonObject()) {
			throw new IllegalArgumentException("Expected object: " + name);
		}
		return value.getAsJsonObject();
	}

	public static JsonObject optionalObject(JsonObject data, String name) {
		return data.has(name) ? object(data.get(name), name) : new JsonObject();
	}

	public static JsonArray array(JsonObject data, String name) {
		if (!data.has(name)) {
			return new JsonArray();
		}
		if (!data.get(name).isJsonArray()) {
			throw new IllegalArgumentException("Expected array: " + name);
		}
		return data.getAsJsonArray(name);
	}

	public static String string(JsonElement value, String name) {
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString() || value.getAsString().isBlank()) {
			throw new IllegalArgumentException("Expected non-empty string: " + name);
		}
		return value.getAsString();
	}

	public static ResourceLocation id(JsonObject data, String name) {
		return ResourceLocation.parse(string(data.get(name), name));
	}

	@Nullable
	static ResourceLocation optionalId(JsonObject data, String name) {
		return data.has(name) ? id(data, name) : null;
	}

	static Set<ResourceLocation> ids(JsonObject data, String name) {
		Set<ResourceLocation> ids = new HashSet<>();
		for (JsonElement value : array(data, name)) {
			if (!ids.add(ResourceLocation.parse(string(value, name)))) {
				throw new IllegalArgumentException("Duplicate " + name + ": " + value);
			}
		}
		return Set.copyOf(ids);
	}

	static Map<ResourceLocation, Double> amounts(JsonObject data, String name) {
		JsonObject values = optionalObject(data, name);
		Map<ResourceLocation, Double> amounts = new LinkedHashMap<>();
		for (String key : values.keySet()) {
			double amount = number(values.get(key), key);
			if (amount < 0.0D || amounts.put(ResourceLocation.parse(key), amount) != null) {
				throw new IllegalArgumentException("Invalid or duplicate " + name + ": " + key);
			}
		}
		return Map.copyOf(amounts);
	}

	public static boolean flag(JsonObject data, String name, boolean fallback) {
		if (!data.has(name)) {
			return fallback;
		}
		JsonElement value = data.get(name);
		if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
			throw new IllegalArgumentException("Expected boolean: " + name);
		}
		return value.getAsBoolean();
	}

	public static double number(JsonElement value, String name) {
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()
				|| !Double.isFinite(value.getAsDouble())) {
			throw new IllegalArgumentException("Expected finite number: " + name);
		}
		return value.getAsDouble();
	}

	static float amount(JsonObject data, String name, float fallback) {
		if (!data.has(name)) {
			return fallback;
		}
		double value = number(data.get(name), name);
		if (value < 0.0D || value > Float.MAX_VALUE) {
			throw new IllegalArgumentException("Invalid amount: " + name);
		}
		return (float) value;
	}

	public static int integer(JsonObject data, String name) {
		return integer(data.get(name), name);
	}

	public static int integer(JsonElement value, String name) {
		number(value, name);
		try {
			return value.getAsBigDecimal().intValueExact();
		} catch (ArithmeticException error) {
			throw new IllegalArgumentException("Expected integer: " + name, error);
		}
	}

	public static int ticks(JsonObject data, String name, int fallback) {
		int value = data.has(name) ? integer(data, name) : fallback;
		if (value < 0) {
			throw new IllegalArgumentException("Expected non-negative integer: " + name);
		}
		return value;
	}

	public static Vec3 vector(JsonObject data, String name) {
		JsonArray vector = array(data, name);
		if (vector.size() != 3) {
			throw new IllegalArgumentException("Expected 3 coordinates: " + name);
		}
		return new Vec3(number(vector.get(0), name), number(vector.get(1), name), number(vector.get(2), name));
	}
}