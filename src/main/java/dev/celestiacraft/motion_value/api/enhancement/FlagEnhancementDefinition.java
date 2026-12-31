package dev.celestiacraft.motion_value.api.enhancement;

import dev.celestiacraft.motion_value.api.rule.Condition;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

public class FlagEnhancementDefinition extends EnhancementDefinition {
	public enum RefreshPolicy {
		RESET,
		KEEP_REMAINING,
		EXTEND_TO_CAP
	}

	public enum ExpireBehavior {
		EXTINGUISH,
		KEEP_LIT
	}

	private final int durationTicks;
	private final int maxDurationTicks;
	private final RefreshPolicy refreshPolicy;
	private final ExpireBehavior expireBehavior;

	// 保存布尔标记的时长、刷新与到期规则
	private FlagEnhancementDefinition(ResourceLocation id, Condition enterCondition, boolean focusModeCapable,
			int durationTicks, int maxDurationTicks, RefreshPolicy refreshPolicy, ExpireBehavior expireBehavior) {
		super(id, enterCondition, focusModeCapable);
		this.durationTicks = durationTicks;
		this.maxDurationTicks = maxDurationTicks;
		this.refreshPolicy = Objects.requireNonNull(refreshPolicy, "refreshPolicy");
		this.expireBehavior = Objects.requireNonNull(expireBehavior, "expireBehavior");
	}

	public static Builder builder(ResourceLocation id) {
		return new Builder(id);
	}

	public int getDurationTicks() {
		return durationTicks;
	}

	public int getMaxDurationTicks() {
		return maxDurationTicks;
	}

	public RefreshPolicy getRefreshPolicy() {
		return refreshPolicy;
	}

	public ExpireBehavior getExpireBehavior() {
		return expireBehavior;
	}

	@Override
	public Type getType() {
		return Type.FLAG;
	}

	public static class Builder {
		private final ResourceLocation id;
		private Condition enterCondition = Condition.ALWAYS;
		private boolean focusModeCapable;
		private int durationTicks;
		private int maxDurationTicks = -1;
		private RefreshPolicy refreshPolicy = RefreshPolicy.RESET;
		private ExpireBehavior expireBehavior = ExpireBehavior.EXTINGUISH;

		// 绑定布尔标记定义标识
		private Builder(ResourceLocation id) {
			this.id = Objects.requireNonNull(id, "id");
		}

		public Builder enterCondition(Condition enterCondition) {
			this.enterCondition = Objects.requireNonNull(enterCondition, "enterCondition");
			return this;
		}

		public Builder focusMode(boolean focusModeCapable) {
			this.focusModeCapable = focusModeCapable;
			return this;
		}

		public Builder duration(int durationTicks) {
			this.durationTicks = durationTicks;
			return this;
		}

		public Builder maxDuration(int maxDurationTicks) {
			this.maxDurationTicks = maxDurationTicks;
			return this;
		}

		public Builder refreshPolicy(RefreshPolicy refreshPolicy) {
			this.refreshPolicy = Objects.requireNonNull(refreshPolicy, "refreshPolicy");
			return this;
		}

		public Builder expireBehavior(ExpireBehavior expireBehavior) {
			this.expireBehavior = Objects.requireNonNull(expireBehavior, "expireBehavior");
			return this;
		}

		public FlagEnhancementDefinition build() {
			int max = maxDurationTicks < 0 ? Math.max(durationTicks, 0) : maxDurationTicks;
			if (durationTicks > 0 && max < durationTicks) {
				throw new IllegalArgumentException("maxDurationTicks must not be less than durationTicks");
			}
			if (max < 0) {
				throw new IllegalArgumentException("maxDurationTicks must not be negative");
			}
			return new FlagEnhancementDefinition(id, enterCondition, focusModeCapable,
					durationTicks, max, refreshPolicy, expireBehavior);
		}
	}
}