package dev.celestiacraft.motion_value.common.attack;

public class SegmentPlan {
	private final int segmentIndex;
	private final boolean newSegment;

	public SegmentPlan(int segmentIndex, boolean newSegment) {
		this.segmentIndex = segmentIndex;
		this.newSegment = newSegment;
	}

	public int getSegmentIndex() {
		return segmentIndex;
	}

	public boolean isNewSegment() {
		return newSegment;
	}
}