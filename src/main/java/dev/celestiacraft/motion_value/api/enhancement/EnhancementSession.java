package dev.celestiacraft.motion_value.api.enhancement;

import dev.celestiacraft.motion_value.api.modifier.ModifierApi;
import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.modifier.ModifierSnapshot;
import dev.celestiacraft.motion_value.api.rule.Condition;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import lombok.AccessLevel;
import lombok.Getter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

class EnhancementSession {
	interface ConditionTester {
		boolean test(Condition condition, RuleContext context);
	}

	private static class Slot {
		private final ResourceLocation id;
		private final EnhancementDefinition definition;
		private int level;
		private boolean lit;
		private int remainingTicks;
		private boolean focusEnabled;

		// 建立强化态运行时槽位
		private Slot(ResourceLocation id, EnhancementDefinition definition) {
			this.id = id;
			this.definition = definition;
		}

		private boolean isActive() {
			if (definition instanceof LevelEnhancementDefinition) {
				return level > 0;
			}
			return lit;
		}
	}

	private final @Nullable Player player;
	@Getter(AccessLevel.PACKAGE)
	private final boolean readOnly;
	private final Map<ResourceLocation, Slot> slots;
	private final @Nullable Consumer<WeaponEnhancementEvents.EnhancementEvent> publisher;
	private final @Nullable Runnable syncAction;
	private final @Nullable ConditionTester conditionTester;
	@Getter(AccessLevel.PACKAGE)
	private @Nullable ItemStack itemStack;

	// 按当前武器的绑定建立会话
	EnhancementSession(ItemStack weapon, @Nullable Player player, boolean readOnly,
			@Nullable Consumer<WeaponEnhancementEvents.EnhancementEvent> publisher,
			@Nullable Runnable syncAction, @Nullable ConditionTester conditionTester) {
		this(Objects.requireNonNull(weapon, "weapon"), player, readOnly,
				WeaponEnhancementRegistry.getBoundEnhancements(weapon.getItem()),
				publisher, syncAction, conditionTester);
	}

	// 仅按 id 集合建立会话, 供独立测试注入
	EnhancementSession(@Nullable ItemStack weapon, @Nullable Player player, boolean readOnly,
			List<ResourceLocation> boundIds,
			@Nullable Consumer<WeaponEnhancementEvents.EnhancementEvent> publisher,
			@Nullable Runnable syncAction, @Nullable ConditionTester conditionTester) {
		this.itemStack = weapon;
		this.player = player;
		this.readOnly = readOnly;
		this.publisher = publisher;
		this.syncAction = syncAction;
		this.conditionTester = conditionTester;
		Map<ResourceLocation, Slot> map = new LinkedHashMap<>();
		for (ResourceLocation id : boundIds) {
			EnhancementDefinition definition = WeaponEnhancementRegistry.getDefinition(id);
			if (definition != null) {
				map.put(id, new Slot(id, definition));
			}
		}
		this.slots = Collections.unmodifiableMap(map);
	}

	synchronized void setWeapon(ItemStack weapon) {
		this.itemStack = Objects.requireNonNull(weapon, "weapon");
	}

	// 推进布尔标记倒计时, 到期按定义熄灭或保持点亮
	synchronized void tick() {
		if (readOnly) {
			return;
		}
		boolean changed = false;
		for (Map.Entry<ResourceLocation, Slot> entry : slots.entrySet()) {
			Slot slot = entry.getValue();
			if (!(slot.definition instanceof FlagEnhancementDefinition flag)) {
				continue;
			}
			if (!slot.lit || flag.getDurationTicks() <= 0 || slot.remainingTicks <= 0) {
				continue;
			}
			slot.remainingTicks--;
			changed = true;
			if (slot.remainingTicks == 0) {
				publish(new WeaponEnhancementEvents.FlagExpired(context(), slot.id, slot.definition.getType()));
				if (slot.lit && slot.remainingTicks == 0
						&& flag.getExpireBehavior() == FlagEnhancementDefinition.ExpireBehavior.EXTINGUISH) {
					slot.lit = false;
					slot.focusEnabled = false;
					publish(new WeaponEnhancementEvents.FlagExtinguished(context(), slot.id,
							slot.definition.getType(), WeaponEnhancementEvents.FlagExtinguished.Reason.EXPIRED));
					publish(new WeaponEnhancementEvents.Exited(context(), slot.id, slot.definition.getType(), 1));
				}
			}
		}
		if (changed) {
			markSync();
		}
	}

	synchronized List<ResourceLocation> getActiveEnhancements() {
		List<ResourceLocation> active = new ArrayList<>();
		for (Slot slot : slots.values()) {
			if (slot.isActive()) {
				active.add(slot.id);
			}
		}
		return List.copyOf(active);
	}

	synchronized boolean isAvailable(@Nullable ResourceLocation id) {
		return id != null && slots.containsKey(id);
	}

	synchronized boolean isActive(@Nullable ResourceLocation id) {
		Slot slot = find(id);
		return slot != null && slot.isActive();
	}

	synchronized int getLevel(@Nullable ResourceLocation id) {
		Slot slot = find(id);
		if (slot != null && slot.definition instanceof LevelEnhancementDefinition) {
			return slot.level;
		}
		return 0;
	}

	synchronized int getRemainingTicks(@Nullable ResourceLocation id) {
		Slot slot = find(id);
		if (slot != null && slot.definition instanceof FlagEnhancementDefinition flag && slot.lit) {
			return flag.getDurationTicks() > 0 ? slot.remainingTicks : 0;
		}
		return 0;
	}

	synchronized boolean isFocusModeEnabled(@Nullable ResourceLocation id) {
		Slot slot = find(id);
		return slot != null && slot.definition.supportsFocusMode() && slot.isActive() && slot.focusEnabled;
	}

	// 开启或关闭支持集中模式的激活态
	synchronized boolean setFocusModeEnabled(ResourceLocation id, boolean enabled) {
		ensureWritable();
		Slot slot = requireSlot(id);
		if (!slot.definition.supportsFocusMode() || !slot.isActive()) {
			return false;
		}
		if (slot.focusEnabled == enabled) {
			return false;
		}
		slot.focusEnabled = enabled;
		markSync();
		return true;
	}

	// 满足进入条件后进入等级强化态或修改已有等级
	synchronized boolean enterLevel(ResourceLocation id, int level, RuleValues values) {
		ensureWritable();
		Objects.requireNonNull(values, "values");
		Slot slot = requireSlot(id);
		LevelEnhancementDefinition definition = requireLevelDefinition(slot);
		if (level < 1 || level > definition.getMaxLevel()) {
			throw new IllegalArgumentException("level out of range: " + level);
		}
		return changeLevel(slot, level, values);
	}

	// 将等级限幅到定义范围, 跨过零时使用空规则值判断进入条件
	synchronized boolean setLevel(ResourceLocation id, int level) {
		ensureWritable();
		Slot slot = requireSlot(id);
		LevelEnhancementDefinition definition = requireLevelDefinition(slot);
		int clamped = Math.max(0, Math.min(definition.getMaxLevel(), level));
		return changeLevel(slot, clamped, RuleValues.EMPTY);
	}

	// 按增量调整等级并在上下限处截断
	synchronized boolean addLevel(ResourceLocation id, int delta) {
		ensureWritable();
		Slot slot = requireSlot(id);
		LevelEnhancementDefinition definition = requireLevelDefinition(slot);
		long target = (long) slot.level + delta;
		int clamped = target <= 0 ? 0 : target >= definition.getMaxLevel() ? definition.getMaxLevel() : (int) target;
		return changeLevel(slot, clamped, RuleValues.EMPTY);
	}

	private boolean changeLevel(Slot slot, int newLevel, RuleValues values) {
		int oldLevel = slot.level;
		if (newLevel == oldLevel) {
			return false;
		}
		LevelEnhancementDefinition definition = requireLevelDefinition(slot);
		if (oldLevel == 0 && newLevel > 0) {
			if (!meetsCondition(definition, values)) {
				return false;
			}
			WeaponEnhancementEvents.Entering entering = new WeaponEnhancementEvents.Entering(context(), slot.id,
					definition.getType(), newLevel);
			publish(entering);
			if (entering.isCanceled()) {
				return false;
			}
			newLevel = Math.max(1, Math.min(definition.getMaxLevel(), entering.getLevel()));
		} else if (oldLevel > 0 && newLevel == 0) {
			WeaponEnhancementEvents.Exiting exiting = new WeaponEnhancementEvents.Exiting(context(), slot.id,
					definition.getType(), oldLevel);
			publish(exiting);
			if (exiting.isCanceled()) {
				return false;
			}
		}
		WeaponEnhancementEvents.LevelChanging changing = new WeaponEnhancementEvents.LevelChanging(context(), slot.id,
				definition.getType(), oldLevel, newLevel);
		publish(changing);
		if (changing.isCanceled()) {
			return false;
		}
		slot.level = newLevel;
		if (newLevel == 0) {
			slot.focusEnabled = false;
		}
		publish(new WeaponEnhancementEvents.LevelChanged(context(), slot.id, definition.getType(), oldLevel, newLevel));
		if (oldLevel == 0 && newLevel > 0) {
			publish(new WeaponEnhancementEvents.Entered(context(), slot.id, definition.getType(), newLevel));
		} else if (oldLevel > 0 && newLevel == 0) {
			publish(new WeaponEnhancementEvents.Exited(context(), slot.id, definition.getType(), oldLevel));
		}
		markSync();
		return true;
	}

	// 条件满足时点亮布尔标记, 已点亮则按刷新策略处理
	synchronized boolean enterFlag(ResourceLocation id, RuleValues values) {
		ensureWritable();
		Objects.requireNonNull(values, "values");
		Slot slot = requireSlot(id);
		FlagEnhancementDefinition definition = requireFlagDefinition(slot);
		if (slot.lit) {
			return refreshFlagInternal(slot);
		}
		if (!meetsCondition(definition, values)) {
			return false;
		}
		WeaponEnhancementEvents.Entering entering = new WeaponEnhancementEvents.Entering(context(), slot.id,
				definition.getType(), 1);
		publish(entering);
		if (entering.isCanceled()) {
			return false;
		}
		slot.lit = true;
		slot.remainingTicks = definition.getDurationTicks() > 0 ? definition.getDurationTicks() : 0;
		slot.focusEnabled = false;
		publish(new WeaponEnhancementEvents.Entered(context(), slot.id, definition.getType(), 1));
		publish(new WeaponEnhancementEvents.FlagLit(context(), slot.id, definition.getType(), slot.remainingTicks));
		markSync();
		return true;
	}

	// 仅刷新已点亮的布尔标记
	synchronized boolean refreshFlag(ResourceLocation id) {
		ensureWritable();
		Slot slot = requireSlot(id);
		requireFlagDefinition(slot);
		if (!slot.lit) {
			return false;
		}
		return refreshFlagInternal(slot);
	}

	private boolean refreshFlagInternal(Slot slot) {
		FlagEnhancementDefinition definition = requireFlagDefinition(slot);
		WeaponEnhancementEvents.FlagRefreshing refreshing = new WeaponEnhancementEvents.FlagRefreshing(context(),
				slot.id, definition.getType(), slot.remainingTicks);
		publish(refreshing);
		if (refreshing.isCanceled()) {
			return false;
		}
		int oldRemaining = slot.remainingTicks;
		int updated = computeRefresh(definition, oldRemaining);
		if (updated != oldRemaining) {
			slot.remainingTicks = updated;
			markSync();
		}
		publish(new WeaponEnhancementEvents.FlagRefreshed(context(), slot.id, definition.getType(),
				oldRemaining, updated));
		return true;
	}

	private static int computeRefresh(FlagEnhancementDefinition definition, int remainingTicks) {
		int duration = definition.getDurationTicks();
		if (duration <= 0) {
			return 0;
		}
		if (definition.getRefreshPolicy() == FlagEnhancementDefinition.RefreshPolicy.RESET) {
			return duration;
		}
		if (definition.getRefreshPolicy() == FlagEnhancementDefinition.RefreshPolicy.KEEP_REMAINING) {
			return remainingTicks;
		}
		long extended = (long) remainingTicks + duration;
		return (int) Math.min((long) definition.getMaxDurationTicks(), extended);
	}

	// 主动熄灭已点亮的布尔标记
	synchronized boolean extinguishFlag(ResourceLocation id) {
		ensureWritable();
		Slot slot = requireSlot(id);
		requireFlagDefinition(slot);
		if (!slot.lit) {
			return false;
		}
		return extinguishFlagInternal(slot);
	}

	private boolean extinguishFlagInternal(Slot slot) {
		WeaponEnhancementEvents.Exiting exiting = new WeaponEnhancementEvents.Exiting(context(), slot.id,
				slot.definition.getType(), 1);
		publish(exiting);
		if (exiting.isCanceled()) {
			return false;
		}
		slot.lit = false;
		slot.remainingTicks = 0;
		slot.focusEnabled = false;
		publish(new WeaponEnhancementEvents.FlagExtinguished(context(), slot.id, slot.definition.getType(),
				WeaponEnhancementEvents.FlagExtinguished.Reason.MANUAL));
		publish(new WeaponEnhancementEvents.Exited(context(), slot.id, slot.definition.getType(), 1));
		markSync();
		return true;
	}

	// 按类型退出强化态
	synchronized boolean exit(ResourceLocation id) {
		ensureWritable();
		Slot slot = requireSlot(id);
		if (slot.definition instanceof LevelEnhancementDefinition) {
			if (slot.level == 0) {
				return false;
			}
			return changeLevel(slot, 0, RuleValues.EMPTY);
		}
		requireFlagDefinition(slot);
		if (!slot.lit) {
			return false;
		}
		return extinguishFlagInternal(slot);
	}

	// 武器失效时强制退出，允许使用方撤销布尔增益
	synchronized void clear() {
		for (Slot slot : slots.values()) {
			if (!slot.isActive()) {
				continue;
			}
			int previous = slot.lit ? 1 : slot.level;
			slot.focusEnabled = false;
			slot.level = 0;
			if (slot.lit) {
				slot.lit = false;
				slot.remainingTicks = 0;
				publish(new WeaponEnhancementEvents.FlagExtinguished(context(), slot.id,
						slot.definition.getType(), WeaponEnhancementEvents.FlagExtinguished.Reason.WEAPON_CLEARED));
			} else {
				publish(new WeaponEnhancementEvents.LevelChanged(context(), slot.id, slot.definition.getType(), previous, 0));
			}
			publish(new WeaponEnhancementEvents.Exited(context(), slot.id, slot.definition.getType(), previous));
		}
	}

	synchronized List<ModifierEntry> entries() {
		List<ModifierEntry> entries = new ArrayList<>();
		for (Slot slot : slots.values()) {
			if (slot.definition instanceof LevelEnhancementDefinition definition && slot.level > 0) {
				entries.addAll(definition.getModifiers(slot.level));
			}
		}
		return List.copyOf(entries);
	}

	synchronized ModifierSnapshot modifiers() {
		return ModifierApi.snapshot(entries());
	}

	// 导出激活中的强化态与集中模式状态
	synchronized CompoundTag toTag() {
		CompoundTag root = new CompoundTag();
		root.putInt("version", 1);
		CompoundTag states = new CompoundTag();
		for (Slot slot : slots.values()) {
			if (!slot.isActive()) {
				continue;
			}
			CompoundTag data = new CompoundTag();
			if (slot.definition instanceof LevelEnhancementDefinition) {
				data.putInt("level", slot.level);
			} else {
				data.putBoolean("lit", slot.lit);
				data.putInt("remaining", slot.remainingTicks);
			}
			if (slot.focusEnabled) {
				data.putBoolean("focus", true);
			}
			states.put(slot.id.toString(), data);
		}
		root.put("states", states);
		return root;
	}

	// 按资源 id 填充只读镜像并过滤非法字段
	synchronized void applyTag(CompoundTag tag) {
		if (!tag.contains("version", Tag.TAG_INT) || tag.getInt("version") != 1) {
			return;
		}
		if (!tag.contains("states", Tag.TAG_COMPOUND)) {
			return;
		}
		CompoundTag states = tag.getCompound("states");
		for (Slot slot : slots.values()) {
			String key = slot.id.toString();
			if (!states.contains(key, Tag.TAG_COMPOUND)) {
				continue;
			}
			CompoundTag data = states.getCompound(key);
			if (slot.definition instanceof LevelEnhancementDefinition definition) {
				int level = Math.max(0, Math.min(definition.getMaxLevel(), data.getInt("level")));
				slot.level = level;
				slot.focusEnabled = level > 0 && definition.supportsFocusMode() && data.getBoolean("focus");
			} else if (slot.definition instanceof FlagEnhancementDefinition definition) {
				boolean lit = data.getBoolean("lit");
				slot.lit = lit;
				if (lit) {
					int remaining = data.getInt("remaining");
					if (definition.getDurationTicks() > 0) {
						remaining = Math.max(0, Math.min(definition.getMaxDurationTicks(), remaining));
					} else {
						remaining = 0;
					}
					slot.remainingTicks = remaining;
					slot.focusEnabled = definition.supportsFocusMode() && data.getBoolean("focus");
				} else {
					slot.remainingTicks = 0;
					slot.focusEnabled = false;
				}
			}
		}
	}

	private boolean meetsCondition(EnhancementDefinition definition, RuleValues values) {
		Condition condition = definition.getEnterCondition();
		if (condition == Condition.ALWAYS) {
			return true;
		}
		RuleContext context = new RuleContext(player, player, null, null, 0, values);
		if (conditionTester == null) {
			return condition.test(context);
		}
		return conditionTester.test(condition, context);
	}

	private Slot find(@Nullable ResourceLocation id) {
		if (id == null) {
			return null;
		}
		return slots.get(id);
	}

	private Slot requireSlot(ResourceLocation id) {
		Objects.requireNonNull(id, "enhancementId");
		Slot slot = slots.get(id);
		if (slot == null) {
			throw new IllegalArgumentException("Enhancement is not bound to this weapon: " + id);
		}
		return slot;
	}

	private LevelEnhancementDefinition requireLevelDefinition(Slot slot) {
		if (!(slot.definition instanceof LevelEnhancementDefinition definition)) {
			throw new IllegalArgumentException("Not a level enhancement: " + slot.id);
		}
		return definition;
	}

	private FlagEnhancementDefinition requireFlagDefinition(Slot slot) {
		if (!(slot.definition instanceof FlagEnhancementDefinition definition)) {
			throw new IllegalArgumentException("Not a flag enhancement: " + slot.id);
		}
		return definition;
	}

	private EnhancementContext context() {
		return new EnhancementContext(player, itemStack);
	}

	private void publish(WeaponEnhancementEvents.EnhancementEvent event) {
		if (publisher != null) {
			publisher.accept(event);
		}
	}

	private void markSync() {
		if (!readOnly && syncAction != null) {
			syncAction.run();
		}
	}

	private void ensureWritable() {
		if (readOnly) {
			throw new IllegalStateException("Enhancement mirror is read-only");
		}
	}
}