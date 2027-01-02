package dev.celestiacraft.motion_value.api.projectile;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

public class ProjectileRegistry {
	private static final Map<ResourceLocation, ProjectileDefinition> DEFINITIONS = new ConcurrentHashMap<>();

	private ProjectileRegistry() {
	}

	// 按 id 注册或替换投射物定义
	public static void register(ResourceLocation id, ProjectileDefinition definition) {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(definition, "definition");
		DEFINITIONS.put(id, definition);
	}

	// 按 id 解析并注册投射物定义
	public static void register(ResourceLocation id, JsonObject arguments) {
		Objects.requireNonNull(arguments, "arguments");
		register(id, ProjectileDefinition.fromJson(arguments));
	}

	// 按 id 查询投射物定义
	@Nullable
	public static ProjectileDefinition get(ResourceLocation id) {
		Objects.requireNonNull(id, "id");
		return DEFINITIONS.get(id);
	}

	// 按 id 移除投射物定义
	public static boolean unregister(ResourceLocation id) {
		Objects.requireNonNull(id, "id");
		return DEFINITIONS.remove(id) != null;
	}
}