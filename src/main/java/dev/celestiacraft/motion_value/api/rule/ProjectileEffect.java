package dev.celestiacraft.motion_value.api.rule;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.event.RuleEvent;
import dev.celestiacraft.motion_value.api.projectile.ProjectileApi;
import dev.celestiacraft.motion_value.common.attack.IndirectSource;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public class ProjectileEffect {
	public static final ResourceLocation ID = MotionValue.loadResource("projectile");
	private static final List<String> ALLOWED_FIELDS = List.of("type", "move");
	private static final AtomicBoolean REGISTERED = new AtomicBoolean(false);

	private ProjectileEffect() {
	}

	// 注册投射物 Effect, 重复调用幂等
	public static void register() {
		if (!REGISTERED.compareAndSet(false, true)) {
			return;
		}
		try {
			EffectRegistry.registerFactory(ID, ProjectileEffect::create);
		} catch (RuntimeException exception) {
			REGISTERED.set(false);
			throw exception;
		}
	}

	// 按参数解析并创建投射物发射处理器
	public static Consumer<RuleEvent> create(JsonObject arguments) {
		Objects.requireNonNull(arguments, "arguments");
		for (String key : arguments.keySet()) {
			if (!ALLOWED_FIELDS.contains(key)) {
				throw new IllegalArgumentException("Unknown projectile effect field: " + key);
			}
		}
		ResourceLocation type = parseId(arguments, "type");
		ResourceLocation move = parseId(arguments, "move");
		return (event) -> {
			if (event == null) {
				return;
			}
			IndirectSource source = IndirectSource.from(event, move);
			if (source == null || !source.isValid()) {
				return;
			}
			ProjectileApi.spawn(source, type);
		};
	}

	// 解析必填资源位置字段
	private static ResourceLocation parseId(JsonObject arguments, String name) {
		if (!arguments.has(name)) {
			throw new IllegalArgumentException("Missing projectile effect field: " + name);
		}
		JsonElement value = arguments.get(name);
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
				|| value.getAsString().isBlank()) {
			throw new IllegalArgumentException("Expected non-empty string: " + name);
		}
		return ResourceLocation.parse(value.getAsString());
	}
}