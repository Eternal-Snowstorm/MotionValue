package dev.celestiacraft.motion_value.api.resource;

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
		private final WeaponResourceContext context;
		private final ResourceLocation resourceId;

		protected WeaponResourceEvent(WeaponResourceContext context, ResourceLocation resourceId) {
			this.context = Objects.requireNonNull(context, "context");
			this.resourceId = Objects.requireNonNull(resourceId, "resourceId");
		}

		public WeaponResourceContext getContext() {
			return context;
		}

		public ResourceLocation getResourceId() {
			return resourceId;
		}
	}

	@Cancelable
	public static class MeterBeforeChange extends WeaponResourceEvent {
		private final int oldValue;
		private final int newValue;
		private final MeterOperation operation;

		public MeterBeforeChange(WeaponResourceContext context, ResourceLocation resourceId,
				int oldValue, int newValue, MeterOperation operation) {
			super(context, resourceId);
			this.oldValue = oldValue;
			this.newValue = newValue;
			this.operation = Objects.requireNonNull(operation, "operation");
		}

		public int getOldValue() {
			return oldValue;
		}

		public int getNewValue() {
			return newValue;
		}

		public MeterOperation getOperation() {
			return operation;
		}
	}

	public static class MeterChanged extends WeaponResourceEvent {
		private final int oldValue;
		private final int newValue;
		private final int oldStage;
		private final int newStage;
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

		public int getOldValue() {
			return oldValue;
		}

		public int getNewValue() {
			return newValue;
		}

		public int getOldStage() {
			return oldStage;
		}

		public int getNewStage() {
			return newStage;
		}

		public MeterOperation getOperation() {
			return operation;
		}
	}

	public static class MeterStageChanged extends WeaponResourceEvent {
		private final int value;
		private final int oldStage;
		private final int newStage;

		public MeterStageChanged(WeaponResourceContext context, ResourceLocation resourceId,
				int value, int oldStage, int newStage) {
			super(context, resourceId);
			this.value = value;
			this.oldStage = oldStage;
			this.newStage = newStage;
		}

		public int getValue() {
			return value;
		}

		public int getOldStage() {
			return oldStage;
		}

		public int getNewStage() {
			return newStage;
		}
	}

	@Cancelable
	public static class LoadoutBeforeChange extends WeaponResourceEvent {
		private final @Nullable ResourceLocation oldSelected;
		private final @Nullable ResourceLocation newSelected;
		private final int oldLoaded;
		private final int newLoaded;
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

		public @Nullable ResourceLocation getOldSelected() {
			return oldSelected;
		}

		public @Nullable ResourceLocation getNewSelected() {
			return newSelected;
		}

		public int getOldLoaded() {
			return oldLoaded;
		}

		public int getNewLoaded() {
			return newLoaded;
		}

		public LoadoutOperation getOperation() {
			return operation;
		}
	}

	public static class LoadoutChanged extends WeaponResourceEvent {
		private final @Nullable ResourceLocation oldSelected;
		private final @Nullable ResourceLocation newSelected;
		private final int oldLoaded;
		private final int newLoaded;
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

		public @Nullable ResourceLocation getOldSelected() {
			return oldSelected;
		}

		public @Nullable ResourceLocation getNewSelected() {
			return newSelected;
		}

		public int getOldLoaded() {
			return oldLoaded;
		}

		public int getNewLoaded() {
			return newLoaded;
		}

		public LoadoutOperation getOperation() {
			return operation;
		}
	}

	@Cancelable
	public static class NoteBeforePlayed extends WeaponResourceEvent {
		private final ResourceLocation noteId;
		private final List<ResourceLocation> sequence;

		public NoteBeforePlayed(WeaponResourceContext context, ResourceLocation resourceId,
				ResourceLocation noteId, List<ResourceLocation> sequence) {
			super(context, resourceId);
			this.noteId = Objects.requireNonNull(noteId, "noteId");
			this.sequence = List.copyOf(sequence);
		}

		public ResourceLocation getNoteId() {
			return noteId;
		}

		public List<ResourceLocation> getSequence() {
			return sequence;
		}
	}

	public static class NotePlayed extends WeaponResourceEvent {
		private final ResourceLocation noteId;
		private final List<ResourceLocation> sequence;
		private final List<ResourceLocation> matchedMelodies;

		public NotePlayed(WeaponResourceContext context, ResourceLocation resourceId,
				ResourceLocation noteId, List<ResourceLocation> sequence, List<ResourceLocation> matchedMelodies) {
			super(context, resourceId);
			this.noteId = Objects.requireNonNull(noteId, "noteId");
			this.sequence = List.copyOf(sequence);
			this.matchedMelodies = List.copyOf(matchedMelodies);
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
	}

	public static class MelodyMatched extends WeaponResourceEvent {
		private final ResourceLocation melodyId;
		private final List<ResourceLocation> sequence;

		public MelodyMatched(WeaponResourceContext context, ResourceLocation resourceId,
				ResourceLocation melodyId, List<ResourceLocation> sequence) {
			super(context, resourceId);
			this.melodyId = Objects.requireNonNull(melodyId, "melodyId");
			this.sequence = List.copyOf(sequence);
		}

		public ResourceLocation getMelodyId() {
			return melodyId;
		}

		public List<ResourceLocation> getSequence() {
			return sequence;
		}
	}

	@Cancelable
	public static class MelodyBeforeActivate extends WeaponResourceEvent {
		private final ResourceLocation melodyId;
		private final boolean active;

		public MelodyBeforeActivate(WeaponResourceContext context, ResourceLocation resourceId,
				ResourceLocation melodyId, boolean active) {
			super(context, resourceId);
			this.melodyId = Objects.requireNonNull(melodyId, "melodyId");
			this.active = active;
		}

		public ResourceLocation getMelodyId() {
			return melodyId;
		}

		public boolean isActive() {
			return active;
		}
	}

	public static class MelodyActivated extends WeaponResourceEvent {
		private final ResourceLocation melodyId;
		private final int remainingTicks;

		public MelodyActivated(WeaponResourceContext context, ResourceLocation resourceId,
				ResourceLocation melodyId, int remainingTicks) {
			super(context, resourceId);
			this.melodyId = Objects.requireNonNull(melodyId, "melodyId");
			this.remainingTicks = remainingTicks;
		}

		public ResourceLocation getMelodyId() {
			return melodyId;
		}

		public int getRemainingTicks() {
			return remainingTicks;
		}
	}

	public static class MelodyRefreshed extends WeaponResourceEvent {
		private final ResourceLocation melodyId;
		private final int remainingTicks;
		private final boolean encore;

		public MelodyRefreshed(WeaponResourceContext context, ResourceLocation resourceId,
				ResourceLocation melodyId, int remainingTicks, boolean encore) {
			super(context, resourceId);
			this.melodyId = Objects.requireNonNull(melodyId, "melodyId");
			this.remainingTicks = remainingTicks;
			this.encore = encore;
		}

		public ResourceLocation getMelodyId() {
			return melodyId;
		}

		public int getRemainingTicks() {
			return remainingTicks;
		}

		public boolean isEncore() {
			return encore;
		}
	}

	public static class MelodyEnded extends WeaponResourceEvent {
		private final ResourceLocation melodyId;
		private final MelodyEndReason reason;

		public MelodyEnded(WeaponResourceContext context, ResourceLocation resourceId,
				ResourceLocation melodyId, MelodyEndReason reason) {
			super(context, resourceId);
			this.melodyId = Objects.requireNonNull(melodyId, "melodyId");
			this.reason = Objects.requireNonNull(reason, "reason");
		}

		public ResourceLocation getMelodyId() {
			return melodyId;
		}

		public MelodyEndReason getReason() {
			return reason;
		}
	}
}