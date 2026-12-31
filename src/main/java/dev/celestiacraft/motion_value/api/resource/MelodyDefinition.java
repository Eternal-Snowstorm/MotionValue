package dev.celestiacraft.motion_value.api.resource;

import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public class MelodyDefinition {
	public enum RefreshMode {
		REFRESH,
		EXTEND
	}

	public enum Scope {
		SELF,
		PARTY,
		ENEMIES,
		AREA
	}

	private final ResourceLocation id;
	private final List<ResourceLocation> pattern;
	private final List<ResourceLocation> notes;
	private final int repeats;
	private final int durationTicks;
	private final int maxDurationTicks;
	private final int encoreTicks;
	private final RefreshMode refreshMode;
	private final Scope scope;
	private final boolean counter;
	private final List<ResourceLocation> effectIds;

	private MelodyDefinition(Builder builder) {
		this.id = builder.id;
		this.pattern = List.copyOf(builder.pattern);
		List<ResourceLocation> expanded = new ArrayList<>();
		for (int repeat = 0; repeat < builder.repeats; repeat++) {
			expanded.addAll(builder.pattern);
		}
		this.notes = List.copyOf(expanded);
		this.repeats = builder.repeats;
		this.durationTicks = builder.durationTicks;
		this.maxDurationTicks = builder.maxDurationTicks;
		this.encoreTicks = builder.encoreTicks < 0 ? builder.durationTicks : builder.encoreTicks;
		this.refreshMode = builder.refreshMode;
		this.scope = builder.scope;
		this.counter = builder.counter;
		this.effectIds = List.copyOf(builder.effectIds);
	}

	public static Builder builder(ResourceLocation id) {
		return new Builder(id);
	}

	public ResourceLocation getId() {
		return id;
	}

	public List<ResourceLocation> getPattern() {
		return pattern;
	}

	public List<ResourceLocation> getNotes() {
		return notes;
	}

	public int getLength() {
		return notes.size();
	}

	public int getRepeats() {
		return repeats;
	}

	public int getDurationTicks() {
		return durationTicks;
	}

	public int getMaxDurationTicks() {
		return maxDurationTicks;
	}

	public int getEncoreTicks() {
		return encoreTicks;
	}

	public RefreshMode getRefreshMode() {
		return refreshMode;
	}

	public Scope getScope() {
		return scope;
	}

	public boolean isCounter() {
		return counter;
	}

	public List<ResourceLocation> getEffectIds() {
		return effectIds;
	}

	public static class Builder {
		private final ResourceLocation id;
		private final List<ResourceLocation> pattern = new ArrayList<>();
		private int repeats = 1;
		private int durationTicks = 100;
		private int maxDurationTicks = Integer.MAX_VALUE;
		private int encoreTicks = -1;
		private RefreshMode refreshMode = RefreshMode.REFRESH;
		private Scope scope = Scope.SELF;
		private boolean counter;
		private final List<ResourceLocation> effectIds = new ArrayList<>();

		private Builder(ResourceLocation id) {
			this.id = Objects.requireNonNull(id, "id");
		}

		public Builder note(ResourceLocation noteId) {
			pattern.add(Objects.requireNonNull(noteId, "noteId"));
			return this;
		}

		public Builder notes(Collection<ResourceLocation> noteIds) {
			for (ResourceLocation noteId : noteIds) {
				note(noteId);
			}
			return this;
		}

		public Builder repeat(int count) {
			if (count <= 0) {
				throw new IllegalArgumentException("Melody repeat must be positive");
			}
			this.repeats = count;
			return this;
		}

		public Builder duration(int ticks) {
			this.durationTicks = ticks;
			return this;
		}

		public Builder maxDuration(int ticks) {
			this.maxDurationTicks = ticks;
			return this;
		}

		public Builder encore(int ticks) {
			this.encoreTicks = ticks;
			return this;
		}

		public Builder refresh(RefreshMode mode) {
			this.refreshMode = Objects.requireNonNull(mode, "refreshMode");
			return this;
		}

		public Builder scope(Scope scope) {
			this.scope = Objects.requireNonNull(scope, "scope");
			return this;
		}

		public Builder counter(boolean counter) {
			this.counter = counter;
			return this;
		}

		public Builder effect(ResourceLocation effectId) {
			ResourceLocation id = Objects.requireNonNull(effectId, "effectId");
			if (effectIds.contains(id)) {
				throw new IllegalArgumentException("Duplicate melody effect: " + id);
			}
			effectIds.add(id);
			return this;
		}

		public MelodyDefinition build() {
			if (pattern.isEmpty()) {
				throw new IllegalArgumentException("Melody requires at least one note");
			}
			if (durationTicks <= 0) {
				throw new IllegalArgumentException("Melody duration must be positive");
			}
			if (maxDurationTicks < durationTicks) {
				throw new IllegalArgumentException("Melody max duration cannot be shorter than duration");
			}
			if (encoreTicks < -1) {
				throw new IllegalArgumentException("Melody encore ticks cannot be negative");
			}
			if (encoreTicks == 0) {
				throw new IllegalArgumentException("Melody encore ticks must be positive");
			}
			long expanded = (long) pattern.size() * repeats;
			if (expanded > 4096L) {
				throw new IllegalArgumentException("Expanded melody is too long");
			}
			return new MelodyDefinition(this);
		}
	}
}