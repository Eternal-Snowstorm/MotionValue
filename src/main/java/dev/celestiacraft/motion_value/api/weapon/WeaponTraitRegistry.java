package dev.celestiacraft.motion_value.api.weapon;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

public class WeaponTraitRegistry {
	private static final Map<ResourceLocation, Key<?>> KEYS = new ConcurrentHashMap<>();

	private WeaponTraitRegistry() {
	}

	// 特性值使用不可变类型，武器实例的动态资源由资源 API 管理
	public static <T> Key<T> register(ResourceLocation id, Class<T> type, T defaultValue, Predicate<T> validator) {
		Key<T> key = new Key<>(id, type, defaultValue, validator);
		if (KEYS.putIfAbsent(id, key) != null) {
			throw new IllegalArgumentException("Duplicate weapon trait: " + id);
		}
		return key;
	}

	public static <T> void bind(Item item, Key<T> key, T value) {
		bind(itemId(item), key, value);
	}

	public static <T> void bind(ResourceLocation itemId, Key<T> key, T value) {
		if (key.values.putIfAbsent(itemId, key.validate(value)) != null) {
			throw new IllegalArgumentException("Duplicate trait " + key.id + " for " + itemId);
		}
	}

	public static <T> T get(ItemStack stack, Key<T> key) {
		return get(itemId(stack.getItem()), key);
	}

	public static <T> T get(ResourceLocation itemId, Key<T> key) {
		return key.values.getOrDefault(itemId, key.defaultValue);
	}

	private static ResourceLocation itemId(Item item) {
		return Objects.requireNonNull(ForgeRegistries.ITEMS.getKey(item), "Unregistered weapon");
	}

	public static class Key<T> {
		private final ResourceLocation id;
		private final Class<T> type;
		private final T defaultValue;
		private final Predicate<T> validator;
		private final Map<ResourceLocation, T> values = new ConcurrentHashMap<>();

		private Key(ResourceLocation id, Class<T> type, T defaultValue, Predicate<T> validator) {
			this.id = Objects.requireNonNull(id);
			this.type = Objects.requireNonNull(type);
			this.validator = Objects.requireNonNull(validator);
			this.defaultValue = validate(defaultValue);
		}

		private T validate(T value) {
			if (!type.isInstance(value) || !validator.test(value)) {
				throw new IllegalArgumentException("Invalid weapon trait value for " + id);
			}
			return value;
		}

		public ResourceLocation getId() {
			return id;
		}

		public Class<T> getType() {
			return type;
		}
	}
}