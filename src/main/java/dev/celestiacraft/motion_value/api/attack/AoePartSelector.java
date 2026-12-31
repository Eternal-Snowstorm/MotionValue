package dev.celestiacraft.motion_value.api.attack;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class AoePartSelector {
	public static final double DEFAULT_TIE_EPSILON = 1.0E-6D;

	private AoePartSelector() {
	}

	// 按策略与并列规则选取唯一部位碰撞箱
	public static Optional<HitPart> select(List<HitPart> candidates, PartSelectionStrategy strategy, Vec3 center) {
		return select(candidates, strategy, center, DEFAULT_TIE_EPSILON);
	}

	// 并列时先判头部, 无头部再按另一策略决胜
	public static Optional<HitPart> select(List<HitPart> candidates, PartSelectionStrategy strategy, Vec3 center,
			double tieEpsilon) {
		Objects.requireNonNull(candidates, "candidates");
		Objects.requireNonNull(strategy, "strategy");
		Objects.requireNonNull(center, "center");
		HitKeyframe.requireFinite(center);
		if (!Double.isFinite(tieEpsilon) || tieEpsilon < 0.0D) {
			throw new IllegalArgumentException("tieEpsilon must be finite and non-negative");
		}
		List<HitPart> pool = new ArrayList<>();
		for (HitPart candidate : candidates) {
			pool.add(Objects.requireNonNull(candidate, "candidate"));
		}
		if (pool.isEmpty()) {
			return Optional.empty();
		}
		if (strategy == PartSelectionStrategy.WEAKNESS_FIRST) {
			pool = highestScore(pool, tieEpsilon);
			pool = preferHead(pool);
			pool = nearest(pool, center, tieEpsilon);
		} else {
			pool = nearest(pool, center, tieEpsilon);
			pool = preferHead(pool);
			pool = highestScore(pool, tieEpsilon);
		}
		return Optional.of(naturalFirst(pool));
	}

	private static List<HitPart> highestScore(List<HitPart> pool, double epsilon) {
		double best = Double.NEGATIVE_INFINITY;
		for (HitPart candidate : pool) {
			best = Math.max(best, candidate.getHitzoneScore());
		}
		List<HitPart> result = new ArrayList<>();
		for (HitPart candidate : pool) {
			if (candidate.getHitzoneScore() >= best - epsilon) {
				result.add(candidate);
			}
		}
		return result;
	}

	private static List<HitPart> nearest(List<HitPart> pool, Vec3 center, double epsilon) {
		double best = Double.POSITIVE_INFINITY;
		for (HitPart candidate : pool) {
			best = Math.min(best, Math.sqrt(center.distanceToSqr(candidate.getCenter())));
		}
		List<HitPart> result = new ArrayList<>();
		for (HitPart candidate : pool) {
			double distance = Math.sqrt(center.distanceToSqr(candidate.getCenter()));
			if (distance <= best + epsilon) {
				result.add(candidate);
			}
		}
		return result;
	}

	private static List<HitPart> preferHead(List<HitPart> pool) {
		List<HitPart> heads = new ArrayList<>();
		for (HitPart candidate : pool) {
			if (candidate.isHead()) {
				heads.add(candidate);
			}
		}
		if (heads.isEmpty()) {
			return pool;
		}
		return heads;
	}

	private static HitPart naturalFirst(List<HitPart> pool) {
		HitPart best = pool.get(0);
		for (int index = 1; index < pool.size(); index++) {
			HitPart candidate = pool.get(index);
			if (candidate.getOrder() < best.getOrder()) {
				best = candidate;
				continue;
			}
			if (candidate.getOrder() > best.getOrder()) {
				continue;
			}
			if (candidate.getBoxIndex() < best.getBoxIndex()) {
				best = candidate;
				continue;
			}
			if (candidate.getBoxIndex() > best.getBoxIndex()) {
				continue;
			}
			if (candidate.getPartId().toString().compareTo(best.getPartId().toString()) < 0) {
				best = candidate;
			}
		}
		return best;
	}
}