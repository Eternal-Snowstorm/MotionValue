package dev.celestiacraft.motion_value.api.resource;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class SequenceDefinition {
	public enum PerformanceMode {
		TWO_DOS,
		WORLD
	}

	private final Map<ResourceLocation, Note> notes;
	private final Map<ResourceLocation, MelodyDefinition> melodies;
	private final List<ResourceLocation> insertRuleIds;

	private SequenceDefinition(Builder builder) {
		this.notes = Collections.unmodifiableMap(new LinkedHashMap<>(builder.notes));
		this.melodies = Collections.unmodifiableMap(new LinkedHashMap<>(builder.melodies));
		this.insertRuleIds = List.copyOf(builder.insertRuleIds);
	}

	public static Builder builder() {
		return new Builder();
	}

	public @Nullable Note getNote(ResourceLocation noteId) {
		return notes.get(noteId);
	}

	public Collection<Note> getNotes() {
		return notes.values();
	}

	public List<ResourceLocation> getNoteIds() {
		return List.copyOf(notes.keySet());
	}

	public @Nullable MelodyDefinition getMelody(ResourceLocation melodyId) {
		return melodies.get(melodyId);
	}

	public Collection<MelodyDefinition> getMelodies() {
		return melodies.values();
	}

	public List<ResourceLocation> getMelodyIds() {
		return List.copyOf(melodies.keySet());
	}

	public List<ResourceLocation> getInsertRuleIds() {
		return insertRuleIds;
	}

	public static class Note {
		private final ResourceLocation id;
		private final boolean special;

		private Note(ResourceLocation id, boolean special) {
			this.id = id;
			this.special = special;
		}

		public ResourceLocation getId() {
			return id;
		}

		public boolean isSpecial() {
			return special;
		}
	}

	public static class Builder {
		private final Map<ResourceLocation, Note> notes = new LinkedHashMap<>();
		private final Map<ResourceLocation, MelodyDefinition> melodies = new LinkedHashMap<>();
		private final List<ResourceLocation> insertRuleIds = new ArrayList<>();

		private Builder() {
		}

		public Builder note(ResourceLocation noteId) {
			return note(noteId, false);
		}

		public Builder note(ResourceLocation noteId, boolean special) {
			Objects.requireNonNull(noteId, "noteId");
			if (notes.containsKey(noteId)) {
				throw new IllegalArgumentException("Duplicate note: " + noteId);
			}
			notes.put(noteId, new Note(noteId, special));
			return this;
		}

		public Builder melody(MelodyDefinition melody) {
			Objects.requireNonNull(melody, "melody");
			if (melodies.containsKey(melody.getId())) {
				throw new IllegalArgumentException("Duplicate melody: " + melody.getId());
			}
			melodies.put(melody.getId(), melody);
			return this;
		}

		public Builder insertRule(ResourceLocation ruleId) {
			ResourceLocation id = Objects.requireNonNull(ruleId, "ruleId");
			if (insertRuleIds.contains(id)) {
				throw new IllegalArgumentException("Duplicate insert rule: " + id);
			}
			insertRuleIds.add(id);
			return this;
		}

		public SequenceDefinition build() {
			if (notes.isEmpty()) {
				throw new IllegalArgumentException("Sequence requires at least one note");
			}
			for (MelodyDefinition melody : melodies.values()) {
				for (ResourceLocation noteId : melody.getPattern()) {
					if (!notes.containsKey(noteId)) {
						throw new IllegalArgumentException("Melody " + melody.getId() + " uses unknown note " + noteId);
					}
				}
			}
			return new SequenceDefinition(this);
		}
	}
}