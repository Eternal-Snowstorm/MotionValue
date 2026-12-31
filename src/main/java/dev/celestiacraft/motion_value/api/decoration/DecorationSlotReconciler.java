package dev.celestiacraft.motion_value.api.decoration;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

public class DecorationSlotReconciler {
	private DecorationSlotReconciler() {
	}

	// 按绝对槽位数对账本库修饰器，数量一致时不重复施加
	public static Result reconcile(DecorationSlotCounts desired, Target target) {
		Objects.requireNonNull(desired, "desired");
		Objects.requireNonNull(target, "target");
		Set<Integer> changed = new LinkedHashSet<>();
		for (int level = DecorationSlotRules.MIN_LEVEL; level <= DecorationSlotRules.MAX_LEVEL; level++) {
			int amount = desired.get(level);
			Double current = target.getAmount(level);
			if (amount == 0) {
				if (current != null) {
					target.remove(level);
					changed.add(level);
				}
			} else if (current == null || !current.equals(Double.valueOf(amount))) {
				target.set(level, amount);
				changed.add(level);
			}
		}
		return new Result(changed);
	}

	public interface Target {
		// 返回本库该等级已有修饰数量，无修饰返回 null
		Double getAmount(int level);

		// 设置本库该等级修饰，仅替换本库固定 UUID
		void set(int level, int amount);

		// 移除本库该等级修饰，不影响其他来源
		void remove(int level);
	}

	public static class Result {
		private final Set<Integer> changed;

		private Result(Set<Integer> changed) {
			this.changed = Collections.unmodifiableSet(changed);
		}

		public boolean changed() {
			return !changed.isEmpty();
		}

		public boolean changed(int level) {
			return changed.contains(level);
		}

		public Set<Integer> changedLevels() {
			return changed;
		}
	}
}