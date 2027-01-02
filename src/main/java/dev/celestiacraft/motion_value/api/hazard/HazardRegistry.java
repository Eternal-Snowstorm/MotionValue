package dev.celestiacraft.motion_value.api.hazard;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public class HazardRegistry {
	private static final Object LOCK = new Object();
	private static final Map<ResourceLocation, HazardDefinition> DEFINITIONS = new LinkedHashMap<>();

	private HazardRegistry() {
	}

	// 注册不可变定义, 重复 id 直接拒绝
	public static HazardDefinition register(HazardDefinition definition) {
		Objects.requireNonNull(definition, "definition");
		synchronized (LOCK) {
			if (DEFINITIONS.containsKey(definition.getId())) {
				throw new IllegalArgumentException("Duplicate hazard definition: " + definition.getId());
			}
			DEFINITIONS.put(definition.getId(), definition);
		}
		return definition;
	}

	// 按 id 读取已注册定义
	@Nullable
	public static HazardDefinition get(ResourceLocation id) {
		Objects.requireNonNull(id, "id");
		synchronized (LOCK) {
			return DEFINITIONS.get(id);
		}
	}
}