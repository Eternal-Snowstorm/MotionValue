package dev.celestiacraft.motion_value.api.resource;

import lombok.Getter;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Objects;

@FunctionalInterface
public interface SequenceInsertRule {
	boolean test(Context context);

	class Context {
		@Getter
		private final WeaponResourceContext context;
		@Getter
		private final ResourceLocation resourceId;
		@Getter
		private final ResourceLocation noteId;
		@Getter
		private final List<ResourceLocation> sequence;
		@Getter
		private final List<ResourceLocation> matchedMelodies;
		@Getter
		private final List<ResourceLocation> activeMelodies;
		@Getter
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
	}
}