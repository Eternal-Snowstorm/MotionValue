package dev.celestiacraft.motion_value.api.action;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

class QuickUseEngine<P, T> {
	enum Kind {
		NONE,
		FOOD,
		POTION,
		THROWABLE
	}

	static class UseOutcome<T> {
		private final boolean consumed;
		private final T stack;

		// 保存物品使用结果与产物栈
		UseOutcome(boolean consumed, T stack) {
			this.consumed = consumed;
			this.stack = stack;
		}
	}

	interface Host<P, T> {
		UUID id(P player);

		boolean available(P player);

		boolean usingItem(P player);

		boolean onCooldown(P player, T stack);

		Kind kind(P player, T stack);

		boolean canEat(P player, T stack);

		T slot(P player, int index);

		T copy(T stack);

		int count(T stack);

		boolean sameStack(T left, T right);

		boolean sameIdentity(T left, T right);

		T empty();

		void setSlot(P player, int index, T stack);

		void sync(P player);

		void giveBack(P player, T stack);

		int beginUse(P player, T stack);

		int tickUse(P player, T stack, int remaining);

		void useTick(P player, T stack, int remaining);

		T finishUse(P player, int slot, T stack, int remaining);

		void stopUse(P player, T stack, int remaining);

		T offhand(P player);

		void setOffhand(P player, T stack);

		UseOutcome<T> useOffhand(P player);
	}

	private static class Session<T> {
		private final int slot;
		private final Kind kind;
		private final T target;
		private final T template;
		private final int count;
		private int remaining;
		private boolean starting;

		// 固化持续使用物品的原槽位, 初始快照与数量
		private Session(int slot, Kind kind, T target, T template, int count) {
			this.slot = slot;
			this.kind = kind;
			this.target = target;
			this.template = template;
			this.count = count;
		}
	}

	private final Host<P, T> host;
	private final Map<UUID, Session<T>> sessions = new HashMap<>();

	// 绑定玩家宿主与物品操作
	QuickUseEngine(Host<P, T> host) {
		this.host = host;
	}

	// 从快捷栏索引发起一次服务端快速使用
	boolean use(P player, int slot) {
		if (player == null || slot < 0 || slot > 8) {
			return false;
		}
		UUID id = host.id(player);
		if (sessions.containsKey(id)) {
			return false;
		}
		if (!host.available(player) || host.usingItem(player)) {
			return false;
		}
		T target = host.slot(player, slot);
		Kind kind = host.kind(player, target);
		if (kind == Kind.NONE || host.onCooldown(player, target) || host.count(target) <= 0) {
			return false;
		}
		if (kind == Kind.THROWABLE) {
			return useThrowable(player, slot, target);
		}
		if (kind == Kind.FOOD && !host.canEat(player, target)) {
			return false;
		}
		return startConsumable(player, id, slot, target, kind);
	}

	// 原槽原位开始倒计时并触发开始事件
	private boolean startConsumable(P player, UUID id, int slot, T target, Kind kind) {
		Session<T> session = new Session<>(slot, kind, target, host.copy(target), host.count(target));
		session.starting = true;
		sessions.put(id, session);
		int duration;
		try {
			duration = host.beginUse(player, target);
		} catch (RuntimeException exception) {
			sessions.remove(id);
			throw exception;
		}
		session.starting = false;
		if (duration <= 0) {
			sessions.remove(id);
			return false;
		}
		session.remaining = duration;
		return true;
	}

	// 判断同步开始事件是否来自本次快捷使用
	boolean starting(P player, T stack) {
		if (player == null || stack == null) {
			return false;
		}
		Session<T> session = sessions.get(host.id(player));
		if (session == null || !session.starting) {
			return false;
		}
		return host.sameStack(session.template, stack);
	}

	// 查询玩家是否存在未完成的持续使用
	boolean active(P player) {
		if (player == null) {
			return false;
		}
		return sessions.containsKey(host.id(player));
	}

	// 每 tick 校验原槽物品并推进倒计时
	void tick(P player) {
		if (player == null) {
			return;
		}
		Session<T> session = sessions.get(host.id(player));
		if (session == null) {
			return;
		}
		T current = host.slot(player, session.slot);
		if (!valid(player, session, current)) {
			abort(player, session);
			return;
		}
		int remaining = host.tickUse(player, current, session.remaining);
		if (remaining < 0) {
			abort(player, session);
			return;
		}
		if (remaining > 0) {
			host.useTick(player, current, remaining);
		}
		remaining--;
		if (remaining <= 0) {
			finish(player, session, current, remaining);
			return;
		}
		session.remaining = remaining;
	}

	// 强制停止持续使用, 不改动已不在原槽的物品
	void stop(P player) {
		if (player == null) {
			return;
		}
		Session<T> session = sessions.remove(host.id(player));
		if (session == null) {
			return;
		}
		host.stopUse(player, session.target, session.remaining);
	}

	// 校验存活, 模式, 同栈数量与饥饿条件
	private boolean valid(P player, Session<T> session, T current) {
		if (!host.available(player)) {
			return false;
		}
		if (host.count(current) != session.count || !host.sameStack(current, session.template)) {
			return false;
		}
		if (session.kind == Kind.FOOD && !host.canEat(player, current)) {
			return false;
		}
		return true;
	}

	// 校验失败时直接放弃并通知停止事件
	private void abort(P player, Session<T> session) {
		sessions.remove(host.id(player));
		host.stopUse(player, session.target, session.remaining);
	}

	// 调用完成逻辑并把产物或容器放回原槽
	private void finish(P player, Session<T> session, T current, int remaining) {
		sessions.remove(host.id(player));
		T result = host.finishUse(player, session.slot, current, remaining);
		T slotNow = host.slot(player, session.slot);
		if (host.sameIdentity(slotNow, current)) {
			if (!host.sameIdentity(result, current)) {
				host.setSlot(player, session.slot, result);
			}
		} else if (!host.sameIdentity(result, current) && host.count(result) > 0
				&& !host.sameIdentity(result, slotNow)) {
			host.giveBack(player, result);
		}
		host.sync(player);
	}

	// 同步瞬间借用副手使用投掷物并在 finally 恢复
	private boolean useThrowable(P player, int slot, T target) {
		T parked = host.offhand(player);
		host.setOffhand(player, target);
		host.setSlot(player, slot, parked);
		UseOutcome<T> outcome = null;
		try {
			outcome = host.useOffhand(player);
		} finally {
			restoreThrowable(player, slot, target, parked, outcome);
		}
		return outcome != null && outcome.consumed;
	}

	// 按槽位与副手现状恢复, 不补回已搬走的旧栈
	private void restoreThrowable(P player, int slot, T target, T parked, UseOutcome<T> outcome) {
		T slotNow = host.slot(player, slot);
		T borrowedNow = host.offhand(player);
		T result = outcome != null && outcome.consumed && outcome.stack != null ? outcome.stack : borrowedNow;
		boolean offhandOwned = host.sameIdentity(borrowedNow, target)
				|| (outcome != null && outcome.stack != null && host.sameIdentity(borrowedNow, outcome.stack)
						&& !host.sameIdentity(borrowedNow, host.empty()));
		if (host.sameIdentity(slotNow, parked)) {
			if (offhandOwned) {
				host.setOffhand(player, parked);
				host.setSlot(player, slot, result);
			} else if (host.sameIdentity(borrowedNow, host.empty())) {
				host.setOffhand(player, parked);
				host.setSlot(player, slot, host.empty());
			}
		} else if (offhandOwned) {
			host.setOffhand(player, host.empty());
			if (host.count(result) > 0) {
				host.giveBack(player, result);
			}
		}
		host.sync(player);
	}
}