package dev.celestiacraft.motion_value.api.attack;

import lombok.Getter;
import java.util.Objects;
import java.util.UUID;

public class AttackSegmentHandle {
	@Getter
	private final long runtimeId;
	@Getter
	private final UUID attackerId;
	@Getter
	private final long segmentToken;
	@Getter
	private final int segmentIndex;

	AttackSegmentHandle(long runtimeId, UUID attackerId, long segmentToken, int segmentIndex) {
		this.runtimeId = runtimeId;
		this.attackerId = Objects.requireNonNull(attackerId, "attackerId");
		this.segmentToken = segmentToken;
		this.segmentIndex = segmentIndex;
	}
}