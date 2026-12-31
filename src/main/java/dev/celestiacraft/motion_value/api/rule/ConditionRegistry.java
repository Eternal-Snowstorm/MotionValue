package dev.celestiacraft.motion_value.api.rule;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;

public class ConditionRegistry {
	private static final HandlerRegistry<Predicate<RuleContext>> CONDITIONS = new HandlerRegistry<>();

	private ConditionRegistry() {
	}

	public static void register(ResourceLocation id, Predicate<RuleContext> predicate) {
		Objects.requireNonNull(predicate, "predicate");
		registerFactory(id, (arguments) -> {
			return predicate;
		});
	}

	// 参数由使用方代码校验，数据只引用已注册的节点
	public static void registerFactory(ResourceLocation id, Function<JsonObject, Predicate<RuleContext>> factory) {
		CONDITIONS.register(id, factory);
	}

	public static Condition bind(ResourceLocation id) {
		return bind(id, new JsonObject());
	}

	public static Condition bind(ResourceLocation id, JsonObject arguments) {
		return new Condition(CONDITIONS.bind(id, arguments));
	}
}