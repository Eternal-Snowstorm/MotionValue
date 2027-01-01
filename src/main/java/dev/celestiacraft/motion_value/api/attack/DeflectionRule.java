package dev.celestiacraft.motion_value.api.attack;

import dev.celestiacraft.motion_value.MotionValue;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

public class DeflectionRule {
	private static final int TIER_COUNT = 7;
	private final int[] thresholds;
	private final Set<ResourceLocation> damageTags;
	private final @Nullable ResourceLocation recoilMove;
	private final int staggerTicks;
	private final double recoilDistance;
	private final boolean lockDerivation;
	private final int cancelStart;
	private final int cancelEnd;
	private final int normalSharpnessCost;
	private final int deflectSharpnessCost;

	// 从构建器冻结阈值、反震参数与斩味消耗
	private DeflectionRule(Builder builder) {
		thresholds = builder.thresholds.clone();
		damageTags = Set.copyOf(builder.damageTags);
		recoilMove = builder.recoilMove;
		staggerTicks = builder.staggerTicks;
		recoilDistance = builder.recoilDistance;
		lockDerivation = builder.lockDerivation;
		cancelStart = builder.cancelStart;
		cancelEnd = builder.cancelEnd;
		normalSharpnessCost = builder.normalSharpnessCost;
		deflectSharpnessCost = builder.deflectSharpnessCost;
	}

	// 返回构建器以按需覆盖默认值
	public static Builder builder() {
		return new Builder();
	}

	// 按 SC 的斩味档位 0-6 读取弹刀肉质阈值
	public int getThreshold(int sharpnessTier) {
		if (sharpnessTier < 0 || sharpnessTier >= TIER_COUNT) {
			return 0;
		}
		return thresholds[sharpnessTier];
	}

	// 按斩味枚举读取阈值, 无斩味不弹刀
	public int getThreshold(SharpnessTier tier) {
		if (tier == null || tier == SharpnessTier.NONE) {
			return 0;
		}
		return getThreshold(tier.getTier());
	}

	public Set<ResourceLocation> getDamageTags() {
		return damageTags;
	}

	@Nullable
	public ResourceLocation getRecoilMove() {
		return recoilMove;
	}

	public int getStaggerTicks() {
		return staggerTicks;
	}

	public double getRecoilDistance() {
		return recoilDistance;
	}

	public boolean isLockDerivation() {
		return lockDerivation;
	}

	public int getCancelStart() {
		return cancelStart;
	}

	public int getCancelEnd() {
		return cancelEnd;
	}

	public int getNormalSharpnessCost() {
		return normalSharpnessCost;
	}

	public int getDeflectSharpnessCost() {
		return deflectSharpnessCost;
	}

	// 判断经过 tick 是否落在反震取消窗口内
	public boolean isInCancelWindow(int elapsedTicks) {
		if (cancelEnd <= cancelStart || elapsedTicks < 0) {
			return false;
		}
		return elapsedTicks >= cancelStart && elapsedTicks < cancelEnd;
	}

	// 判断规则是否声明了任何反震表现
	public boolean hasRecoil() {
		if (recoilMove != null) {
			return true;
		}
		if (staggerTicks > 0 || recoilDistance > 0.0D || lockDerivation) {
			return true;
		}
		return cancelEnd > cancelStart;
	}

	public static class Builder {
		private final int[] thresholds = new int[TIER_COUNT];
		private Set<ResourceLocation> damageTags = defaultDamageTags();
		private @Nullable ResourceLocation recoilMove;
		private int staggerTicks;
		private double recoilDistance;
		private boolean lockDerivation;
		private int cancelStart;
		private int cancelEnd;
		private int normalSharpnessCost;
		private int deflectSharpnessCost;

		// 默认只让斩与打通道参与弹刀判定
		private static Set<ResourceLocation> defaultDamageTags() {
			Set<ResourceLocation> tags = new LinkedHashSet<>();
			tags.add(MotionValue.loadResource("slash"));
			tags.add(MotionValue.loadResource("blunt"));
			return tags;
		}

		// 按档位设置肉质阈值, 0 表示该档不弹刀
		public Builder threshold(SharpnessTier tier, int value) {
			Objects.requireNonNull(tier, "tier");
			if (tier == SharpnessTier.NONE) {
				throw new IllegalArgumentException("None sharpness cannot carry a threshold");
			}
			thresholds[tier.getTier()] = checkThreshold(value);
			return this;
		}

		// 按红到紫顺序一次设置七档阈值
		public Builder thresholds(int... values) {
			Objects.requireNonNull(values, "values");
			if (values.length != TIER_COUNT) {
				throw new IllegalArgumentException("Deflection thresholds require 7 tiers");
			}
			for (int index = 0; index < TIER_COUNT; index++) {
				thresholds[index] = checkThreshold(values[index]);
			}
			return this;
		}

		// 指定参与弹刀判定的伤害类型标签
		public Builder damageTags(Set<ResourceLocation> tags) {
			Objects.requireNonNull(tags, "tags");
			Set<ResourceLocation> copy = new LinkedHashSet<>();
			for (ResourceLocation tag : tags) {
				copy.add(Objects.requireNonNull(tag, "tag"));
			}
			damageTags = copy;
			return this;
		}

		// 指定弹刀后启动的反震动作 id
		public Builder recoilMove(@Nullable ResourceLocation move) {
			recoilMove = move;
			return this;
		}

		// 设置反震硬直时长 tick
		public Builder staggerTicks(int ticks) {
			if (ticks < 0) {
				throw new IllegalArgumentException("staggerTicks must be non-negative");
			}
			staggerTicks = ticks;
			return this;
		}

		// 设置远离目标的水平反震位移格数
		public Builder recoilDistance(double distance) {
			if (!Double.isFinite(distance) || distance < 0.0D) {
				throw new IllegalArgumentException("recoilDistance must be finite and non-negative");
			}
			recoilDistance = distance;
			return this;
		}

		// 设置反震期间是否锁定派生动作
		public Builder lockDerivation(boolean lock) {
			lockDerivation = lock;
			return this;
		}

		// 设置相对反震起点的取消窗口左闭右开区间
		public Builder cancelWindow(int start, int end) {
			if (start < 0 || end < start) {
				throw new IllegalArgumentException("Invalid cancel window [" + start + ", " + end + ")");
			}
			cancelStart = start;
			cancelEnd = end;
			return this;
		}

		// 设置有效普通命中消耗的斩味点数
		public Builder normalSharpnessCost(int cost) {
			if (cost < 0) {
				throw new IllegalArgumentException("Sharpness cost must be non-negative");
			}
			normalSharpnessCost = cost;
			return this;
		}

		// 设置弹刀命中消耗的斩味点数
		public Builder deflectSharpnessCost(int cost) {
			if (cost < 0) {
				throw new IllegalArgumentException("Sharpness cost must be non-negative");
			}
			deflectSharpnessCost = cost;
			return this;
		}

		// 校验取消窗口并冻结不可变规则
		public DeflectionRule build() {
			if (cancelEnd > staggerTicks) {
				throw new IllegalArgumentException("Cancel window exceeds stagger duration");
			}
			return new DeflectionRule(this);
		}

		// 检查肉质阈值位于 0-100
		private static int checkThreshold(int value) {
			if (value < 0 || value > 100) {
				throw new IllegalArgumentException("Threshold must be between 0 and 100");
			}
			return value;
		}
	}
}