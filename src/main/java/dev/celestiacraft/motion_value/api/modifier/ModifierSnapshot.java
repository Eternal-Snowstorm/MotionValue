package dev.celestiacraft.motion_value.api.modifier;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class ModifierSnapshot {
	private static final Comparator<ModifierEntry> ENTRY_ORDER = Comparator.comparing(ModifierEntry::getStage)
			.thenComparing(Comparator.comparingInt(ModifierEntry::getPriority).reversed());

	private final Map<String, List<ModifierEntry>> entriesByStat;

	private ModifierSnapshot(Map<String, List<ModifierEntry>> entriesByStat) {
		this.entriesByStat = entriesByStat;
	}

	// 复制有效条目并按阶段与优先级稳定排序
	static ModifierSnapshot of(Collection<ModifierEntry> entries) {
		Objects.requireNonNull(entries, "entries");
		Map<String, List<ModifierEntry>> grouped = new HashMap<>();
		for (ModifierEntry entry : entries) {
			if (entry == null || !Double.isFinite(entry.getValue())) {
				continue;
			}
			grouped.computeIfAbsent(entry.getStatKey(), (key) -> {
				return new ArrayList<>();
			}).add(entry);
		}
		grouped.replaceAll((key, list) -> {
			list.sort(ENTRY_ORDER);
			return List.copyOf(list);
		});
		return new ModifierSnapshot(Map.copyOf(grouped));
	}

	// 按固定阶段汇总浮点结果并在末尾限幅
	public double evaluate(String statKey, double baseValue, ModifierBounds bounds) {
		Objects.requireNonNull(statKey, "statKey");
		Objects.requireNonNull(bounds, "bounds");
		if (!Double.isFinite(baseValue)) {
			throw new IllegalArgumentException("baseValue must be finite");
		}
		List<ModifierEntry> entries = entriesByStat.get(statKey);
		if (entries == null) {
			return bounds.clamp(baseValue);
		}
		double result = baseValue;
		int index = 0;
		while (index < entries.size() && entries.get(index).getStage() == ModifierStage.FLAT) {
			result += entries.get(index++).getValue();
		}
		double percentTotal = 0.0D;
		while (index < entries.size() && entries.get(index).getStage() == ModifierStage.PERCENT) {
			percentTotal += entries.get(index++).getValue();
		}
		result *= 1.0D + percentTotal;
		while (index < entries.size()) {
			result *= entries.get(index++).getValue();
		}
		double clamped = bounds.clamp(result);
		if (!Double.isFinite(clamped)) {
			throw new ArithmeticException("Non-finite modifier result for " + statKey);
		}
		return clamped;
	}

	// 无限幅汇总指定统计键的浮点值
	public double evaluate(String statKey, double baseValue) {
		return evaluate(statKey, baseValue, ModifierBounds.UNBOUNDED);
	}

	// 保持浮点，仅在末尾收窄为 float
	public float evaluateFloat(String statKey, float baseValue, ModifierBounds bounds) {
		float result = (float) evaluate(statKey, baseValue, bounds);
		if (!Float.isFinite(result)) {
			throw new ArithmeticException("Modifier result exceeds float range for " + statKey);
		}
		return result;
	}

	// 无限幅汇总指定统计键的单精度浮点值
	public float evaluateFloat(String statKey, float baseValue) {
		return evaluateFloat(statKey, baseValue, ModifierBounds.UNBOUNDED);
	}

	// 先限幅再四舍五入一次并返回整数
	public int evaluateInt(String statKey, double baseValue, int minInclusive, int maxInclusive) {
		double clamped = evaluate(statKey, baseValue, new ModifierBounds(minInclusive, maxInclusive));
		return (int) Math.round(clamped);
	}
}