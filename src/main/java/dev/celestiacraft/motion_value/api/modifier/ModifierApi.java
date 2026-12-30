package dev.celestiacraft.motion_value.api.modifier;

import java.util.Collection;

public class ModifierApi {
	// 工具入口不对外实例化
	private ModifierApi() {
	}

	// 生成同一次命中可复用的稳定修正快照
	public static ModifierSnapshot snapshot(Collection<ModifierEntry> entries) {
		return ModifierSnapshot.of(entries);
	}

	// 从条目集合直接汇总浮点值
	public static double evaluate(Collection<ModifierEntry> entries, String statKey, double baseValue, ModifierBounds bounds) {
		return snapshot(entries).evaluate(statKey, baseValue, bounds);
	}

	// 无限幅汇总指定统计键的浮点值
	public static double evaluate(Collection<ModifierEntry> entries, String statKey, double baseValue) {
		return snapshot(entries).evaluate(statKey, baseValue);
	}

	// 从条目集合直接汇总单精度浮点值
	public static float evaluateFloat(Collection<ModifierEntry> entries, String statKey, float baseValue, ModifierBounds bounds) {
		return snapshot(entries).evaluateFloat(statKey, baseValue, bounds);
	}

	// 从条目集合先限幅再四舍五入一次
	public static int evaluateInt(Collection<ModifierEntry> entries, String statKey, double baseValue, int minInclusive, int maxInclusive) {
		return snapshot(entries).evaluateInt(statKey, baseValue, minInclusive, maxInclusive);
	}
}