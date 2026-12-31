package dev.celestiacraft.motion_value.api.attack;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public class HitGeometry {
	public static final double EPSILON = 1.0E-9D;
	public static final int MAX_SWEEP_ITERATIONS = 64;

	private HitGeometry() {
	}

	// 静态形状与包围盒相交, 边界接触视为相交
	public static boolean intersects(WorldVolume volume, AABB box) {
		Objects.requireNonNull(volume, "volume");
		Objects.requireNonNull(box, "box");
		if (volume.getType() == HitShapeType.SPHERE) {
			return pointToBoxDistanceSq(volume.getCenter(), box) <= volume.getRadius() * volume.getRadius() + EPSILON;
		}
		if (volume.getType() == HitShapeType.BOX) {
			return boxOverlap(volume.boundingBox(), box);
		}
		return lineToBoxDistanceSq(volume.getA(), volume.getB(), box) <= volume.getRadius() * volume.getRadius() + EPSILON;
	}

	// 判断两个轴对齐包围盒是否在容差内重叠
	public static boolean boxOverlap(AABB first, AABB second) {
		return first.minX <= second.maxX + EPSILON && first.maxX >= second.minX - EPSILON
				&& first.minY <= second.maxY + EPSILON && first.maxY >= second.minY - EPSILON
				&& first.minZ <= second.maxZ + EPSILON && first.maxZ >= second.minZ - EPSILON;
	}

	// 返回点到轴对齐包围盒的最短距离平方
	public static double pointToBoxDistanceSq(Vec3 point, AABB box) {
		double dx = axisDistance(point.x, box.minX, box.maxX);
		double dy = axisDistance(point.y, box.minY, box.maxY);
		double dz = axisDistance(point.z, box.minZ, box.maxZ);
		return dx * dx + dy * dy + dz * dz;
	}

	// 返回线段到轴对齐包围盒的最短距离平方
	public static double lineToBoxDistanceSq(Vec3 start, Vec3 end, AABB box) {
		return lineMinimum(start, end, box).getDistanceSq();
	}

	// 求线段上离包围盒最近的参数与距离平方
	public static LineMinimum lineMinimum(Vec3 start, Vec3 end, AABB box) {
		Objects.requireNonNull(start, "start");
		Objects.requireNonNull(end, "end");
		Objects.requireNonNull(box, "box");
		List<Double> breaks = new ArrayList<>();
		breaks.add(0.0D);
		breaks.add(1.0D);
		addBreak(breaks, start.x, end.x - start.x, box.minX, box.maxX);
		addBreak(breaks, start.y, end.y - start.y, box.minY, box.maxY);
		addBreak(breaks, start.z, end.z - start.z, box.minZ, box.maxZ);
		Collections.sort(breaks);
		double bestParam = 0.0D;
		double bestDistance = Double.POSITIVE_INFINITY;
		for (double value : breaks) {
			double candidate = pointToBoxDistanceSq(pointAt(start, end, value), box);
			if (candidate < bestDistance) {
				bestDistance = candidate;
				bestParam = value;
			}
		}
		for (int index = 0; index + 1 < breaks.size(); index++) {
			double left = breaks.get(index);
			double right = breaks.get(index + 1);
			if (right - left <= 1.0E-14D) {
				continue;
			}
			double middle = (left + right) * 0.5D;
			double[] coefficients = quadratic(start, end, middle, box);
			if (coefficients[0] > 1.0E-18D) {
				double vertex = -coefficients[1] / (2.0D * coefficients[0]);
				if (vertex > left && vertex < right) {
					double candidate = pointToBoxDistanceSq(pointAt(start, end, vertex), box);
					if (candidate < bestDistance) {
						bestDistance = candidate;
						bestParam = vertex;
					}
				}
			}
		}
		return new LineMinimum(bestParam, bestDistance);
	}

	// 判断形状从 start 平移到 end 的扫掠体是否与包围盒相交
	public static boolean sweptIntersects(WorldVolume start, WorldVolume end, AABB box) {
		Objects.requireNonNull(start, "start");
		Objects.requireNonNull(end, "end");
		Objects.requireNonNull(box, "box");
		if (start.getType() != end.getType()) {
			throw new IllegalArgumentException("Swept volumes must share the same shape type");
		}
		if (start.getType() == HitShapeType.SPHERE) {
			return lineToBoxDistanceSq(start.getCenter(), end.getCenter(), box)
					<= start.getRadius() * start.getRadius() + EPSILON;
		}
		if (start.getType() == HitShapeType.BOX) {
			Vec3 half = start.getHalfExtents();
			AABB expanded = new AABB(box.minX - half.x, box.minY - half.y, box.minZ - half.z,
					box.maxX + half.x, box.maxY + half.y, box.maxZ + half.z);
			return lineIntersectsBox(start.getCenter(), end.getCenter(), expanded);
		}
		Vec3 deltaA = end.getA().subtract(start.getA());
		Vec3 deltaB = end.getB().subtract(start.getB());
		if (deltaA.distanceToSqr(deltaB) > 1.0E-12D) {
			throw new IllegalArgumentException("Swept capsule must translate rigidly");
		}
		Vec3 axis = start.getB().subtract(start.getA());
		double distance = parallelogramToBoxDistanceSq(start.getA(), axis, deltaA, box);
		return distance <= start.getRadius() * start.getRadius() + EPSILON;
	}

	// 返回扫掠前后两个形状包围盒的并集
	public static AABB sweptBoundingBox(WorldVolume start, WorldVolume end) {
		Objects.requireNonNull(start, "start");
		Objects.requireNonNull(end, "end");
		return start.boundingBox().minmax(end.boundingBox());
	}

	// 判断线段是否穿过轴对齐包围盒, 边界接触视为穿过
	public static boolean lineIntersectsBox(Vec3 start, Vec3 end, AABB box) {
		double[] origins = {start.x, start.y, start.z};
		double[] deltas = {end.x - start.x, end.y - start.y, end.z - start.z};
		double[] lows = {box.minX, box.minY, box.minZ};
		double[] highs = {box.maxX, box.maxY, box.maxZ};
		double minimum = 0.0D;
		double maximum = 1.0D;
		for (int axis = 0; axis < 3; axis++) {
			if (Math.abs(deltas[axis]) <= 1.0E-14D) {
				if (origins[axis] < lows[axis] - EPSILON || origins[axis] > highs[axis] + EPSILON) {
					return false;
				}
				continue;
			}
			double first = (lows[axis] - origins[axis]) / deltas[axis];
			double second = (highs[axis] - origins[axis]) / deltas[axis];
			if (first > second) {
				double swap = first;
				first = second;
				second = swap;
			}
			if (first > minimum) {
				minimum = first;
			}
			if (second < maximum) {
				maximum = second;
			}
			if (minimum > maximum + EPSILON) {
				return false;
			}
		}
		return true;
	}

	// 求平行四边形到包围盒的最短距离平方, 以凸坐标下降收敛
	public static double parallelogramToBoxDistanceSq(Vec3 origin, Vec3 axis, Vec3 delta, AABB box) {
		if (delta.lengthSqr() <= 1.0E-18D) {
			return lineToBoxDistanceSq(origin, origin.add(axis), box);
		}
		double best = Double.POSITIVE_INFINITY;
		double[] starts = {0.0D, 0.5D, 1.0D};
		for (double initial : starts) {
			Vec3 base = origin.add(delta.scale(initial));
			LineMinimum first = lineMinimum(base, base.add(axis), box);
			double u = first.getParam();
			double v = initial;
			double current = first.getDistanceSq();
			for (int iteration = 0; iteration < MAX_SWEEP_ITERATIONS; iteration++) {
				Vec3 fixedU = origin.add(axis.scale(u));
				LineMinimum vStep = lineMinimum(fixedU, fixedU.add(delta), box);
				double newV = vStep.getParam();
				Vec3 fixedV = origin.add(delta.scale(newV));
				LineMinimum uStep = lineMinimum(fixedV, fixedV.add(axis), box);
				double newU = uStep.getParam();
				double candidate = uStep.getDistanceSq();
				double change = Math.abs(newU - u) + Math.abs(newV - v);
				if (candidate < current) {
					current = candidate;
				}
				u = newU;
				v = newV;
				if (change <= 1.0E-12D) {
					break;
				}
			}
			if (current < best) {
				best = current;
			}
		}
		return best;
	}

	private static double axisDistance(double coordinate, double minimum, double maximum) {
		if (coordinate < minimum) {
			return minimum - coordinate;
		}
		if (coordinate > maximum) {
			return coordinate - maximum;
		}
		return 0.0D;
	}

	private static void addBreak(List<Double> breaks, double origin, double delta, double minimum, double maximum) {
		if (Math.abs(delta) <= 1.0E-14D) {
			return;
		}
		double first = (minimum - origin) / delta;
		double second = (maximum - origin) / delta;
		if (first > 0.0D && first < 1.0D) {
			breaks.add(first);
		}
		if (second > 0.0D && second < 1.0D) {
			breaks.add(second);
		}
	}

	private static Vec3 pointAt(Vec3 start, Vec3 end, double parameter) {
		return new Vec3(start.x + (end.x - start.x) * parameter,
				start.y + (end.y - start.y) * parameter,
				start.z + (end.z - start.z) * parameter);
	}

	private static double[] quadratic(Vec3 start, Vec3 end, double middle, AABB box) {
		Vec3 middlePoint = pointAt(start, end, middle);
		double[][] axes = {
				{start.x, end.x - start.x, middlePoint.x, box.minX, box.maxX},
				{start.y, end.y - start.y, middlePoint.y, box.minY, box.maxY},
				{start.z, end.z - start.z, middlePoint.z, box.minZ, box.maxZ}
		};
		double quadratic = 0.0D;
		double linear = 0.0D;
		for (double[] axis : axes) {
			double alpha = 0.0D;
			double beta = 0.0D;
			if (axis[2] < axis[3]) {
				alpha = -axis[1];
				beta = axis[3] - axis[0];
			} else if (axis[2] > axis[4]) {
				alpha = axis[1];
				beta = axis[0] - axis[4];
			}
			quadratic += alpha * alpha;
			linear += alpha * beta;
		}
		return new double[]{quadratic, 2.0D * linear};
	}

	public static class LineMinimum {
		private final double param;
		private final double distanceSq;

		public LineMinimum(double param, double distanceSq) {
			this.param = param;
			this.distanceSq = distanceSq;
		}

		public double getParam() {
			return param;
		}

		public double getDistanceSq() {
			return distanceSq;
		}
	}
}