package dev.celestiacraft.motion_value.api.action;

import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.reaction.ReactionHandlers;
import dev.celestiacraft.motion_value.api.reaction.ReactionWindow;
import dev.celestiacraft.motion_value.common.event.ReactionEvents;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;

public class ActionWindows {
	private static final Map<LivingEntity, ActorState> STATES = new WeakHashMap<>();
	private static final AtomicLong SEQUENCE = new AtomicLong(1L);

	private ActionWindows() {
	}

	// 按动作逻辑 tick 同步当前招式的反应窗口
	public static void update(LivingEntity actor, MoveDefinition move, int tick) {
		Objects.requireNonNull(actor, "actor");
		Objects.requireNonNull(move, "move");
		if (tick < 0) {
			throw new IllegalArgumentException("Action tick must be non-negative");
		}
		List<ReactionWindow> windows = move.getAction().getReactionWindows();
		boolean live;
		synchronized (STATES) {
			ActorState state = STATES.get(actor);
			if (state == null) {
				state = new ActorState();
				STATES.put(actor, state);
			}
			if (state.move != move || tick < state.tick) {
				removeMoveEntries(state);
			}
			state.move = move;
			state.tick = tick;
			pruneExpired(state, actor.tickCount);
			Iterator<Entry> iterator = state.entries.values().iterator();
			while (iterator.hasNext()) {
				Entry entry = iterator.next();
				if (!entry.external && (tick < entry.window.getStart() || tick >= entry.window.getEnd())) {
					iterator.remove();
				}
			}
			for (int index = 0; index < windows.size(); index++) {
				ReactionWindow window = windows.get(index);
				if (tick < window.getStart() || tick >= window.getEnd()) {
					continue;
				}
				if (!hasMoveEntry(state, index)) {
					long id = SEQUENCE.getAndIncrement();
					state.entries.put(id, new Entry(id, window, false, index, -1L));
				}
			}
			if (state.entries.isEmpty()) {
				STATES.remove(actor);
			}
			live = hasLiveEntries(state);
		}
		if (!live) {
			ReactionEvents.forget(actor);
		}
		syncListener();
	}

	// 清除实体所有动作窗口与外部激活窗口
	public static void clear(LivingEntity actor) {
		Objects.requireNonNull(actor, "actor");
		synchronized (STATES) {
			STATES.remove(actor);
		}
		ReactionEvents.forget(actor);
		syncListener();
	}

	// 按窗口时长激活外部反应窗口
	public static long activate(LivingEntity actor, ReactionWindow window) {
		Objects.requireNonNull(window, "window");
		return activate(actor, window, window.getDuration());
	}

	// 按指定 tick 数激活外部反应窗口
	public static long activate(LivingEntity actor, ReactionWindow window, int durationTicks) {
		Objects.requireNonNull(actor, "actor");
		Objects.requireNonNull(window, "window");
		if (durationTicks <= 0) {
			throw new IllegalArgumentException("durationTicks must be positive");
		}
		ReactionHandlers.require(window.getType());
		long id;
		synchronized (STATES) {
			ActorState state = STATES.get(actor);
			if (state == null) {
				state = new ActorState();
				STATES.put(actor, state);
			}
			pruneExpired(state, actor.tickCount);
			id = SEQUENCE.getAndIncrement();
			long expires = (long) actor.tickCount + durationTicks;
			state.entries.put(id, new Entry(id, window, true, -1, expires));
		}
		syncListener();
		return id;
	}

	// 标记指定激活窗口已消耗
	public static boolean consume(LivingEntity actor, long activationId) {
		Objects.requireNonNull(actor, "actor");
		boolean consumed = false;
		boolean forget = false;
		synchronized (STATES) {
			ActorState state = STATES.get(actor);
			if (state != null) {
				Entry entry = state.entries.get(activationId);
				if (entry != null && !entry.consumed) {
					entry.consumed = true;
					consumed = true;
					if (entry.external) {
						state.entries.remove(activationId);
					}
				}
				if (state.entries.isEmpty()) {
					STATES.remove(actor);
				}
				forget = !hasLiveEntries(state);
			}
		}
		if (forget) {
			ReactionEvents.forget(actor);
		}
		if (consumed || forget) {
			syncListener();
		}
		return consumed;
	}

	// 返回按优先级降序和激活顺序排列的活动窗口
	public static List<ActiveWindow> active(LivingEntity actor) {
		Objects.requireNonNull(actor, "actor");
		List<ActiveWindow> result = new ArrayList<>();
		boolean changed = false;
		boolean forget = false;
		synchronized (STATES) {
			ActorState state = STATES.get(actor);
			if (state == null) {
				return List.of();
			}
			changed = pruneExpired(state, actor.tickCount);
			for (Entry entry : state.entries.values()) {
				if (!entry.consumed) {
					result.add(new ActiveWindow(entry.id, entry.order, entry.window, entry.external));
				}
			}
			if (state.entries.isEmpty()) {
				STATES.remove(actor);
				changed = true;
			}
			forget = !hasLiveEntries(state);
		}
		result.sort(new Comparator<ActiveWindow>() {
			@Override
			public int compare(ActiveWindow first, ActiveWindow second) {
				int priority = Integer.compare(second.getWindow().getPriority(), first.getWindow().getPriority());
				if (priority != 0) {
					return priority;
				}
				return Long.compare(first.getActivationOrder(), second.getActivationOrder());
			}
		});
		if (changed) {
			syncListener();
		}
		if (forget) {
			ReactionEvents.forget(actor);
		}
		return List.copyOf(result);
	}

	// 查询实体是否存在未消耗的活动窗口
	public static boolean hasActive(LivingEntity actor) {
		Objects.requireNonNull(actor, "actor");
		synchronized (STATES) {
			return hasLiveLocked(actor);
		}
	}

	// 清理到期外部窗口并在无窗口时注销监听
	public static void expire() {
		List<LivingEntity> forgotten = new ArrayList<>();
		boolean changed = false;
		synchronized (STATES) {
			Iterator<Map.Entry<LivingEntity, ActorState>> iterator = STATES.entrySet().iterator();
			while (iterator.hasNext()) {
				Map.Entry<LivingEntity, ActorState> mapEntry = iterator.next();
				ActorState state = mapEntry.getValue();
				if (pruneExpired(state, mapEntry.getKey().tickCount)) {
					changed = true;
				}
				if (state.entries.isEmpty()) {
					iterator.remove();
					forgotten.add(mapEntry.getKey());
				} else if (!hasLiveEntries(state)) {
					forgotten.add(mapEntry.getKey());
				}
			}
		}
		for (LivingEntity actor : forgotten) {
			ReactionEvents.forget(actor);
		}
		if (changed || !forgotten.isEmpty()) {
			syncListener();
		}
	}

	// 移除当前招式产生的窗口而保留外部窗口
	private static void removeMoveEntries(ActorState state) {
		Iterator<Entry> iterator = state.entries.values().iterator();
		while (iterator.hasNext()) {
			if (!iterator.next().external) {
				iterator.remove();
			}
		}
	}

	// 判断招式窗口下标是否已有活动条目
	private static boolean hasMoveEntry(ActorState state, int index) {
		for (Entry entry : state.entries.values()) {
			if (!entry.external && entry.index == index) {
				return true;
			}
		}
		return false;
	}

	// 清理按实体 tick 过期的外部窗口
	private static boolean pruneExpired(ActorState state, int tick) {
		boolean changed = false;
		Iterator<Entry> iterator = state.entries.values().iterator();
		while (iterator.hasNext()) {
			Entry entry = iterator.next();
			if (entry.external && tick >= entry.expiresAt) {
				iterator.remove();
				changed = true;
			}
		}
		return changed;
	}

	// 判断当前实体是否还有未消耗窗口
	private static boolean hasLiveLocked(LivingEntity actor) {
		ActorState state = STATES.get(actor);
		if (state == null) {
			return false;
		}
		pruneExpired(state, actor.tickCount);
		return hasLiveEntries(state);
	}

	// 判断状态中是否存在未消耗窗口
	private static boolean hasLiveEntries(ActorState state) {
		for (Entry entry : state.entries.values()) {
			if (!entry.consumed) {
				return true;
			}
		}
		return false;
	}

	// 按需同步原版事件监听状态
	private static void syncListener() {
		boolean active = false;
		synchronized (STATES) {
			Iterator<Map.Entry<LivingEntity, ActorState>> iterator = STATES.entrySet().iterator();
			while (iterator.hasNext()) {
				Map.Entry<LivingEntity, ActorState> mapEntry = iterator.next();
				ActorState state = mapEntry.getValue();
				pruneExpired(state, mapEntry.getKey().tickCount);
				if (state.entries.isEmpty()) {
					iterator.remove();
					continue;
				}
				for (Entry entry : state.entries.values()) {
					if (!entry.consumed) {
						active = true;
					}
				}
			}
		}
		ReactionEvents.syncListener(active);
	}

	public static class ActiveWindow {
		private final long activationId;
		private final long activationOrder;
		private final ReactionWindow window;
		private final boolean external;

		private ActiveWindow(long activationId, long activationOrder, ReactionWindow window, boolean external) {
			this.activationId = activationId;
			this.activationOrder = activationOrder;
			this.window = window;
			this.external = external;
		}

		public long getActivationId() {
			return activationId;
		}

		public long getActivationOrder() {
			return activationOrder;
		}

		public ReactionWindow getWindow() {
			return window;
		}

		public boolean isExternal() {
			return external;
		}
	}

	private static class ActorState {
		private MoveDefinition move;
		private int tick = -1;
		private final Map<Long, Entry> entries = new LinkedHashMap<>();
	}

	private static class Entry {
		private final long id;
		private final long order;
		private final ReactionWindow window;
		private final boolean external;
		private final int index;
		private final long expiresAt;
		private boolean consumed;

		private Entry(long id, ReactionWindow window, boolean external, int index, long expiresAt) {
			this.id = id;
			this.order = id;
			this.window = window;
			this.external = external;
			this.index = index;
			this.expiresAt = expiresAt;
		}
	}
}