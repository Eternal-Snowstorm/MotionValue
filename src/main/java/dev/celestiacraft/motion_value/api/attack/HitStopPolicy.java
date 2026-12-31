package dev.celestiacraft.motion_value.api.attack;

public enum HitStopPolicy {
	NONE {
		@Override
		public int combine(int current, int next) {
			return 0;
		}
	},
	MAX {
		@Override
		public int combine(int current, int next) {
			return Math.max(current, Math.max(0, next));
		}
	},
	SUM {
		@Override
		public int combine(int current, int next) {
			return current + Math.max(0, next);
		}
	};

	// 合并同 tick 多次命中产生的停顿 tick
	public abstract int combine(int current, int next);
}