package dev.celestiacraft.motion_value.common.attack;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

public class AttackHostCandidates {
	private AttackHostCandidates() {
	}

	// 合并宿主与部位父宿主编号, 去重并升序排列
	public static List<Integer> merge(List<Integer> hostIds, List<Integer> partParentIds) {
		Set<Integer> unique = new TreeSet<>();
		for (Integer id : hostIds) {
			if (id != null && id >= 0) {
				unique.add(id);
			}
		}
		for (Integer id : partParentIds) {
			if (id != null && id >= 0) {
				unique.add(id);
			}
		}
		return new ArrayList<>(unique);
	}
}