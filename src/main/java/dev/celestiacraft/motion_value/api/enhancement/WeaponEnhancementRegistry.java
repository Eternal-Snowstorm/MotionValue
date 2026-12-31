package dev.celestiacraft.motion_value.api.enhancement;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class WeaponEnhancementRegistry {
	private static final Map<ResourceLocation, EnhancementDefinition> DEFINITIONS = new ConcurrentHashMap<>();
	private static final Map<Item, List<ResourceLocation>> BINDINGS = new ConcurrentHashMap<>();

	private WeaponEnhancementRegistry() {
	}

	// 注册不可变强化态定义, 重复 id 拒绝
	public static void register(EnhancementDefinition definition) {
		Objects.requireNonNull(definition, "definition");
		EnhancementDefinition existing = DEFINITIONS.putIfAbsent(definition.getId(), definition);
		if (existing != null) {
			throw new IllegalArgumentException("Duplicate enhancement definition: " + definition.getId());
		}
	}

	public static void bind(Item item, ResourceLocation... enhancementIds) {
		bind(item, Arrays.asList(Objects.requireNonNull(enhancementIds, "enhancementIds")));
	}

	// 校验定义存在与列表无重复后绑定武器
	public static void bind(Item item, Collection<ResourceLocation> enhancementIds) {
		Objects.requireNonNull(item, "item");
		Objects.requireNonNull(enhancementIds, "enhancementIds");
		List<ResourceLocation> ordered = new ArrayList<>();
		Set<ResourceLocation> seen = new HashSet<>();
		for (ResourceLocation id : enhancementIds) {
			Objects.requireNonNull(id, "enhancementId");
			if (!seen.add(id)) {
				throw new IllegalArgumentException("Duplicate enhancement in binding: " + id);
			}
			if (!DEFINITIONS.containsKey(id)) {
				throw new IllegalArgumentException("Unknown enhancement definition: " + id);
			}
			ordered.add(id);
		}
		List<ResourceLocation> copy = List.copyOf(ordered);
		synchronized (BINDINGS) {
			if (BINDINGS.containsKey(item)) {
				throw new IllegalArgumentException("Weapon already has an enhancement binding");
			}
			BINDINGS.put(item, copy);
		}
	}

	@Nullable
	public static EnhancementDefinition getDefinition(ResourceLocation id) {
		if (id == null) {
			return null;
		}
		return DEFINITIONS.get(id);
	}

	// 返回该武器按注册顺序绑定的强化态 id
	public static List<ResourceLocation> getBoundEnhancements(Item item) {
		if (item == null) {
			return List.of();
		}
		return BINDINGS.getOrDefault(item, List.of());
	}
}