package dev.celestiacraft.motion_value.api.attack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;

public class AttackSegmentRuntime {
	private static final AtomicLong NEXT_RUNTIME_ID = new AtomicLong(1L);
	private static final AtomicLong NEXT_SEGMENT_TOKEN = new AtomicLong(1L);
	private static final Set<AttackSegmentRuntime> ACTIVE_RUNTIMES = Collections.newSetFromMap(new WeakHashMap<>());
	private final long runtimeId;
	private final UUID attackerId;
	private final Object moveInstance;
	private Segment activeSegment;

	// 创建运行时; 攻击者与招式实例均不可为空
	public AttackSegmentRuntime(UUID attackerId, Object moveInstance) {
		this.runtimeId = NEXT_RUNTIME_ID.getAndIncrement();
		this.attackerId = Objects.requireNonNull(attackerId, "attackerId");
		this.moveInstance = Objects.requireNonNull(moveInstance, "moveInstance");
	}

	// 开始下一段判定并返回新句柄, 旧句柄随即失效
	public synchronized AttackSegmentHandle beginNextSegment(int segmentIndex) {
		if (segmentIndex < 0) {
			throw new IllegalArgumentException("segmentIndex must be >= 0, got " + segmentIndex);
		}
		Segment segment = new Segment(NEXT_SEGMENT_TOKEN.getAndIncrement(), segmentIndex);
		if (activeSegment == null) {
			synchronized (ACTIVE_RUNTIMES) {
				ACTIVE_RUNTIMES.add(this);
			}
		}
		this.activeSegment = segment;
		return new AttackSegmentHandle(runtimeId, attackerId, segment.token, segment.index);
	}

	// 结束本段; 过期或已结束的句柄调用无效果
	public synchronized void endSegment(AttackSegmentHandle handle) {
		requireOwned(handle);
		if (activeSegment != null && activeSegment.token == handle.getSegmentToken()) {
			activeSegment = null;
			synchronized (ACTIVE_RUNTIMES) {
				ACTIVE_RUNTIMES.remove(this);
			}
		}
	}

	// 句柄对应的段是否仍为当前活动段
	public synchronized boolean isActive(AttackSegmentHandle handle) {
		requireOwned(handle);
		if (activeSegment == null) {
			return false;
		}
		return activeSegment.token == handle.getSegmentToken();
	}

	// 查询目标在本段是否已成功格挡
	public synchronized boolean isTargetBlocked(AttackSegmentHandle handle, UUID targetId) {
		requireOwned(handle);
		Objects.requireNonNull(targetId, "targetId");
		if (!isCurrent(handle)) {
			return false;
		}
		return activeSegment.blockedTargets.contains(targetId);
	}

	// 查询目标在本段是否已解析命中
	public synchronized boolean isTargetResolved(AttackSegmentHandle handle, UUID targetId) {
		requireOwned(handle);
		Objects.requireNonNull(targetId, "targetId");
		if (!isCurrent(handle)) {
			return false;
		}
		return activeSegment.resolvedTargets.contains(targetId);
	}

	// 记录成功格挡; 已解析命中或已记录时返回 false
	public synchronized boolean markTargetBlocked(AttackSegmentHandle handle, UUID targetId) {
		requireOwned(handle);
		Objects.requireNonNull(targetId, "targetId");
		Segment segment = requireCurrent(handle);
		if (segment.resolvedTargets.contains(targetId)) {
			return false;
		}
		return segment.blockedTargets.add(targetId);
	}

	// 记录已解析命中; 已格挡或已记录时返回 false
	public synchronized boolean markTargetResolved(AttackSegmentHandle handle, UUID targetId) {
		requireOwned(handle);
		Objects.requireNonNull(targetId, "targetId");
		Segment segment = requireCurrent(handle);
		if (segment.blockedTargets.contains(targetId)) {
			return false;
		}
		return segment.resolvedTargets.add(targetId);
	}

	// 返回本段已格挡目标的不可变快照
	public synchronized Set<UUID> getBlockedTargets(AttackSegmentHandle handle) {
		requireOwned(handle);
		if (!isCurrent(handle)) {
			return Collections.emptySet();
		}
		return Collections.unmodifiableSet(new LinkedHashSet<>(activeSegment.blockedTargets));
	}

	// 返回本段已解析目标的不可变快照
	public synchronized Set<UUID> getResolvedTargets(AttackSegmentHandle handle) {
		requireOwned(handle);
		if (!isCurrent(handle)) {
			return Collections.emptySet();
		}
		return Collections.unmodifiableSet(new LinkedHashSet<>(activeSegment.resolvedTargets));
	}

	// 返回句柄的段令牌, 过期句柄仍可读取
	public long getSegmentToken(AttackSegmentHandle handle) {
		requireOwned(handle);
		return handle.getSegmentToken();
	}

	// 返回当前活动段句柄, 无活动段时为空
	public synchronized Optional<AttackSegmentHandle> getActiveSegment() {
		if (activeSegment == null) {
			return Optional.empty();
		}
		return Optional.of(new AttackSegmentHandle(runtimeId, attackerId, activeSegment.token, activeSegment.index));
	}

	// 返回本运行时所属攻击者 UUID
	public UUID getAttackerId() {
		return attackerId;
	}

	// 返回本运行时绑定的招式实例
	public Object getMoveInstance() {
		return moveInstance;
	}

	// 返回本运行时的唯一标识
	public long getRuntimeId() {
		return runtimeId;
	}

	// 从本运行时当前活动段清除目标记录, 保留段令牌与其他目标
	public synchronized boolean clearTargetFromActiveSegment(UUID targetId) {
		Objects.requireNonNull(targetId, "targetId");
		if (activeSegment == null) {
			return false;
		}
		boolean removedBlocked = activeSegment.blockedTargets.remove(targetId);
		boolean removedResolved = activeSegment.resolvedTargets.remove(targetId);
		return removedBlocked || removedResolved;
	}

	// 从所有活动段清除目标 UUID 的格挡与解析记录
	public static void clearTargetFromAllActiveSegments(UUID targetId) {
		Objects.requireNonNull(targetId, "targetId");
		List<AttackSegmentRuntime> snapshot;
		synchronized (ACTIVE_RUNTIMES) {
			snapshot = new ArrayList<>(ACTIVE_RUNTIMES);
		}
		for (AttackSegmentRuntime runtime : snapshot) {
			runtime.clearTargetFromActiveSegment(targetId);
		}
	}

	private boolean isCurrent(AttackSegmentHandle handle) {
		return activeSegment != null && activeSegment.token == handle.getSegmentToken();
	}

	private Segment requireCurrent(AttackSegmentHandle handle) {
		if (!isCurrent(handle)) {
			throw new IllegalStateException("Attack segment " + handle.getSegmentToken() + " is not active");
		}
		return activeSegment;
	}

	private void requireOwned(AttackSegmentHandle handle) {
		Objects.requireNonNull(handle, "handle");
		if (handle.getRuntimeId() != runtimeId) {
			throw new IllegalArgumentException("Attack segment handle belongs to another runtime");
		}
	}

	private static class Segment {
		private final long token;
		private final int index;
		private final Set<UUID> blockedTargets = new LinkedHashSet<>();
		private final Set<UUID> resolvedTargets = new LinkedHashSet<>();

		private Segment(long token, int index) {
			this.token = token;
			this.index = index;
		}
	}
}