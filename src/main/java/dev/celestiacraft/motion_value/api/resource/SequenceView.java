package dev.celestiacraft.motion_value.api.resource;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class SequenceView {
	private final ResourceSession session;
	private final ResourceSession.Slot slot;

	SequenceView(ResourceSession session, ResourceSession.Slot slot) {
		this.session = Objects.requireNonNull(session, "session");
		this.slot = Objects.requireNonNull(slot, "slot");
	}

	private SequenceDefinition definition() {
		SequenceDefinition sequence = slot.definition.getSequence();
		if (sequence == null) {
			throw new IllegalStateException("Resource has no sequence view: " + slot.resourceId);
		}
		return sequence;
	}

	public SequenceDefinition.PerformanceMode getMode() {
		session.requireActive();
		definition();
		return slot.mode;
	}

	public List<ResourceLocation> getAvailableNotes() {
		session.requireActive();
		definition();
		return List.copyOf(slot.allowedNotes);
	}

	public List<ResourceLocation> getAvailableMelodies() {
		session.requireActive();
		definition();
		return List.copyOf(slot.allowedMelodies);
	}

	public @Nullable SequenceDefinition.Note getNote(ResourceLocation noteId) {
		session.requireActive();
		return definition().getNote(noteId);
	}

	public @Nullable MelodyDefinition getMelody(ResourceLocation melodyId) {
		session.requireActive();
		MelodyDefinition melody = definition().getMelody(melodyId);
		return melody != null && slot.allowedMelodies.contains(melodyId) ? melody : null;
	}

	public int getMatchWindowTicks() {
		session.requireActive();
		definition();
		return slot.matchWindowTicks;
	}

	public int getQueueLimit() {
		session.requireActive();
		definition();
		return slot.queueLimit;
	}

	public int getEncoreQueueLimit() {
		session.requireActive();
		definition();
		return slot.encoreQueueLimit;
	}

	public List<ResourceLocation> getSequence() {
		session.requireActive();
		definition();
		List<ResourceLocation> result = new ArrayList<>();
		for (ResourceSession.NoteEntry entry : slot.notes) {
			result.add(entry.noteId);
		}
		return result;
	}

	public List<ResourceLocation> getMatchedMelodies() {
		session.requireActive();
		definition();
		return List.copyOf(slot.matched);
	}

	public List<ResourceLocation> getActiveMelodies() {
		session.requireActive();
		definition();
		return List.copyOf(slot.active.keySet());
	}

	public boolean isMatched(ResourceLocation melodyId) {
		session.requireActive();
		definition();
		return slot.matched.contains(melodyId);
	}

	public boolean isActive(ResourceLocation melodyId) {
		session.requireActive();
		definition();
		return slot.active.containsKey(melodyId);
	}

	public int getRemainingTicks(ResourceLocation melodyId) {
		session.requireActive();
		definition();
		ResourceSession.ActiveMelody active = slot.active.get(melodyId);
		return active == null ? 0 : active.remaining;
	}

	public List<ResourceLocation> getEncoreQueue() {
		session.requireActive();
		definition();
		return List.copyOf(slot.encore);
	}

	public boolean playNote(ResourceLocation noteId) {
		return session.playNote(slot, noteId, false);
	}

	public boolean canInsertNote(ResourceLocation noteId) {
		return session.canInsertNote(slot, noteId);
	}

	public boolean insertNote(ResourceLocation noteId) {
		return session.insertNote(slot, noteId);
	}

	public List<ResourceLocation> activateMatched() {
		return session.activateMatched(slot);
	}

	public boolean activate(ResourceLocation melodyId) {
		return session.activateMelody(slot, melodyId);
	}

	public boolean queueEncore(ResourceLocation melodyId) {
		return session.queueEncore(slot, melodyId);
	}

	public @Nullable ResourceLocation performEncore() {
		return session.performEncore(slot);
	}

	public void clearSequence() {
		session.clearSequence(slot);
	}

	public void clearActiveMelodies() {
		session.clearActiveMelodies(slot);
	}

	public void reset() {
		session.resetSequence(slot);
	}
}