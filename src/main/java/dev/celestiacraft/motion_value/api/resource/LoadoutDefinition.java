package dev.celestiacraft.motion_value.api.resource;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public class LoadoutDefinition {
	private final ResourceLocation category;
	private final Map<ResourceLocation, Option> options;

	private LoadoutDefinition(Builder builder) {
		this.category = builder.category;
		this.options = Collections.unmodifiableMap(new LinkedHashMap<>(builder.options));
	}

	public static Builder builder(ResourceLocation category) {
		return new Builder(category);
	}

	public ResourceLocation getCategory() {
		return category;
	}

	public @Nullable Option getOption(ResourceLocation optionId) {
		return options.get(optionId);
	}

	public Collection<Option> getOptions() {
		return options.values();
	}

	public static class Option {
		private final ResourceLocation id;
		private final ResourceLocation category;
		private final int defaultCapacity;
		private final @Nullable ResourceLocation itemId;
		private final @Nullable CompoundTag nbt;

		private Option(ResourceLocation id, ResourceLocation category, int defaultCapacity,
				@Nullable ResourceLocation itemId, @Nullable CompoundTag nbt) {
			this.id = id;
			this.category = category;
			this.defaultCapacity = defaultCapacity;
			this.itemId = itemId;
			this.nbt = nbt == null ? null : nbt.copy();
		}

		public ResourceLocation getId() {
			return id;
		}

		public ResourceLocation getCategory() {
			return category;
		}

		public int getDefaultCapacity() {
			return defaultCapacity;
		}

		public @Nullable ResourceLocation getItemId() {
			return itemId;
		}

		public @Nullable CompoundTag getNbt() {
			return nbt == null ? null : nbt.copy();
		}

		public boolean matches(ItemStack stack) {
			if (stack.isEmpty() || itemId == null) {
				return false;
			}
			Item item = ForgeRegistries.ITEMS.getValue(itemId);
			if (item == null || stack.getItem() != item) {
				return false;
			}
			if (nbt == null) {
				return true;
			}
			CompoundTag tag = stack.getTag();
			if (tag == null) {
				return false;
			}
			return nbt.equals(tag);
		}

		public ItemStack createStack() {
			if (itemId == null) {
				return ItemStack.EMPTY;
			}
			Item item = ForgeRegistries.ITEMS.getValue(itemId);
			if (item == null) {
				return ItemStack.EMPTY;
			}
			ItemStack stack = new ItemStack(item);
			if (nbt != null) {
				stack.setTag(nbt.copy());
			}
			return stack;
		}
	}

	public static class Builder {
		private final ResourceLocation category;
		private final Map<ResourceLocation, Option> options = new LinkedHashMap<>();

		private Builder(ResourceLocation category) {
			this.category = Objects.requireNonNull(category, "category");
		}

		public Builder option(ResourceLocation optionId, int defaultCapacity) {
			return option(optionId, defaultCapacity, null, null);
		}

		public Builder option(ResourceLocation optionId, int defaultCapacity,
				@Nullable ResourceLocation itemId, @Nullable CompoundTag nbt) {
			Objects.requireNonNull(optionId, "optionId");
			if (defaultCapacity <= 0) {
				throw new IllegalArgumentException("Loadout capacity must be positive");
			}
			if (itemId == null && nbt != null) {
				throw new IllegalArgumentException("Loadout NBT mapping requires an item id");
			}
			if (options.containsKey(optionId)) {
				throw new IllegalArgumentException("Duplicate loadout option: " + optionId);
			}
			options.put(optionId, new Option(optionId, category, defaultCapacity, itemId, nbt));
			return this;
		}

		public LoadoutDefinition build() {
			if (options.isEmpty()) {
				throw new IllegalArgumentException("Loadout requires at least one option");
			}
			return new LoadoutDefinition(this);
		}
	}
}