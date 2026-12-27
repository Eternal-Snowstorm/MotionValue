package dev.celestiacraft.motion_value.api.attack;

import java.util.Objects;
import java.util.UUID;

public class AttackSegmentHandle {
	private final long runtimeId;
	private final UUID attackerId;
	private final long segmentToken;
	private final int segmentIndex;

	AttackSegmentHandle(long runtimeId, UUID attackerId, long segmentToken, int segmentIndex) {
		this.runtimeId = runtimeId;
		this.attackerId = Objects.requireNonNull(attackerId, "attackerId");
		this.segmentToken = segmentToken;
		this.segmentIndex = segmentIndex;
	}

	// 返回所属攻击段运行时的唯一标识
	public long getRuntimeId() {
		return runtimeId;
	}

	// 返回发起本段攻击的攻击者 UUID
	public UUID getAttackerId() {
		return attackerId;
	}

	// 返回本段攻击的全局唯一令牌
	public long getSegmentToken() {
		return segmentToken;
	}

	// 返回本段在招式内的段下标
	public int getSegmentIndex() {
		return segmentIndex;
	}
}