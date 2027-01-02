package dev.celestiacraft.motion_value.api.hazard;

import java.util.Objects;

public class HazardSchedule {
	private final HazardDefinition definition;

	// 绑定不可变定义计算批次时刻
	public HazardSchedule(HazardDefinition definition) {
		this.definition = Objects.requireNonNull(definition, "definition");
	}

	// 返回该 tick 对应的批次下标, 不触发返回 -1
	public int batchIndexAt(int age) {
		if (age < definition.getDelayTicks() || age >= definition.getLifetimeTicks()) {
			return -1;
		}
		int offset = age - definition.getDelayTicks();
		if (offset % definition.getIntervalTicks() != 0) {
			return -1;
		}
		return offset / definition.getIntervalTicks();
	}

	// 判断该 tick 是否触发一次批次
	public boolean triggersAt(int age) {
		return batchIndexAt(age) >= 0;
	}

	// 统计整个寿命内的批次总数
	public int batchCount() {
		long span = (long) definition.getLifetimeTicks() - 1L - definition.getDelayTicks();
		return (int) (span / definition.getIntervalTicks() + 1L);
	}
}