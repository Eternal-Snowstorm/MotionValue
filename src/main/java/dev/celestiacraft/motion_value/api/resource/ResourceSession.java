package dev.celestiacraft.motion_value.api.resource;

import dev.celestiacraft.motion_value.api.hunting.HuntingModeApi;
import lombok.AccessLevel;
import lombok.Getter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

class ResourceSession {
	private static final int TAG_VERSION = 1;

	@Getter(AccessLevel.PACKAGE)
	private final WeaponResourceProfile profile;
	private final @Nullable Player player;
	private @Nullable ItemStack weapon;
	private final Consumer<WeaponResourceEvents.WeaponResourceEvent> publisher;
	private final Runnable syncAction;
	private final boolean writable;
	@Getter(AccessLevel.PACKAGE)
	private volatile boolean detached;
	private long currentTick;
	private final Map<ResourceLocation, Slot> slots = new LinkedHashMap<>();

	// 档案槽按依赖顺序建立并初始化默认值
	ResourceSession(WeaponResourceProfile profile, @Nullable Player player, @Nullable ItemStack weapon,
			boolean writable, Consumer<WeaponResourceEvents.WeaponResourceEvent> publisher, Runnable syncAction) {
		this.profile = Objects.requireNonNull(profile, "profile");
		this.player = player;
		this.weapon = weapon;
		this.writable = writable;
		this.publisher = Objects.requireNonNull(publisher, "publisher");
		this.syncAction = Objects.requireNonNull(syncAction, "syncAction");
		for (WeaponResourceProfile.Binding binding : profile.getBindings()) {
			WeaponResourceDefinition definition = WeaponResourceRegistry.getDefinition(binding.getResourceId());
			if (definition == null) {
				throw new IllegalStateException("Missing weapon resource definition: " + binding.getResourceId());
			}
			Slot slot = new Slot(binding, definition);
			slots.put(slot.resourceId, slot);
		}
	}

	// 从同步标签建立只读镜像, 不触发事件
	static ResourceSession fromTag(WeaponResourceProfile profile, @Nullable Player player,
			@Nullable ItemStack weapon, CompoundTag tag,
			Consumer<WeaponResourceEvents.WeaponResourceEvent> publisher, Runnable syncAction) {
		ResourceSession session = new ResourceSession(profile, player, weapon, false, publisher, syncAction);
		session.applyTag(Objects.requireNonNull(tag, "tag"));
		return session;
	}

	List<ResourceLocation> getResourceIds() {
		return List.copyOf(slots.keySet());
	}

	@Nullable Slot getSlot(ResourceLocation resourceId) {
		return slots.get(resourceId);
	}

	void setWeapon(@Nullable ItemStack weapon) {
		this.weapon = weapon;
	}

	void detach() {
		if (detached) {
			return;
		}
		this.detached = true;
		if (writable) {
			for (Slot slot : slots.values()) {
				if (!slot.active.isEmpty()) {
					endActive(slot, WeaponResourceEvents.MelodyEndReason.CLEARED);
				}
			}
		}
	}

	boolean isWritable() {
		return writable && !detached;
	}

	void requireActive() {
		if (detached || (writable && player != null && !HuntingModeApi.isCurrentWeapon(player, weapon))) {
			throw new IllegalStateException("Weapon resource state is no longer active");
		}
	}

	void requireWritable() {
		requireActive();
		if (!writable) {
			throw new IllegalStateException("Weapon resource state is read-only");
		}
	}

	WeaponResourceContext context() {
		return new WeaponResourceContext(player, weapon);
	}

	private void markSync() {
		if (isWritable()) {
			syncAction.run();
		}
	}

	private boolean firePre(WeaponResourceEvents.WeaponResourceEvent event) {
		publisher.accept(event);
		return !event.isCanceled();
	}

	private void fire(WeaponResourceEvents.WeaponResourceEvent event) {
		publisher.accept(event);
	}

	private Slot requireSlot(Slot slot) {
		requireActive();
		if (slot == null) {
			throw new IllegalArgumentException("Weapon resource slot is missing");
		}
		return slot;
	}

	private MeterDefinition requireMeter(Slot slot) {
		MeterDefinition meter = slot.definition.getMeter();
		if (meter == null) {
			throw new IllegalArgumentException("Resource has no meter view: " + slot.resourceId);
		}
		return meter;
	}

	private LoadoutDefinition requireLoadout(Slot slot) {
		LoadoutDefinition loadout = slot.definition.getLoadout();
		if (loadout == null) {
			throw new IllegalArgumentException("Resource has no loadout view: " + slot.resourceId);
		}
		return loadout;
	}

	private SequenceDefinition requireSequence(Slot slot) {
		SequenceDefinition sequence = slot.definition.getSequence();
		if (sequence == null) {
			throw new IllegalArgumentException("Resource has no sequence view: " + slot.resourceId);
		}
		return sequence;
	}

	private static int clampMeterLong(MeterDefinition meter, long value) {
		if (value <= meter.getMin()) {
			return meter.getMin();
		}
		if (value >= meter.getMax()) {
			return meter.getMax();
		}
		return (int) value;
	}

	// 前置事件可取消, 变更后统一标记同步
	boolean applyMeter(Slot slot, int target, WeaponResourceEvents.MeterOperation operation) {
		requireWritable();
		Slot current = requireSlot(slot);
		MeterDefinition meter = requireMeter(current);
		int oldValue = current.meterValue;
		int newValue = meter.clamp(target);
		if (oldValue == newValue) {
			return false;
		}
		WeaponResourceEvents.MeterBeforeChange pre = new WeaponResourceEvents.MeterBeforeChange(
				context(), current.resourceId, oldValue, newValue, operation);
		if (!firePre(pre)) {
			return false;
		}
		int oldStage = meter.getStage(oldValue);
		current.meterValue = newValue;
		markSync();
		int newStage = meter.getStage(newValue);
		fire(new WeaponResourceEvents.MeterChanged(context(), current.resourceId,
				oldValue, newValue, oldStage, newStage, operation));
		if (oldStage != newStage) {
			fire(new WeaponResourceEvents.MeterStageChanged(context(), current.resourceId,
					newValue, oldStage, newStage));
		}
		return true;
	}

	void setMeter(Slot slot, int value) {
		applyMeter(slot, value, WeaponResourceEvents.MeterOperation.SET);
	}

	int addMeter(Slot slot, int delta) {
		requireWritable();
		Slot current = requireSlot(slot);
		MeterDefinition meter = requireMeter(current);
		long target = (long) current.meterValue + delta;
		applyMeter(current, clampMeterLong(meter, target), WeaponResourceEvents.MeterOperation.ADD);
		return current.meterValue;
	}

	int consumeMeter(Slot slot, int amount) {
		if (amount < 0) {
			throw new IllegalArgumentException("Meter consumption cannot be negative");
		}
		requireWritable();
		Slot current = requireSlot(slot);
		MeterDefinition meter = requireMeter(current);
		int oldValue = current.meterValue;
		long target = (long) oldValue - amount;
		applyMeter(current, clampMeterLong(meter, target), WeaponResourceEvents.MeterOperation.CONSUME);
		return oldValue - current.meterValue;
	}

	void resetMeter(Slot slot) {
		Slot current = requireSlot(slot);
		requireMeter(current);
		applyMeter(current, current.initialMeter, WeaponResourceEvents.MeterOperation.RESET);
	}

	boolean applyLoadout(Slot slot, @Nullable ResourceLocation newSelected, int newLoaded,
			WeaponResourceEvents.LoadoutOperation operation) {
		requireWritable();
		Slot current = requireSlot(slot);
		requireLoadout(current);
		int loaded = newLoaded;
		if (newSelected != null) {
			LoadoutDefinition.Option option = current.findOption(newSelected);
			if (option == null) {
				throw new IllegalArgumentException("Loadout option is not available: " + newSelected);
			}
			int capacity = current.capacity(newSelected);
			if (loaded < 0) {
				loaded = 0;
			}
			if (loaded > capacity) {
				loaded = capacity;
			}
		} else {
			loaded = 0;
		}
		ResourceLocation oldSelected = current.selected;
		int oldLoaded = current.loaded;
		if (Objects.equals(oldSelected, newSelected) && oldLoaded == loaded) {
			return false;
		}
		WeaponResourceEvents.LoadoutBeforeChange pre = new WeaponResourceEvents.LoadoutBeforeChange(
				context(), current.resourceId, oldSelected, oldLoaded, newSelected, loaded, operation);
		if (!firePre(pre)) {
			return false;
		}
		current.selected = newSelected;
		current.loaded = loaded;
		markSync();
		fire(new WeaponResourceEvents.LoadoutChanged(context(), current.resourceId,
				oldSelected, oldLoaded, newSelected, loaded, operation));
		return true;
	}

	boolean selectLoadout(Slot slot, ResourceLocation optionId) {
		requireWritable();
		Slot current = requireSlot(slot);
		requireLoadout(current);
		Objects.requireNonNull(optionId, "optionId");
		if (current.findOption(optionId) == null) {
			throw new IllegalArgumentException("Loadout option is not available: " + optionId);
		}
		if (optionId.equals(current.selected)) {
			return false;
		}
		return applyLoadout(current, optionId, 0, WeaponResourceEvents.LoadoutOperation.SELECT);
	}

	int loadLoadout(Slot slot, int amount) {
		if (amount < 0) {
			throw new IllegalArgumentException("Loadout load amount cannot be negative");
		}
		requireWritable();
		Slot current = requireSlot(slot);
		requireLoadout(current);
		if (amount == 0 || current.selected == null) {
			return 0;
		}
		int oldLoaded = current.loaded;
		int capacity = current.capacity(current.selected);
		long target = (long) oldLoaded + amount;
		int newLoaded = target > capacity ? capacity : (int) target;
		if (newLoaded == oldLoaded) {
			return 0;
		}
		applyLoadout(current, current.selected, newLoaded, WeaponResourceEvents.LoadoutOperation.LOAD);
		return current.loaded - oldLoaded;
	}

	int reloadLoadout(Slot slot) {
		requireWritable();
		Slot current = requireSlot(slot);
		requireLoadout(current);
		if (current.selected == null) {
			return 0;
		}
		int capacity = current.capacity(current.selected);
		return loadLoadout(current, capacity - current.loaded);
	}

	int unloadLoadout(Slot slot) {
		requireWritable();
		Slot current = requireSlot(slot);
		requireLoadout(current);
		if (current.selected == null || current.loaded == 0) {
			return 0;
		}
		int oldLoaded = current.loaded;
		applyLoadout(current, current.selected, 0, WeaponResourceEvents.LoadoutOperation.UNLOAD);
		return oldLoaded - current.loaded;
	}

	void setLoaded(Slot slot, int amount) {
		if (amount < 0) {
			throw new IllegalArgumentException("Loaded amount cannot be negative");
		}
		requireWritable();
		Slot current = requireSlot(slot);
		requireLoadout(current);
		if (current.selected == null) {
			if (amount == 0) {
				return;
			}
			throw new IllegalStateException("No loadout option is selected");
		}
		int capacity = current.capacity(current.selected);
		int target = Math.min(amount, capacity);
		applyLoadout(current, current.selected, target, WeaponResourceEvents.LoadoutOperation.SET_AMOUNT);
	}

	int consumeLoadout(Slot slot, int amount) {
		if (amount < 0) {
			throw new IllegalArgumentException("Loadout consumption cannot be negative");
		}
		requireWritable();
		Slot current = requireSlot(slot);
		requireLoadout(current);
		if (amount == 0 || current.selected == null || current.loaded == 0) {
			return 0;
		}
		int oldLoaded = current.loaded;
		long target = (long) oldLoaded - amount;
		int newLoaded = target < 0 ? 0 : (int) target;
		applyLoadout(current, current.selected, newLoaded, WeaponResourceEvents.LoadoutOperation.CONSUME);
		return oldLoaded - current.loaded;
	}

	void resetLoadout(Slot slot) {
		requireWritable();
		Slot current = requireSlot(slot);
		requireLoadout(current);
		applyLoadout(current, current.initialSelected, current.initialLoaded, WeaponResourceEvents.LoadoutOperation.RESET);
	}

	private List<ResourceLocation> sequenceSnapshot(Slot slot) {
		List<ResourceLocation> result = new ArrayList<>(slot.notes.size());
		for (NoteEntry entry : slot.notes) {
			result.add(entry.noteId);
		}
		return result;
	}

	// 按后缀匹配当前窗口内可用的旋律
	private List<ResourceLocation> computeMatched(Slot slot) {
		List<ResourceLocation> sequence = sequenceSnapshot(slot);
		List<ResourceLocation> result = new ArrayList<>();
		SequenceDefinition definition = slot.definition.getSequence();
		for (ResourceLocation melodyId : slot.allowedMelodies) {
			MelodyDefinition melody = definition.getMelody(melodyId);
			List<ResourceLocation> pattern = melody.getNotes();
			if (pattern.isEmpty() || pattern.size() > sequence.size()) {
				continue;
			}
			int offset = sequence.size() - pattern.size();
			boolean matched = true;
			for (int index = 0; index < pattern.size(); index++) {
				if (!sequence.get(offset + index).equals(pattern.get(index))) {
					matched = false;
					break;
				}
			}
			if (matched) {
				result.add(melodyId);
			}
		}
		return result;
	}

	private boolean pruneSequence(Slot slot) {
		boolean changed = false;
		while (!slot.notes.isEmpty()) {
			NoteEntry first = slot.notes.get(0);
			if (currentTick - first.tick >= slot.matchWindowTicks) {
				slot.notes.remove(0);
				changed = true;
			} else {
				break;
			}
		}
		while (slot.notes.size() > slot.queueLimit) {
			slot.notes.remove(0);
			changed = true;
		}
		List<ResourceLocation> matched = computeMatched(slot);
		if (!matched.equals(slot.matched)) {
			slot.matched = matched;
			changed = true;
		}
		return changed;
	}

	boolean canInsertNote(Slot slot, ResourceLocation noteId) {
		requireActive();
		Slot current = requireSlot(slot);
		SequenceDefinition definition = requireSequence(current);
		if (noteId == null || !current.allowedNotes.contains(noteId)) {
			throw new IllegalArgumentException("Note is not available: " + noteId);
		}
		if (definition.getInsertRuleIds().isEmpty()) {
			return true;
		}
		SequenceInsertRule.Context context = new SequenceInsertRule.Context(context(), current.resourceId, noteId,
				sequenceSnapshot(current), List.copyOf(current.matched),
				List.copyOf(current.active.keySet()), current.mode);
		for (ResourceLocation ruleId : definition.getInsertRuleIds()) {
			if (!WeaponResourceRegistry.getInsertRule(ruleId).test(context)) {
				return false;
			}
		}
		return true;
	}

	// 打出音符并更新匹配, 奏击插入同样走此处
	boolean playNote(Slot slot, ResourceLocation noteId, boolean performance) {
		requireWritable();
		Slot current = requireSlot(slot);
		requireSequence(current);
		if (noteId == null || !current.allowedNotes.contains(noteId)) {
			throw new IllegalArgumentException("Note is not available: " + noteId);
		}
		if (performance && !canInsertNote(current, noteId)) {
			if (pruneSequence(current)) {
				markSync();
			}
			return false;
		}
		boolean pruned = pruneSequence(current);
		if (pruned) {
			markSync();
		}
		List<ResourceLocation> before = sequenceSnapshot(current);
		WeaponResourceEvents.NoteBeforePlayed pre = new WeaponResourceEvents.NoteBeforePlayed(
				context(), current.resourceId, noteId, before);
		if (!firePre(pre)) {
			return false;
		}
		current.notes.add(new NoteEntry(noteId, currentTick));
		while (current.notes.size() > current.queueLimit) {
			current.notes.remove(0);
		}
		current.matched = computeMatched(current);
		markSync();
		List<ResourceLocation> after = sequenceSnapshot(current);
		fire(new WeaponResourceEvents.NotePlayed(context(), current.resourceId,
				noteId, after, List.copyOf(current.matched)));
		for (ResourceLocation melodyId : current.matched) {
			fire(new WeaponResourceEvents.MelodyMatched(context(), current.resourceId, melodyId, after));
		}
		return true;
	}

	boolean insertNote(Slot slot, ResourceLocation noteId) {
		requireWritable();
		Slot current = requireSlot(slot);
		requireSequence(current);
		if (!canInsertNote(current, noteId)) {
			if (pruneSequence(current)) {
				markSync();
			}
			return false;
		}
		return playNote(current, noteId, false);
	}

	private int refreshRemaining(MelodyDefinition melody, int oldRemaining) {
		if (melody.getRefreshMode() == MelodyDefinition.RefreshMode.REFRESH) {
			return melody.getDurationTicks();
		}
		long sum = (long) oldRemaining + melody.getDurationTicks();
		int remaining = sum > melody.getMaxDurationTicks() ? melody.getMaxDurationTicks() : (int) sum;
		return Math.max(remaining, oldRemaining);
	}

	boolean activateMelody(Slot slot, ResourceLocation melodyId) {
		requireWritable();
		Slot current = requireSlot(slot);
		SequenceDefinition definition = requireSequence(current);
		MelodyDefinition melody = melodyId == null ? null : definition.getMelody(melodyId);
		if (melody == null || !current.allowedMelodies.contains(melodyId)) {
			throw new IllegalArgumentException("Melody is not available: " + melodyId);
		}
		if (!current.matched.contains(melodyId)) {
			return false;
		}
		ActiveMelody active = current.active.get(melodyId);
		WeaponResourceEvents.MelodyBeforeActivate pre = new WeaponResourceEvents.MelodyBeforeActivate(
				context(), current.resourceId, melodyId, active != null);
		if (!firePre(pre)) {
			return false;
		}
		if (active == null) {
			ActiveMelody activated = new ActiveMelody(melody.getDurationTicks());
			current.active.put(melodyId, activated);
			markSync();
			fire(new WeaponResourceEvents.MelodyActivated(context(), current.resourceId,
					melodyId, activated.remaining));
			fireEffect(current, melody, MelodyEffectContext.Phase.ACTIVATE, activated.remaining);
			return true;
		}
		int oldRemaining = active.remaining;
		int newRemaining = refreshRemaining(melody, oldRemaining);
		active.remaining = newRemaining;
		if (newRemaining != oldRemaining) {
			markSync();
		}
		fire(new WeaponResourceEvents.MelodyRefreshed(context(), current.resourceId,
				melodyId, newRemaining, false));
		fireEffect(current, melody, MelodyEffectContext.Phase.REFRESH, newRemaining);
		return true;
	}

	List<ResourceLocation> activateMatched(Slot slot) {
		requireWritable();
		Slot current = requireSlot(slot);
		requireSequence(current);
		List<ResourceLocation> activated = new ArrayList<>();
		for (ResourceLocation melodyId : List.copyOf(current.matched)) {
			if (current.matched.contains(melodyId) && activateMelody(current, melodyId)) {
				activated.add(melodyId);
			}
		}
		return activated;
	}

	boolean queueEncore(Slot slot, ResourceLocation melodyId) {
		requireWritable();
		Slot current = requireSlot(slot);
		SequenceDefinition definition = requireSequence(current);
		MelodyDefinition melody = melodyId == null ? null : definition.getMelody(melodyId);
		if (melody == null || !current.allowedMelodies.contains(melodyId)) {
			throw new IllegalArgumentException("Melody is not available: " + melodyId);
		}
		if (!current.active.containsKey(melodyId)) {
			return false;
		}
		if (current.encoreQueueLimit <= 0 || current.encore.size() >= current.encoreQueueLimit) {
			return false;
		}
		current.encore.addLast(melodyId);
		markSync();
		return true;
	}

	@Nullable ResourceLocation performEncore(Slot slot) {
		requireWritable();
		Slot current = requireSlot(slot);
		SequenceDefinition definition = requireSequence(current);
		boolean queued = false;
		while (!current.encore.isEmpty()) {
			ResourceLocation melodyId = current.encore.pollFirst();
			queued = true;
			ActiveMelody active = current.active.get(melodyId);
			if (active == null) {
				continue;
			}
			MelodyDefinition melody = definition.getMelody(melodyId);
			if (melody == null) {
				continue;
			}
			int oldRemaining = active.remaining;
			long sum = (long) oldRemaining + melody.getEncoreTicks();
			int newRemaining = sum > melody.getMaxDurationTicks() ? melody.getMaxDurationTicks() : (int) sum;
			newRemaining = Math.max(newRemaining, oldRemaining);
			active.remaining = newRemaining;
			markSync();
			fire(new WeaponResourceEvents.MelodyRefreshed(context(), current.resourceId,
					melodyId, newRemaining, true));
			fireEffect(current, melody, MelodyEffectContext.Phase.ENCORE, newRemaining);
			return melodyId;
		}
		if (queued) {
			markSync();
		}
		return null;
	}

	void clearSequence(Slot slot) {
		requireWritable();
		Slot current = requireSlot(slot);
		requireSequence(current);
		if (current.notes.isEmpty() && current.matched.isEmpty()) {
			return;
		}
		current.notes.clear();
		current.matched = new ArrayList<>();
		markSync();
	}

	void clearActiveMelodies(Slot slot) {
		requireWritable();
		Slot current = requireSlot(slot);
		requireSequence(current);
		endActive(current, WeaponResourceEvents.MelodyEndReason.CLEARED);
	}

	private void endActive(Slot slot, WeaponResourceEvents.MelodyEndReason reason) {
		List<ResourceLocation> ids = new ArrayList<>(slot.active.keySet());
		boolean changed = !ids.isEmpty() || !slot.encore.isEmpty();
		slot.active.clear();
		slot.encore.clear();
		if (!changed) {
			return;
		}
		markSync();
		SequenceDefinition definition = slot.definition.getSequence();
		for (ResourceLocation melodyId : ids) {
			MelodyDefinition melody = definition.getMelody(melodyId);
			fire(new WeaponResourceEvents.MelodyEnded(context(), slot.resourceId, melodyId, reason));
			if (melody != null) {
				fireEffect(slot, melody, MelodyEffectContext.Phase.END, 0);
			}
		}
	}

	void resetSequence(Slot slot) {
		requireWritable();
		Slot current = requireSlot(slot);
		requireSequence(current);
		boolean changed = !current.notes.isEmpty() || !current.matched.isEmpty()
				|| !current.active.isEmpty() || !current.encore.isEmpty();
		List<ResourceLocation> activeIds = new ArrayList<>(current.active.keySet());
		current.notes.clear();
		current.matched = new ArrayList<>();
		current.active.clear();
		current.encore.clear();
		if (!changed) {
			return;
		}
		markSync();
		SequenceDefinition definition = current.definition.getSequence();
		for (ResourceLocation melodyId : activeIds) {
			MelodyDefinition melody = definition.getMelody(melodyId);
			fire(new WeaponResourceEvents.MelodyEnded(context(), current.resourceId,
					melodyId, WeaponResourceEvents.MelodyEndReason.RESET));
			if (melody != null) {
				fireEffect(current, melody, MelodyEffectContext.Phase.END, 0);
			}
		}
	}

	void resetSlot(Slot slot) {
		requireWritable();
		Slot current = requireSlot(slot);
		if (current.definition.getMeter() != null) {
			resetMeter(current);
		}
		if (current.definition.getLoadout() != null) {
			resetLoadout(current);
		}
		if (current.definition.getSequence() != null) {
			resetSequence(current);
		}
	}

	void resetAll() {
		requireWritable();
		for (Slot slot : slots.values()) {
			resetSlot(slot);
		}
	}

	// 推进音符窗口与旋律计时, 到期结束旋律
	void tick() {
		requireWritable();
		currentTick++;
		for (Slot slot : slots.values()) {
			if (slot.definition.getSequence() == null) {
				continue;
			}
			boolean changed = pruneSequence(slot);
			List<ResourceLocation> ended = new ArrayList<>();
			List<ResourceLocation> ticking = new ArrayList<>();
			Iterator<Map.Entry<ResourceLocation, ActiveMelody>> iterator = slot.active.entrySet().iterator();
			while (iterator.hasNext()) {
				Map.Entry<ResourceLocation, ActiveMelody> entry = iterator.next();
				ActiveMelody active = entry.getValue();
				active.remaining--;
				if (active.remaining <= 0) {
					iterator.remove();
					ended.add(entry.getKey());
					changed = true;
				} else {
					ticking.add(entry.getKey());
					changed = true;
				}
			}
			if (changed) {
				markSync();
			}
			SequenceDefinition definition = slot.definition.getSequence();
			for (ResourceLocation melodyId : ended) {
				MelodyDefinition melody = definition.getMelody(melodyId);
				fire(new WeaponResourceEvents.MelodyEnded(context(), slot.resourceId,
						melodyId, WeaponResourceEvents.MelodyEndReason.EXPIRED));
				if (melody != null) {
					fireEffect(slot, melody, MelodyEffectContext.Phase.END, 0);
				}
			}
			for (ResourceLocation melodyId : ticking) {
				ActiveMelody active = slot.active.get(melodyId);
				if (active == null) {
					continue;
				}
				MelodyDefinition melody = definition.getMelody(melodyId);
				if (melody != null) {
					fireEffect(slot, melody, MelodyEffectContext.Phase.TICK, active.remaining);
				}
			}
		}
	}

	private void fireEffect(Slot slot, MelodyDefinition melody, MelodyEffectContext.Phase phase, int remaining) {
		WeaponResourceContext context = context();
		for (ResourceLocation effectId : melody.getEffectIds()) {
			WeaponResourceRegistry.getMelodyEffect(effectId).apply(
					new MelodyEffectContext(context, slot.resourceId, melody, phase, remaining));
		}
	}

	// 导出运行状态供同步或会话暂存
	CompoundTag toTag() {
		requireActive();
		CompoundTag root = new CompoundTag();
		root.putInt("version", TAG_VERSION);
		root.putString("weapon", profile.getWeaponId().toString());
		CompoundTag resources = new CompoundTag();
		for (Slot slot : slots.values()) {
			CompoundTag data = new CompoundTag();
			if (slot.definition.getMeter() != null) {
				data.putInt("meter", slot.meterValue);
			}
			if (slot.definition.getLoadout() != null) {
				if (slot.selected != null) {
					data.putString("selected", slot.selected.toString());
				}
				data.putInt("loaded", slot.loaded);
			}
			if (slot.definition.getSequence() != null) {
				writeStringList(data, "notes", sequenceSnapshot(slot));
				ListTag activeList = new ListTag();
				for (Map.Entry<ResourceLocation, ActiveMelody> entry : slot.active.entrySet()) {
					CompoundTag active = new CompoundTag();
					active.putString("id", entry.getKey().toString());
					active.putInt("remaining", entry.getValue().remaining);
					activeList.add(active);
				}
				data.put("active", activeList);
				writeStringList(data, "encore", new ArrayList<>(slot.encore));
			}
			resources.put(slot.resourceId.toString(), data);
		}
		root.put("resources", resources);
		return root;
	}

	// 按资源 id 回填镜像数据并过滤非法条目
	private void applyTag(CompoundTag root) {
		CompoundTag resources = root.getCompound("resources");
		for (Slot slot : slots.values()) {
			String key = slot.resourceId.toString();
			if (!resources.contains(key, Tag.TAG_COMPOUND)) {
				continue;
			}
			CompoundTag data = resources.getCompound(key);
			readMeter(slot, data);
			readLoadout(slot, data);
			readSequence(slot, data);
		}
	}

	private void readMeter(Slot slot, CompoundTag data) {
		if (slot.definition.getMeter() == null) {
			return;
		}
		if (data.contains("meter", Tag.TAG_INT)) {
			slot.meterValue = slot.definition.getMeter().clamp(data.getInt("meter"));
		}
	}

	private void readLoadout(Slot slot, CompoundTag data) {
		if (slot.definition.getLoadout() == null) {
			return;
		}
		ResourceLocation selected = null;
		if (data.contains("selected", Tag.TAG_STRING)) {
			ResourceLocation parsed = ResourceLocation.tryParse(data.getString("selected"));
			if (parsed != null && slot.findOption(parsed) != null) {
				selected = parsed;
			}
		}
		int loaded = 0;
		if (selected != null && data.contains("loaded", Tag.TAG_INT)) {
			loaded = Math.max(0, Math.min(slot.capacity(selected), data.getInt("loaded")));
		}
		slot.selected = selected;
		slot.loaded = loaded;
	}

	private void readSequence(Slot slot, CompoundTag data) {
		if (slot.definition.getSequence() == null) {
			return;
		}
		List<ResourceLocation> notes = readStringList(data, "notes");
		List<ResourceLocation> filteredNotes = new ArrayList<>();
		for (ResourceLocation noteId : notes) {
			if (slot.allowedNotes.contains(noteId)) {
				filteredNotes.add(noteId);
			}
		}
		while (filteredNotes.size() > slot.queueLimit) {
			filteredNotes.remove(0);
		}
		slot.notes.clear();
		for (ResourceLocation noteId : filteredNotes) {
			slot.notes.add(new NoteEntry(noteId, currentTick));
		}
		slot.matched = computeMatched(slot);
		slot.active.clear();
		if (data.contains("active", Tag.TAG_LIST)) {
			ListTag activeList = data.getList("active", Tag.TAG_COMPOUND);
			for (int index = 0; index < activeList.size(); index++) {
				CompoundTag activeData = activeList.getCompound(index);
				if (!activeData.contains("id", Tag.TAG_STRING) || !activeData.contains("remaining", Tag.TAG_INT)) {
					continue;
				}
				ResourceLocation melodyId = ResourceLocation.tryParse(activeData.getString("id"));
				int remaining = activeData.getInt("remaining");
				if (melodyId == null || !slot.allowedMelodies.contains(melodyId) || remaining <= 0) {
					continue;
				}
				MelodyDefinition melody = slot.definition.getSequence().getMelody(melodyId);
				if (melody != null) {
					slot.active.put(melodyId, new ActiveMelody(Math.min(remaining, melody.getMaxDurationTicks())));
				}
			}
		}
		slot.encore.clear();
		List<ResourceLocation> encore = readStringList(data, "encore");
		int limit = slot.encoreQueueLimit;
		for (ResourceLocation melodyId : encore) {
			if (limit <= 0) {
				break;
			}
			if (slot.allowedMelodies.contains(melodyId) && slot.encore.size() < limit) {
				slot.encore.addLast(melodyId);
			}
		}
	}

	private static void writeStringList(CompoundTag tag, String key, List<ResourceLocation> ids) {
		ListTag list = new ListTag();
		for (ResourceLocation id : ids) {
			list.add(StringTag.valueOf(id.toString()));
		}
		tag.put(key, list);
	}

	private static List<ResourceLocation> readStringList(CompoundTag tag, String key) {
		List<ResourceLocation> result = new ArrayList<>();
		if (!tag.contains(key, Tag.TAG_LIST)) {
			return result;
		}
		ListTag list = tag.getList(key, Tag.TAG_STRING);
		for (int index = 0; index < list.size(); index++) {
			ResourceLocation id = ResourceLocation.tryParse(list.getString(index));
			if (id != null) {
				result.add(id);
			}
		}
		return result;
	}

	static class Slot {
		final ResourceLocation resourceId;
		final WeaponResourceDefinition definition;
		final int initialMeter;
		int meterValue;
		final List<LoadoutDefinition.Option> options;
		final Map<ResourceLocation, Integer> capacities;
		final @Nullable ResourceLocation initialSelected;
		final int initialLoaded;
		@Nullable ResourceLocation selected;
		int loaded;
		final List<ResourceLocation> allowedNotes;
		final List<ResourceLocation> allowedMelodies;
		final SequenceDefinition.PerformanceMode mode;
		final int matchWindowTicks;
		final int queueLimit;
		final int encoreQueueLimit;
		final List<NoteEntry> notes = new ArrayList<>();
		List<ResourceLocation> matched = new ArrayList<>();
		final Map<ResourceLocation, ActiveMelody> active = new LinkedHashMap<>();
		final ArrayDeque<ResourceLocation> encore = new ArrayDeque<>();

		Slot(WeaponResourceProfile.Binding binding, WeaponResourceDefinition definition) {
			this.resourceId = definition.getId();
			this.definition = definition;
			this.initialMeter = binding.getMeterInitial() != null
					? binding.getMeterInitial() : definition.getMeter() == null ? 0 : definition.getMeter().getInitial();
			this.meterValue = initialMeter;
			LoadoutDefinition loadoutDefinition = definition.getLoadout();
			List<LoadoutDefinition.Option> optionList = new ArrayList<>();
			Map<ResourceLocation, Integer> capacityMap = new LinkedHashMap<>();
			ResourceLocation selectedOption = null;
			int selectedLoaded = 0;
			if (loadoutDefinition != null) {
				WeaponResourceProfile.LoadoutProfile loadoutProfile = binding.getLoadout();
				if (loadoutProfile != null) {
					for (Map.Entry<ResourceLocation, Integer> entry : loadoutProfile.getCapacities().entrySet()) {
						LoadoutDefinition.Option option = loadoutDefinition.getOption(entry.getKey());
						if (option != null) {
							optionList.add(option);
							capacityMap.put(entry.getKey(), entry.getValue());
						}
					}
					selectedOption = loadoutProfile.getInitialOption();
					selectedLoaded = loadoutProfile.getInitialLoaded();
				} else {
					for (LoadoutDefinition.Option option : loadoutDefinition.getOptions()) {
						optionList.add(option);
						capacityMap.put(option.getId(), option.getDefaultCapacity());
					}
				}
			}
			this.options = List.copyOf(optionList);
			this.capacities = Map.copyOf(capacityMap);
			this.initialSelected = selectedOption;
			this.initialLoaded = selectedLoaded;
			this.selected = selectedOption;
			this.loaded = selectedLoaded;
			SequenceDefinition sequence = definition.getSequence();
			WeaponResourceProfile.SequenceProfile sequenceProfile = binding.getSequence() != null
					? binding.getSequence() : WeaponResourceProfile.SequenceProfile.builder().build();
			if (sequence != null) {
				this.allowedNotes = sequenceProfile.getNotes() == null
						? sequence.getNoteIds() : List.copyOf(sequenceProfile.getNotes());
				this.allowedMelodies = sequenceProfile.getMelodies() == null
						? sequence.getMelodyIds() : List.copyOf(sequenceProfile.getMelodies());
				this.mode = sequenceProfile.getMode();
				this.matchWindowTicks = sequenceProfile.getMatchWindowTicks();
				this.queueLimit = sequenceProfile.getQueueLimit();
				this.encoreQueueLimit = sequenceProfile.getEncoreQueueLimit();
			} else {
				this.allowedNotes = List.of();
				this.allowedMelodies = List.of();
				this.mode = SequenceDefinition.PerformanceMode.WORLD;
				this.matchWindowTicks = 1;
				this.queueLimit = 1;
				this.encoreQueueLimit = 0;
			}
		}

		@Nullable LoadoutDefinition.Option findOption(ResourceLocation optionId) {
			for (LoadoutDefinition.Option option : options) {
				if (option.getId().equals(optionId)) {
					return option;
				}
			}
			return null;
		}

		int capacity(ResourceLocation optionId) {
			Integer capacity = capacities.get(optionId);
			return capacity == null ? 0 : capacity;
		}
	}

	static class NoteEntry {
		final ResourceLocation noteId;
		final long tick;

		NoteEntry(ResourceLocation noteId, long tick) {
			this.noteId = noteId;
			this.tick = tick;
		}
	}

	static class ActiveMelody {
		int remaining;

		ActiveMelody(int remaining) {
			this.remaining = remaining;
		}
	}
}