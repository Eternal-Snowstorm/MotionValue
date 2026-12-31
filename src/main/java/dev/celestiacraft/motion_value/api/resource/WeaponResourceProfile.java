package dev.celestiacraft.motion_value.api.resource;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class WeaponResourceProfile {
	private final ResourceLocation weaponId;
	private final Map<ResourceLocation, Binding> bindings;

	WeaponResourceProfile(ResourceLocation weaponId, Map<ResourceLocation, Binding> bindings) {
		this.weaponId = weaponId;
		this.bindings = Collections.unmodifiableMap(new LinkedHashMap<>(bindings));
	}

	public static Builder builder(ResourceLocation weaponId) {
		return new Builder(weaponId);
	}

	public static Builder builder(Item item) {
		return new Builder(WeaponResourceRegistry.itemId(item));
	}

	public ResourceLocation getWeaponId() {
		return weaponId;
	}

	public List<Binding> getBindings() {
		return List.copyOf(bindings.values());
	}

	public @Nullable Binding getBinding(ResourceLocation resourceId) {
		return bindings.get(resourceId);
	}

	public static class Binding {
		private final ResourceLocation resourceId;
		private final @Nullable Integer meterInitial;
		private final @Nullable LoadoutProfile loadout;
		private final @Nullable SequenceProfile sequence;

		Binding(BindingBuilder builder) {
			this.resourceId = builder.resourceId;
			this.meterInitial = builder.meterInitial;
			this.loadout = builder.loadout;
			this.sequence = builder.sequence;
		}

		public ResourceLocation getResourceId() {
			return resourceId;
		}

		public @Nullable Integer getMeterInitial() {
			return meterInitial;
		}

		public @Nullable LoadoutProfile getLoadout() {
			return loadout;
		}

		public @Nullable SequenceProfile getSequence() {
			return sequence;
		}
	}

	static class BindingBuilder {
		final ResourceLocation resourceId;
		@Nullable Integer meterInitial;
		@Nullable LoadoutProfile loadout;
		@Nullable SequenceProfile sequence;

		BindingBuilder(ResourceLocation resourceId) {
			this.resourceId = Objects.requireNonNull(resourceId, "resourceId");
		}

		Binding build() {
			return new Binding(this);
		}
	}

	public static class Builder {
		private final ResourceLocation weaponId;
		private final Map<ResourceLocation, BindingBuilder> bindings = new LinkedHashMap<>();

		private Builder(ResourceLocation weaponId) {
			this.weaponId = Objects.requireNonNull(weaponId, "weaponId");
		}

		private BindingBuilder binding(ResourceLocation resourceId) {
			Objects.requireNonNull(resourceId, "resourceId");
			BindingBuilder builder = bindings.get(resourceId);
			if (builder == null) {
				builder = new BindingBuilder(resourceId);
				bindings.put(resourceId, builder);
			}
			return builder;
		}

		public Builder resource(ResourceLocation resourceId) {
			binding(resourceId);
			return this;
		}

		public Builder meterInitial(ResourceLocation resourceId, int initial) {
			binding(resourceId).meterInitial = initial;
			return this;
		}

		public Builder loadout(ResourceLocation resourceId, LoadoutProfile profile) {
			binding(resourceId).loadout = Objects.requireNonNull(profile, "profile");
			return this;
		}

		public Builder sequence(ResourceLocation resourceId, SequenceProfile profile) {
			binding(resourceId).sequence = Objects.requireNonNull(profile, "profile");
			return this;
		}

		public WeaponResourceProfile build() {
			return WeaponResourceRegistry.createProfile(weaponId, bindings);
		}
	}

	public static class LoadoutProfile {
		private final Map<ResourceLocation, Integer> capacities;
		private final @Nullable ResourceLocation initialOption;
		private final int initialLoaded;

		private LoadoutProfile(Builder builder) {
			this.capacities = Collections.unmodifiableMap(new LinkedHashMap<>(builder.capacities));
			this.initialOption = builder.initialOption;
			this.initialLoaded = builder.initialLoaded;
		}

		public static Builder builder() {
			return new Builder();
		}

		public Map<ResourceLocation, Integer> getCapacities() {
			return capacities;
		}

		public @Nullable ResourceLocation getInitialOption() {
			return initialOption;
		}

		public int getInitialLoaded() {
			return initialLoaded;
		}

		public static class Builder {
			private final Map<ResourceLocation, Integer> capacities = new LinkedHashMap<>();
			private @Nullable ResourceLocation initialOption;
			private int initialLoaded;

			private Builder() {
			}

			public Builder option(ResourceLocation optionId, int capacity) {
				Objects.requireNonNull(optionId, "optionId");
				if (capacity <= 0) {
					throw new IllegalArgumentException("Loadout capacity must be positive");
				}
				if (capacities.containsKey(optionId)) {
					throw new IllegalArgumentException("Duplicate loadout option: " + optionId);
				}
				capacities.put(optionId, capacity);
				return this;
			}

			public Builder initial(ResourceLocation optionId, int loaded) {
				Objects.requireNonNull(optionId, "optionId");
				if (loaded < 0) {
					throw new IllegalArgumentException("Initial loaded amount cannot be negative");
				}
				this.initialOption = optionId;
				this.initialLoaded = loaded;
				return this;
			}

			public LoadoutProfile build() {
				if (initialOption != null && !capacities.containsKey(initialOption)) {
					throw new IllegalArgumentException("Initial option must be configured");
				}
				int capacity = initialOption == null ? 0 : capacities.get(initialOption);
				if (initialLoaded > capacity) {
					throw new IllegalArgumentException("Initial loaded exceeds capacity");
				}
				return new LoadoutProfile(this);
			}
		}
	}

	public static class SequenceProfile {
		private final @Nullable List<ResourceLocation> notes;
		private final @Nullable List<ResourceLocation> melodies;
		private final SequenceDefinition.PerformanceMode mode;
		private final int matchWindowTicks;
		private final int queueLimit;
		private final int encoreQueueLimit;

		private SequenceProfile(Builder builder) {
			this.notes = builder.notes == null ? null : List.copyOf(builder.notes);
			this.melodies = builder.melodies == null ? null : List.copyOf(builder.melodies);
			this.mode = builder.mode;
			this.matchWindowTicks = builder.matchWindowTicks;
			this.queueLimit = builder.queueLimit;
			this.encoreQueueLimit = builder.encoreQueueLimit;
		}

		public static Builder builder() {
			return new Builder();
		}

		public @Nullable List<ResourceLocation> getNotes() {
			return notes;
		}

		public @Nullable List<ResourceLocation> getMelodies() {
			return melodies;
		}

		public SequenceDefinition.PerformanceMode getMode() {
			return mode;
		}

		public int getMatchWindowTicks() {
			return matchWindowTicks;
		}

		public int getQueueLimit() {
			return queueLimit;
		}

		public int getEncoreQueueLimit() {
			return encoreQueueLimit;
		}

		public static class Builder {
			private @Nullable List<ResourceLocation> notes;
			private @Nullable List<ResourceLocation> melodies;
			private SequenceDefinition.PerformanceMode mode = SequenceDefinition.PerformanceMode.WORLD;
			private int matchWindowTicks = 100;
			private int queueLimit = 4096;
			private int encoreQueueLimit = 4;

			private Builder() {
			}

			public Builder availableNotes(Collection<ResourceLocation> ids) {
				this.notes = copyDistinct(ids, "notes");
				return this;
			}

			public Builder availableMelodies(Collection<ResourceLocation> ids) {
				this.melodies = copyDistinct(ids, "melodies");
				return this;
			}

			public Builder mode(SequenceDefinition.PerformanceMode mode) {
				this.mode = Objects.requireNonNull(mode, "mode");
				return this;
			}

			public Builder matchWindow(int ticks) {
				if (ticks <= 0) {
					throw new IllegalArgumentException("Match window must be positive");
				}
				this.matchWindowTicks = ticks;
				return this;
			}

			public Builder queueLimit(int limit) {
				if (limit <= 0) {
					throw new IllegalArgumentException("Queue limit must be positive");
				}
				this.queueLimit = limit;
				return this;
			}

			public Builder encoreQueueLimit(int limit) {
				if (limit < 0) {
					throw new IllegalArgumentException("Encore queue limit cannot be negative");
				}
				this.encoreQueueLimit = limit;
				return this;
			}

			public SequenceProfile build() {
				return new SequenceProfile(this);
			}

			private static List<ResourceLocation> copyDistinct(Collection<ResourceLocation> ids, String label) {
				List<ResourceLocation> result = new ArrayList<>();
				for (ResourceLocation id : ids) {
					Objects.requireNonNull(id, label);
					if (result.contains(id)) {
						throw new IllegalArgumentException("Duplicate " + label + ": " + id);
					}
					result.add(id);
				}
				return result;
			}
		}
	}
}