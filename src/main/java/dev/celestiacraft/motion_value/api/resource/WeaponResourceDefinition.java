package dev.celestiacraft.motion_value.api.resource;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

public class WeaponResourceDefinition {
	private final ResourceLocation id;
	private final @Nullable MeterDefinition meter;
	private final @Nullable LoadoutDefinition loadout;
	private final @Nullable SequenceDefinition sequence;
	private final List<ResourceLocation> dependencies;

	private WeaponResourceDefinition(Builder builder) {
		this.id = builder.id;
		this.meter = builder.meter;
		this.loadout = builder.loadout;
		this.sequence = builder.sequence;
		this.dependencies = List.copyOf(builder.dependencies);
	}

	public static Builder builder(ResourceLocation id) {
		return new Builder(id);
	}

	public ResourceLocation getId() {
		return id;
	}

	public @Nullable MeterDefinition getMeter() {
		return meter;
	}

	public @Nullable LoadoutDefinition getLoadout() {
		return loadout;
	}

	public @Nullable SequenceDefinition getSequence() {
		return sequence;
	}

	public List<ResourceLocation> getDependencies() {
		return dependencies;
	}

	public static class Builder {
		private final ResourceLocation id;
		private @Nullable MeterDefinition meter;
		private @Nullable LoadoutDefinition loadout;
		private @Nullable SequenceDefinition sequence;
		private final List<ResourceLocation> dependencies = new ArrayList<>();

		private Builder(ResourceLocation id) {
			this.id = Objects.requireNonNull(id, "id");
		}

		public Builder meter(MeterDefinition meter) {
			this.meter = Objects.requireNonNull(meter, "meter");
			return this;
		}

		public Builder loadout(LoadoutDefinition loadout) {
			this.loadout = Objects.requireNonNull(loadout, "loadout");
			return this;
		}

		public Builder sequence(SequenceDefinition sequence) {
			this.sequence = Objects.requireNonNull(sequence, "sequence");
			return this;
		}

		public Builder dependsOn(ResourceLocation dependencyId) {
			ResourceLocation id = Objects.requireNonNull(dependencyId, "dependencyId");
			dependencies.add(id);
			return this;
		}

		public WeaponResourceDefinition build() {
			if (meter == null && loadout == null && sequence == null) {
				throw new IllegalArgumentException("Weapon resource requires at least one view: " + id);
			}
			if (dependencies.contains(id)) {
				throw new IllegalArgumentException("Weapon resource cannot depend on itself: " + id);
			}
			if (new HashSet<>(dependencies).size() != dependencies.size()) {
				throw new IllegalArgumentException("Duplicate resource dependency: " + id);
			}
			return new WeaponResourceDefinition(this);
		}
	}
}