package dev.celestiacraft.motion_value.common.attack;

import dev.celestiacraft.motion_value.api.attack.AttackSegmentHandle;
import dev.celestiacraft.motion_value.api.attack.AttackSegmentRuntime;
import dev.celestiacraft.motion_value.api.attack.WorldVolume;
import dev.celestiacraft.motion_value.api.move.HitSegment;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.move.MoveAction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public class AttackRuntimeState {
	private final AttackSegmentRuntime runtime;
	private final ResourceLocation moveId;
	private final Set<Integer> startedSegments = new HashSet<>();
	private int lastTick = Integer.MIN_VALUE;
	private @Nullable AttackSegmentHandle activeHandle;
	private int activeSegmentIndex = -1;
	private @Nullable List<WorldVolume> previousVolumes;
	private @Nullable Vec3 previousAnchor;
	private @Nullable ResourceKey<Level> previousDimension;
	private @Nullable Level lastLevel;

	// 绑定固定动作运行时与招式标识
	public AttackRuntimeState(AttackSegmentRuntime runtime, ResourceLocation moveId) {
		this.runtime = Objects.requireNonNull(runtime, "runtime");
		this.moveId = Objects.requireNonNull(moveId, "moveId");
	}

	public ResourceLocation getMoveId() {
		return moveId;
	}

	// 同一运行时只接受递增的逻辑 tick
	public boolean acceptTick(int tick) {
		if (tick <= lastTick) {
			return false;
		}
		lastTick = tick;
		return true;
	}

	// 计算本 tick 需要判定的段, 新段稍后由开始入口创建句柄
	public List<SegmentPlan> plan(MoveDefinition move, int tick) {
		Objects.requireNonNull(move, "move");
		List<SegmentPlan> plans = new ArrayList<>();
		List<HitSegment> segments = move.getSegments();
		for (int index = 0; index < segments.size(); index++) {
			if (startedSegments.contains(index)) {
				continue;
			}
			HitSegment segment = segments.get(index);
			if (!hasWindow(segment, tick)) {
				continue;
			}
			if (tick < firstStart(segment)) {
				continue;
			}
			plans.add(new SegmentPlan(index, true));
		}
		if (!plans.isEmpty()) {
			return plans;
		}
		if (activeHandle == null || activeSegmentIndex < 0 || activeSegmentIndex >= segments.size()) {
			return plans;
		}
		if (hasWindow(segments.get(activeSegmentIndex), tick)) {
			plans.add(new SegmentPlan(activeSegmentIndex, false));
		}
		return plans;
	}

	// 开始新段并取得新令牌, 旧段记录随旧句柄失效
	public AttackSegmentHandle startSegment(int segmentIndex) {
		activeHandle = runtime.beginNextSegment(segmentIndex);
		activeSegmentIndex = segmentIndex;
		startedSegments.add(segmentIndex);
		clearPrevious();
		return activeHandle;
	}

	@Nullable
	public AttackSegmentHandle getActiveHandle() {
		return activeHandle;
	}

	public int getActiveSegmentIndex() {
		return activeSegmentIndex;
	}

	public boolean hasStarted(int segmentIndex) {
		return startedSegments.contains(segmentIndex);
	}

	@Nullable
	public List<WorldVolume> getPreviousVolumes() {
		return previousVolumes;
	}

	@Nullable
	public Vec3 getPreviousAnchor() {
		return previousAnchor;
	}

	@Nullable
	public ResourceKey<Level> getPreviousDimension() {
		return previousDimension;
	}

	// 保存本次采样姿态供下一 tick 构造扫掠
	public void commitPose(Vec3 anchor, @Nullable ResourceKey<Level> dimension, List<WorldVolume> volumes) {
		this.previousAnchor = Objects.requireNonNull(anchor, "anchor");
		this.previousDimension = dimension;
		this.previousVolumes = List.copyOf(Objects.requireNonNull(volumes, "volumes"));
	}

	// 丢弃上一采样姿态, 段实例与记录保持不变
	public void clearPrevious() {
		this.previousVolumes = null;
		this.previousAnchor = null;
		this.previousDimension = null;
	}

	// 记录最近推进所在世界供结束时清理实体缓存
	public void setLastLevel(Level level) {
		this.lastLevel = level;
	}

	@Nullable
	public Level getLastLevel() {
		return lastLevel;
	}

	// 判断 tick 是否位于该段任一半开窗口内
	public static boolean hasWindow(HitSegment segment, int tick) {
		for (MoveAction.Window window : segment.getWindows()) {
			if (tick >= window.getStart() && tick < window.getEnd()) {
				return true;
			}
		}
		return false;
	}

	// 返回段最早窗口起点
	public static int firstStart(HitSegment segment) {
		int earliest = Integer.MAX_VALUE;
		for (MoveAction.Window window : segment.getWindows()) {
			if (window.getStart() < earliest) {
				earliest = window.getStart();
			}
		}
		return earliest;
	}
}