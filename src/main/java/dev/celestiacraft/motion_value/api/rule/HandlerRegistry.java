package dev.celestiacraft.motion_value.api.rule;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

class HandlerRegistry<T> {
	private final Map<ResourceLocation, Function<JsonObject, T>> factories = new ConcurrentHashMap<>();

	// 代码注册的工厂按 id 唯一，重载只重新绑定引用
	void register(ResourceLocation id, Function<JsonObject, T> factory) {
		if (factories.putIfAbsent(id, factory) != null) {
			throw new IllegalArgumentException("Duplicate handler: " + id);
		}
	}

	// 在定义加载时解析参数，不在命中时查表或解析 JSON
	T bind(ResourceLocation id, JsonObject arguments) {
		Function<JsonObject, T> factory = factories.get(id);
		if (factory == null) {
			throw new IllegalArgumentException("Unknown handler: " + id);
		}
		return Objects.requireNonNull(factory.apply(arguments.deepCopy()), "Handler factory returned null");
	}
}