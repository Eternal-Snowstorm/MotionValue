package dev.celestiacraft.motion_value.common.network;

import lombok.Getter;

@Getter
public class CameraSyncState {
	private long lastCueSequence;
	private long lastDataRevision = -1L;

	// 接受严格递增的正序号提示
	public synchronized boolean acceptCue(long sequence) {
		if (sequence <= 0L || sequence <= lastCueSequence) {
			return false;
		}
		lastCueSequence = sequence;
		return true;
	}

	// 接受单调递增的数据覆盖版本
	public synchronized boolean acceptData(long revision) {
		if (revision < 0L || revision <= lastDataRevision) {
			return false;
		}
		lastDataRevision = revision;
		return true;
	}

	// 重置连接级序号与版本状态
	public synchronized void reset() {
		lastCueSequence = 0L;
		lastDataRevision = -1L;
	}
}