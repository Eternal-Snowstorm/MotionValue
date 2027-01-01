package dev.celestiacraft.motion_value.api.action;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public class PerformanceRegistry {
	private static final Map<ResourceLocation, Binding> BINDINGS = new LinkedHashMap<>();
	private static final Map<ResourceLocation, ResourceLocation> MOVE_NOTES = new LinkedHashMap<>();
	private static final Map<ResourceLocation, ButtonNotes> BUTTON_NOTES = new LinkedHashMap<>();
	private static final Map<InputKey, ResourceLocation> INPUT_NOTES = new LinkedHashMap<>();

	private PerformanceRegistry() {
	}

	private static class Binding {
		private final ResourceLocation resourceId;
		private final ResourceLocation performMoveId;

		// 保存武器对应的旋律资源与演奏招式
		private Binding(ResourceLocation resourceId, ResourceLocation performMoveId) {
			this.resourceId = resourceId;
			this.performMoveId = performMoveId;
		}
	}

	private static class ButtonNotes {
		private @Nullable ResourceLocation primary;
		private @Nullable ResourceLocation secondary;
		private @Nullable ResourceLocation combined;
	}

	private static class InputKey {
		private final ResourceLocation weaponId;
		private final ResourceLocation inputId;

		// 保存武器与动作输入 id 的复合键
		private InputKey(ResourceLocation weaponId, ResourceLocation inputId) {
			this.weaponId = weaponId;
			this.inputId = inputId;
		}

		@Override
		public boolean equals(Object other) {
			if (this == other) {
				return true;
			}
			if (!(other instanceof InputKey key)) {
				return false;
			}
			return weaponId.equals(key.weaponId) && inputId.equals(key.inputId);
		}

		@Override
		public int hashCode() {
			return Objects.hash(weaponId, inputId);
		}
	}

	// 绑定武器演奏所需的资源与演奏招式
	public static synchronized void bindWeapon(ResourceLocation weaponId, ResourceLocation resourceId,
			ResourceLocation performMoveId) {
		Objects.requireNonNull(weaponId, "weaponId");
		Objects.requireNonNull(resourceId, "resourceId");
		Objects.requireNonNull(performMoveId, "performMoveId");
		if (BINDINGS.putIfAbsent(weaponId, new Binding(resourceId, performMoveId)) != null) {
			throw new IllegalArgumentException("Duplicate performance weapon: " + weaponId);
		}
	}

	// 绑定招式成功打出时记录的音符
	public static synchronized void bindMoveNote(ResourceLocation moveId, ResourceLocation noteId) {
		Objects.requireNonNull(moveId, "moveId");
		Objects.requireNonNull(noteId, "noteId");
		if (MOVE_NOTES.putIfAbsent(moveId, noteId) != null) {
			throw new IllegalArgumentException("Duplicate note move: " + moveId);
		}
	}

	// 绑定演奏模式下左键或右键对应的音符
	public static synchronized void bindButtonNote(ResourceLocation weaponId, boolean secondary,
			ResourceLocation noteId) {
		Objects.requireNonNull(weaponId, "weaponId");
		Objects.requireNonNull(noteId, "noteId");
		ButtonNotes notes = buttonNotes(weaponId);
		if (secondary) {
			if (notes.secondary != null) {
				throw new IllegalArgumentException("Duplicate secondary note: " + weaponId);
			}
			notes.secondary = noteId;
			return;
		}
		if (notes.primary != null) {
			throw new IllegalArgumentException("Duplicate primary note: " + weaponId);
		}
		notes.primary = noteId;
	}

	// 绑定演奏模式下左右键同按对应的组合音符
	public static synchronized void bindCombinedNote(ResourceLocation weaponId, ResourceLocation noteId) {
		Objects.requireNonNull(weaponId, "weaponId");
		Objects.requireNonNull(noteId, "noteId");
		ButtonNotes notes = buttonNotes(weaponId);
		if (notes.combined != null) {
			throw new IllegalArgumentException("Duplicate combined note: " + weaponId);
		}
		notes.combined = noteId;
	}

	// 绑定世界模式动作输入成功时记录的音符
	public static synchronized void bindInputNote(ResourceLocation weaponId, ResourceLocation inputId,
			ResourceLocation noteId) {
		Objects.requireNonNull(weaponId, "weaponId");
		Objects.requireNonNull(inputId, "inputId");
		Objects.requireNonNull(noteId, "noteId");
		if (INPUT_NOTES.putIfAbsent(new InputKey(weaponId, inputId), noteId) != null) {
			throw new IllegalArgumentException("Duplicate input note: " + weaponId + "/" + inputId);
		}
	}

	// 查询武器是否绑定了演奏接管
	public static synchronized boolean isBound(ResourceLocation weaponId) {
		return weaponId != null && BINDINGS.containsKey(weaponId);
	}

	// 查询武器绑定的旋律资源 id
	@Nullable
	public static synchronized ResourceLocation getResource(ResourceLocation weaponId) {
		Binding binding = weaponId == null ? null : BINDINGS.get(weaponId);
		return binding == null ? null : binding.resourceId;
	}

	// 查询武器绑定的演奏招式 id
	@Nullable
	public static synchronized ResourceLocation getPerformMove(ResourceLocation weaponId) {
		Binding binding = weaponId == null ? null : BINDINGS.get(weaponId);
		return binding == null ? null : binding.performMoveId;
	}

	// 查询招式成功时记录的音符
	@Nullable
	public static synchronized ResourceLocation getMoveNote(ResourceLocation moveId) {
		return moveId == null ? null : MOVE_NOTES.get(moveId);
	}

	// 查询武器某个攻击键配置的音符
	@Nullable
	public static synchronized ResourceLocation getButtonNote(ResourceLocation weaponId, boolean secondary) {
		ButtonNotes notes = weaponId == null ? null : BUTTON_NOTES.get(weaponId);
		if (notes == null) {
			return null;
		}
		return secondary ? notes.secondary : notes.primary;
	}

	// 查询武器组合键配置的音符
	@Nullable
	public static synchronized ResourceLocation getCombinedNote(ResourceLocation weaponId) {
		ButtonNotes notes = weaponId == null ? null : BUTTON_NOTES.get(weaponId);
		return notes == null ? null : notes.combined;
	}

	// 查询武器指定动作输入配置的音符
	@Nullable
	public static synchronized ResourceLocation getInputNote(ResourceLocation weaponId, @Nullable ResourceLocation inputId) {
		if (weaponId == null || inputId == null) {
			return null;
		}
		return INPUT_NOTES.get(new InputKey(weaponId, inputId));
	}

	// 获取或创建武器的按键音符配置
	private static ButtonNotes buttonNotes(ResourceLocation weaponId) {
		ButtonNotes notes = BUTTON_NOTES.get(weaponId);
		if (notes == null) {
			notes = new ButtonNotes();
			BUTTON_NOTES.put(weaponId, notes);
		}
		return notes;
	}
}