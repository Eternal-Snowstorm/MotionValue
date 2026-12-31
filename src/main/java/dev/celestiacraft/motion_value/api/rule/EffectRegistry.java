package dev.celestiacraft.motion_value.api.rule;

import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.api.event.RuleEvent;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

public class EffectRegistry {
	private static final HandlerRegistry<Consumer<RuleEvent>> EFFECTS = new HandlerRegistry<>();

	private EffectRegistry() {
	}

	public static void register(ResourceLocation id, Consumer<RuleEvent> handler) {
		Objects.requireNonNull(handler, "handler");
		registerFactory(id, (arguments) -> {
			return handler;
		});
	}

	public static void registerFactory(ResourceLocation id, Function<JsonObject, Consumer<RuleEvent>> factory) {
		EFFECTS.register(id, factory);
	}

	public static Effect bind(ResourceLocation id) {
		return bind(id, new JsonObject());
	}

	public static Effect bind(ResourceLocation id, JsonObject arguments) {
		return new Effect(EFFECTS.bind(id, arguments));
	}

	// 已绑定的效果只能由规则执行器调用
	public static class Effect {
		private final Consumer<RuleEvent> handler;

		private Effect(Consumer<RuleEvent> handler) {
			this.handler = handler;
		}

		void apply(RuleEvent event) {
			handler.accept(event);
		}
	}
}