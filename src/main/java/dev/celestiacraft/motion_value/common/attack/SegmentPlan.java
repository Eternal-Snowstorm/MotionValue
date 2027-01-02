package dev.celestiacraft.motion_value.common.attack;

import lombok.Getter;
public class SegmentPlan {
	@Getter
	private final int segmentIndex;
	@Getter
	private final boolean newSegment;

	public SegmentPlan(int segmentIndex, boolean newSegment) {
		this.segmentIndex = segmentIndex;
		this.newSegment = newSegment;
	}
}