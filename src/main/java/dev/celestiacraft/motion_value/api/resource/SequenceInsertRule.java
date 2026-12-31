package dev.celestiacraft.motion_value.api.resource;

import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Objects;

@FunctionalInterface
public interface SequenceInsertRule {
	boolean test(Context context);

	class Context {
		private final WeaponResourceContext context;
		private final ResourceLocation resourceId;
		private final ResourceLocation noteId;
		private final List<ResourceLocation> sequence;
		private final List<ResourceLocation> matchedMelodies;
		private final List<ResourceLocation> activeMelodies;
		private final SequenceDefinition.PerformanceMode mode;

		public Context(WeaponResourceContext context, ResourceLocation resourceId, ResourceLocation noteId,
				List<ResourceLocation> sequence, List<ResourceLocation> matchedMelodies,
				List<ResourceLocation> activeMelodies, SequenceDefinition.PerformanceMode mode) {
			this.context = Objects.requireNonNull(context, "context");
			this.resourceId = Objects.requireNonNull(resourceId, "resourceId");
			this.noteId = Objects.requireNonNull(noteId, "noteId");
			this.sequence = List.copyOf(sequence);
			this.matchedMelodies = List.copyOf(matchedMelodies);
			this.activeMelodies = List.copyOf(activeMelodies);
			this.mode = Objects.requireNonNull(mode, "mode");
		}

		public WeaponResourceContext getContext() {
			return context;
		}

		public ResourceLocation getResourceId() {
			return resourceId;
		}

		public ResourceLocation getNoteId() {
			return noteId;
		}

		public List<ResourceLocation> getSequence() {
			return sequence;
		}

		public List<ResourceLocation> getMatchedMelodies() {
			return matchedMelodies;
		}

		public List<ResourceLocation> getActiveMelodies() {
			return activeMelodies;
		}

		public SequenceDefinition.PerformanceMode getMode() {
			return mode;
		}
	}
}