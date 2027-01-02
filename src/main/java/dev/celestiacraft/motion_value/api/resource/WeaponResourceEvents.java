package dev.celestiacraft.motion_value.api.resource;

import lombok.Getter;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.Cancelable;
import net.minecraftforge.eventbus.api.Event;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

public class WeaponResourceEvents {
	public enum MeterOperation {
		SET,
		ADD,
		CONSUME,
		RESET
	}

	public enum LoadoutOperation {
		SELECT,
		LOAD,
		UNLOAD,
		SET_AMOUNT,
		CONSUME,
		RESET
	}

	public enum MelodyEndReason {
		EXPIRED,
		CLEARED,
		RESET
	}

	private WeaponResourceEvents() {
	}

	public static void post(WeaponResourceEvent event) {
		MinecraftForge.EVENT_BUS.post(Objects.requireNonNull(event, "event"));
	}

	public static class WeaponResourceEvent extends Event {
		@Getter
		private final WeaponResourceContext context;
		@Getter
		private final ResourceLocation resourceId;

		protected WeaponResourceEvent(WeaponResourceContext context, ResourceLocation resourceId) {
			this.context = Objects.requireNonNull(context, "context");
			this.resourceId = Objects.requireNonNull(resourceId, "resourceId");
		}
	}

	@Cancelable
	public static class MeterBeforeChange extends WeaponResourceEvent {
		@Getter
		private final int oldValue;
		@Getter
		private final int newValue;
		@Getter
		private final MeterOperation operation;

		public MeterBeforeChange(WeaponResourceContext context, ResourceLocation resourceId,
				int oldValue, int newValue, MeterOperation operation) {
			super(context, resourceId);
			this.oldValue = oldValue;
			this.newValue = newValue;
			this.operation = Objects.requireNonNull(operation, "operation");
		}
	}

	public static class MeterChanged extends WeaponResourceEvent {
		@Getter
		private final int oldValue;
		@Getter
		private final int newValue;
		@Getter
		private final int oldStage;
		@Getter
		private final int newStage;
		@Getter
		private final MeterOperation operation;

		public MeterChanged(WeaponResourceContext context, ResourceLocation resourceId,
				int oldValue, int newValue, int oldStage, int newStage, MeterOperation operation) {
			super(context, resourceId);
			this.oldValue = oldValue;
			this.newValue = newValue;
			this.oldStage = oldStage;
			this.newStage = newStage;
			this.operation = Objects.requireNonNull(operation, "operation");
		}
	}

	public static class MeterStageChanged extends WeaponResourceEvent {
		@Getter
		private final int value;
		@Getter
		private final int oldStage;
		@Getter
		private final int newStage;

		public MeterStageChanged(WeaponResourceContext context, ResourceLocation resourceId,
				int value, int oldStage, int newStage) {
			super(context, resourceId);
			this.value = value;
			this.oldStage = oldStage;
			this.newStage = newStage;
		}
	}

	@Cancelable
	public static class LoadoutBeforeChange extends WeaponResourceEvent {
		@Getter
		private final @Nullable ResourceLocation oldSelected;
		@Getter
		private final @Nullable ResourceLocation newSelected;
		@Getter
		private final int oldLoaded;
		@Getter
		private final int newLoaded;
		@Getter
		private final LoadoutOperation operation;

		public LoadoutBeforeChange(WeaponResourceContext context, ResourceLocation resourceId,
				@Nullable ResourceLocation oldSelected, int oldLoaded,
				@Nullable ResourceLocation newSelected, int newLoaded, LoadoutOperation operation) {
			super(context, resourceId);
			this.oldSelected = oldSelected;
			this.newSelected = newSelected;
			this.oldLoaded = oldLoaded;
			this.newLoaded = newLoaded;
			this.operation = Objects.requireNonNull(operation, "operation");
		}

	}

	public static class LoadoutChanged extends WeaponResourceEvent {
		@Getter
		private final @Nullable ResourceLocation oldSelected;
		@Getter
		private final @Nullable ResourceLocation newSelected;
		@Getter
		private final int oldLoaded;
		@Getter
		private final int newLoaded;
		@Getter
		private final LoadoutOperation operation;

		public LoadoutChanged(WeaponResourceContext context, ResourceLocation resourceId,
				@Nullable ResourceLocation oldSelected, int oldLoaded,
				@Nullable ResourceLocation newSelected, int newLoaded, LoadoutOperation operation) {
			super(context, resourceId);
			this.oldSelected = oldSelected;
			this.newSelected = newSelected;
			this.oldLoaded = oldLoaded;
			this.newLoaded = newLoaded;
			this.operation = Objects.requireNonNull(operation, "operation");
		}

	}

	@Cancelable
	public static class NoteBeforePlayed extends WeaponResourceEvent {
		@Getter
		private final ResourceLocation noteId;
		@Getter
		private final List<ResourceLocation> sequence;

		public NoteBeforePlayed(WeaponResourceContext context, ResourceLocation resourceId,
				ResourceLocation noteId, List<ResourceLocation> sequence) {
			super(context, resourceId);
			this.noteId = Objects.requireNonNull(noteId, "noteId");
			this.sequence = List.copyOf(sequence);
		}
	}

	public static class NotePlayed extends WeaponResourceEvent {
		@Getter
		private final ResourceLocation noteId;
		@Getter
		private final List<ResourceLocation> sequence;
		@Getter
		private final List<ResourceLocation> matchedMelodies;

		public NotePlayed(WeaponResourceContext context, ResourceLocation resourceId,
				ResourceLocation noteId, List<ResourceLocation> sequence, List<ResourceLocation> matchedMelodies) {
			super(context, resourceId);
			this.noteId = Objects.requireNonNull(noteId, "noteId");
			this.sequence = List.copyOf(sequence);
			this.matchedMelodies = List.copyOf(matchedMelodies);
		}
	}

	public static class MelodyMatched extends WeaponResourceEvent {
		@Getter
		private final ResourceLocation melodyId;
		@Getter
		private final List<ResourceLocation> sequence;

		public MelodyMatched(WeaponResourceContext context, ResourceLocation resourceId,
				ResourceLocation melodyId, List<ResourceLocation> sequence) {
			super(context, resourceId);
			this.melodyId = Objects.requireNonNull(melodyId, "melodyId");
			this.sequence = List.copyOf(sequence);
		}
	}

	@Cancelable
	public static class MelodyBeforeActivate extends WeaponResourceEvent {
		@Getter
		private final ResourceLocation melodyId;
		@Getter
		private final boolean active;

		public MelodyBeforeActivate(WeaponResourceContext context, ResourceLocation resourceId,
				ResourceLocation melodyId, boolean active) {
			super(context, resourceId);
			this.melodyId = Objects.requireNonNull(melodyId, "melodyId");
			this.active = active;
		}
	}

	public static class MelodyActivated extends WeaponResourceEvent {
		@Getter
		private final ResourceLocation melodyId;
		@Getter
		private final int remainingTicks;

		public MelodyActivated(WeaponResourceContext context, ResourceLocation resourceId,
				ResourceLocation melodyId, int remainingTicks) {
			super(context, resourceId);
			this.melodyId = Objects.requireNonNull(melodyId, "melodyId");
			this.remainingTicks = remainingTicks;
		}
	}

	public static class MelodyRefreshed extends WeaponResourceEvent {
		@Getter
		private final ResourceLocation melodyId;
		@Getter
		private final int remainingTicks;
		@Getter
		private final boolean encore;

		public MelodyRefreshed(WeaponResourceContext context, ResourceLocation resourceId,
				ResourceLocation melodyId, int remainingTicks, boolean encore) {
			super(context, resourceId);
			this.melodyId = Objects.requireNonNull(melodyId, "melodyId");
			this.remainingTicks = remainingTicks;
			this.encore = encore;
		}
	}

	public static class MelodyEnded extends WeaponResourceEvent {
		@Getter
		private final ResourceLocation melodyId;
		@Getter
		private final MelodyEndReason reason;

		public MelodyEnded(WeaponResourceContext context, ResourceLocation resourceId,
				ResourceLocation melodyId, MelodyEndReason reason) {
			super(context, resourceId);
			this.melodyId = Objects.requireNonNull(melodyId, "melodyId");
			this.reason = Objects.requireNonNull(reason, "reason");
		}
	}
}