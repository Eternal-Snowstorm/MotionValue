package dev.celestiacraft.motion_value.common.attack;

import dev.celestiacraft.motion_value.api.attack.AttackSegmentHandle;
import dev.celestiacraft.motion_value.api.attack.AttackSegmentRuntime;
import top.matcha.somatics.api.damage.HitReceipt;
import top.matcha.somatics.api.damage.ResolutionOutcome;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public class AttackSettlement {
	public enum Classification {
		NONE,
		BLOCKED,
		RESOLVED
	}

	private AttackSettlement() {
	}

	// 仅在 onBlocked 回调中写入格挡记录
	public static boolean markBlocked(AttackSegmentRuntime runtime, AttackSegmentHandle handle, UUID targetId) {
		Objects.requireNonNull(runtime, "runtime");
		Objects.requireNonNull(handle, "handle");
		Objects.requireNonNull(targetId, "targetId");
		if (!runtime.isActive(handle)) {
			return false;
		}
		return runtime.markTargetBlocked(handle, targetId);
	}

	// 有效结算要求正式回执已结算且未被作废
	public static boolean isEffective(HitReceipt receipt) {
		Objects.requireNonNull(receipt, "receipt");
		return receipt.outcome() == ResolutionOutcome.SETTLED && !receipt.invalidated();
	}

	// 未格挡且有效结算时记已解析, 格挡后不再记解析
	public static Classification classify(AttackSegmentRuntime runtime, AttackSegmentHandle handle, UUID targetId,
			boolean onBlockedCalled, Optional<HitReceipt> receipt) {
		Objects.requireNonNull(runtime, "runtime");
		Objects.requireNonNull(handle, "handle");
		Objects.requireNonNull(targetId, "targetId");
		Objects.requireNonNull(receipt, "receipt");
		if (!runtime.isActive(handle)) {
			return Classification.NONE;
		}
		if (onBlockedCalled || runtime.isTargetBlocked(handle, targetId)) {
			return Classification.BLOCKED;
		}
		if (receipt.isPresent() && isEffective(receipt.get())) {
			runtime.markTargetResolved(handle, targetId);
			return Classification.RESOLVED;
		}
		return Classification.NONE;
	}
}