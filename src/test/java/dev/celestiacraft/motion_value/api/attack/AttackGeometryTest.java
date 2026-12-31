package dev.celestiacraft.motion_value.api.attack;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class AttackGeometryTest {
	private static int checks;

	public static void main(String[] args) {
		testVolumeSampling();
		testVolumeValidation();
		testStaticIntersections();
		testSweptShapes();
		testSweptContainer();
		testHitStopPolicy();
		System.out.println("Attack geometry checks passed: " + checks);
	}

	private static void testVolumeSampling() {
		HitVolume sphere = HitVolume.fromJson(json("{\"shape\":\"sphere\",\"radius\":1.0,\"offset\":[0,1,0],\"keyframes\":[{\"tick\":4,\"offset\":[4,1,0]}]}"));
		check(sphere.getShape() == HitShapeType.SPHERE, "sphere shape");
		near(sphere.offsetAt(0).x, 0.0D, "sphere offset tick 0");
		near(sphere.offsetAt(2).x, 2.0D, "sphere offset tick 2");
		near(sphere.offsetAt(4).x, 4.0D, "sphere offset tick 4");
		near(sphere.offsetAt(9).x, 4.0D, "sphere offset holds last");
		WorldVolume sampled = sphere.sample(2, new Vec3(1.0D, 2.0D, 3.0D));
		check(sampled.getType() == HitShapeType.SPHERE, "sampled sphere type");
		near(sampled.getCenter().x, 3.0D, "sampled sphere center x");
		near(sampled.getCenter().y, 3.0D, "sampled sphere center y");
		near(sampled.getCenter().z, 3.0D, "sampled sphere center z");
		near(sampled.boundingBox().minX, 2.0D, "sampled sphere min x");
		near(sampled.boundingBox().maxY, 4.0D, "sampled sphere max y");
		HitVolume zeroFrame = HitVolume.fromJson(json("{\"shape\":\"sphere\",\"radius\":0.5,\"offset\":[9,9,9],\"keyframes\":[{\"tick\":0,\"offset\":[1,0,0]},{\"tick\":2,\"offset\":[3,0,0]}]}"));
		near(zeroFrame.offsetAt(0).x, 1.0D, "tick zero overrides base");
		near(zeroFrame.offsetAt(1).x, 2.0D, "interpolates after zero frame");
		near(zeroFrame.offsetAt(2).x, 3.0D, "reaches second frame");
		near(zeroFrame.offsetAt(7).x, 3.0D, "holds last frame");
		near(zeroFrame.offsetAt(0).y, 0.0D, "zero frame replaces y");
		HitVolume box = HitVolume.fromJson(json("{\"shape\":\"box\",\"size\":[2,4,6],\"offset\":[0,1,0],\"keyframes\":[{\"tick\":2,\"offset\":[0,1,2]}]}"));
		WorldVolume direct = box.worldAt(new Vec3(1.0D, 2.0D, 3.0D));
		check(direct.getType() == HitShapeType.BOX, "box type");
		near(direct.getHalfExtents().x, 1.0D, "box half x");
		near(direct.getHalfExtents().y, 2.0D, "box half y");
		near(direct.getHalfExtents().z, 3.0D, "box half z");
		near(direct.boundingBox().minX, 0.0D, "box min x");
		near(direct.boundingBox().maxZ, 6.0D, "box max z");
		WorldVolume moved = box.sample(1, new Vec3(1.0D, 2.0D, 3.0D));
		near(moved.getCenter().x, 1.0D, "moved box x");
		near(moved.getCenter().y, 3.0D, "moved box y");
		near(moved.getCenter().z, 4.0D, "moved box z");
		near(moved.boundingBox().minY, 1.0D, "moved box min y");
		near(moved.boundingBox().maxZ, 7.0D, "moved box max z");
		HitVolume capsule = HitVolume.fromJson(json("{\"shape\":\"capsule\",\"radius\":0.5,\"offset\":[1,0,0],\"end\":[0,3,0]}"));
		WorldVolume capsuleVolume = capsule.sample(0, Vec3.ZERO);
		check(capsuleVolume.getType() == HitShapeType.CAPSULE, "capsule type");
		near(capsuleVolume.getA().x, 1.0D, "capsule a");
		near(capsuleVolume.getB().y, 3.0D, "capsule b");
		near(capsuleVolume.getRadius(), 0.5D, "capsule radius");
		near(capsuleVolume.boundingBox().minX, 0.5D, "capsule min x");
		near(capsuleVolume.boundingBox().minY, -0.5D, "capsule min y");
		near(capsuleVolume.boundingBox().maxX, 1.5D, "capsule max x");
		near(capsuleVolume.boundingBox().maxY, 3.5D, "capsule max y");
		List<HitVolume> all = HitVolume.parseAll(List.of(json("{\"shape\":\"sphere\",\"radius\":1}"),
				json("{\"shape\":\"box\",\"size\":[1,1,1]}"),
				json("{\"shape\":\"capsule\",\"radius\":1,\"end\":[0,1,0]}")));
		check(all.size() == 3 && all.get(0).getShape() == HitShapeType.SPHERE
				&& all.get(1).getShape() == HitShapeType.BOX && all.get(2).getShape() == HitShapeType.CAPSULE,
				"parse all shapes");
	}

	private static void testVolumeValidation() {
		expectIllegal(() -> { HitVolume.fromJson(json("{\"shape\":\"sphere\",\"radius\":0}")); }, "zero radius");
		expectIllegal(() -> { HitVolume.fromJson(json("{\"shape\":\"box\"}")); }, "box missing size");
		expectIllegal(() -> { HitVolume.fromJson(json("{\"shape\":\"box\",\"size\":[1,0,1]}")); }, "box zero size");
		expectIllegal(() -> { HitVolume.fromJson(json("{\"shape\":\"capsule\",\"radius\":1}")); }, "capsule missing end");
		expectIllegal(() -> { HitVolume.fromJson(json("{\"shape\":\"sphere\",\"radius\":1,\"keyframes\":[{\"tick\":2,\"offset\":[0,0,0]},{\"tick\":2,\"offset\":[1,0,0]}]}")); }, "duplicate keyframe ticks");
		expectIllegal(() -> { HitVolume.fromJson(json("{\"shape\":\"cone\",\"radius\":1}")); }, "unknown shape");
		expectIllegal(() -> { new HitKeyframe(-1, Vec3.ZERO); }, "negative keyframe tick");
		expectIllegal(() -> { WorldVolume.sphere(Vec3.ZERO, -1.0D); }, "negative world sphere radius");
	}

	private static void testStaticIntersections() {
		WorldVolume sphere = WorldVolume.sphere(Vec3.ZERO, 1.0D);
		check(HitGeometry.intersects(sphere, new AABB(0.5D, -0.5D, -0.5D, 1.5D, 0.5D, 0.5D)), "sphere overlaps box");
		check(HitGeometry.intersects(sphere, new AABB(1.0D, -0.5D, -0.5D, 1.5D, 0.5D, 0.5D)), "sphere touches box");
		check(!HitGeometry.intersects(sphere, new AABB(1.01D, -0.5D, -0.5D, 1.5D, 0.5D, 0.5D)), "sphere misses box");
		WorldVolume box = WorldVolume.box(Vec3.ZERO, new Vec3(2.0D, 2.0D, 2.0D));
		check(HitGeometry.intersects(box, new AABB(1.0D, 1.0D, 1.0D, 3.0D, 3.0D, 3.0D)), "box touches box");
		check(!HitGeometry.intersects(box, new AABB(1.001D, 1.001D, 1.001D, 3.0D, 3.0D, 3.0D)), "box misses box");
		WorldVolume capsule = WorldVolume.capsule(new Vec3(0.0D, 0.0D, 0.0D), new Vec3(0.0D, 4.0D, 0.0D), 0.5D);
		check(HitGeometry.intersects(capsule, new AABB(0.5D, -0.5D, -0.5D, 1.5D, 0.5D, 0.5D)), "capsule touches box");
		check(!HitGeometry.intersects(capsule, new AABB(0.5001D, -0.5D, -0.5D, 1.5D, 0.5D, 0.5D)), "capsule misses box");
		near(HitGeometry.pointToBoxDistanceSq(new Vec3(2.0D, 3.0D, 0.0D), new AABB(0.0D, 0.0D, 0.0D, 1.0D, 1.0D, 1.0D)), 5.0D, "point distance sq");
		near(HitGeometry.lineToBoxDistanceSq(new Vec3(0.0D, 0.0D, 0.0D), new Vec3(10.0D, 0.0D, 0.0D),
				new AABB(3.0D, 1.0D, 0.0D, 4.0D, 2.0D, 1.0D)), 1.0D, "parallel line distance sq");
		near(HitGeometry.lineToBoxDistanceSq(new Vec3(-1.0D, 0.5D, 0.5D), new Vec3(10.0D, 0.5D, 0.5D),
				new AABB(0.0D, 0.0D, 0.0D, 1.0D, 1.0D, 1.0D)), 0.0D, "line crosses box");
		near(HitGeometry.lineToBoxDistanceSq(new Vec3(-1.0D, -1.0D, -1.0D), new Vec3(2.0D, 2.0D, 2.0D),
				new AABB(0.0D, 1.0D, 0.0D, 1.0D, 2.0D, 1.0D)), 0.0D, "diagonal touches edge");
		HitGeometry.LineMinimum minimum = HitGeometry.lineMinimum(new Vec3(0.0D, 0.0D, 0.0D),
				new Vec3(10.0D, 0.0D, 0.0D), new AABB(3.0D, 1.0D, 0.0D, 4.0D, 2.0D, 1.0D));
		near(minimum.getDistanceSq(), 1.0D, "line minimum distance");
		check(minimum.getParam() >= 0.3D - 1.0E-9D && minimum.getParam() <= 0.4D + 1.0E-9D, "line minimum param range");
		AABB unit = new AABB(0.0D, 0.0D, 0.0D, 1.0D, 1.0D, 1.0D);
		check(HitGeometry.lineIntersectsBox(new Vec3(0.0D, 0.5D, 0.5D), new Vec3(10.0D, 0.5D, 0.5D), unit), "line intersects slab");
		check(!HitGeometry.lineIntersectsBox(new Vec3(0.0D, 2.0D, 0.5D), new Vec3(10.0D, 2.0D, 0.5D), unit), "line misses slab");
		check(HitGeometry.lineIntersectsBox(new Vec3(0.5D, 0.5D, 0.5D), new Vec3(0.5D, 0.5D, 0.5D), unit), "zero length inside");
		check(!HitGeometry.lineIntersectsBox(new Vec3(0.5D, 2.0D, 0.5D), new Vec3(0.5D, 2.0D, 0.5D), unit), "zero length outside");
	}

	private static void testSweptShapes() {
		WorldVolume sphereStart = WorldVolume.sphere(new Vec3(-2.0D, 0.0D, 0.0D), 0.2D);
		WorldVolume sphereEnd = WorldVolume.sphere(new Vec3(2.0D, 0.0D, 0.0D), 0.2D);
		AABB cornerBox = new AABB(0.0D, 0.1D, 0.1D, 1.0D, 1.0D, 1.0D);
		check(HitGeometry.sweptIntersects(sphereStart, sphereEnd, cornerBox), "sphere sweep reaches edge");
		WorldVolume thinStart = WorldVolume.sphere(new Vec3(-2.0D, 0.0D, 0.0D), 0.1D);
		WorldVolume thinEnd = WorldVolume.sphere(new Vec3(2.0D, 0.0D, 0.0D), 0.1D);
		check(!HitGeometry.sweptIntersects(thinStart, thinEnd, cornerBox), "sphere sweep misses by radius");
		WorldVolume movingBox = WorldVolume.box(new Vec3(-3.0D, 0.0D, 0.0D), new Vec3(1.0D, 1.0D, 1.0D));
		WorldVolume shortBox = WorldVolume.box(new Vec3(3.0D, 0.0D, 0.0D), new Vec3(1.0D, 1.0D, 1.0D));
		WorldVolume reachedBox = WorldVolume.box(new Vec3(5.0D, 0.0D, 0.0D), new Vec3(1.0D, 1.0D, 1.0D));
		AABB target = new AABB(5.0D, -1.0D, -1.0D, 6.0D, 1.0D, 1.0D);
		check(!HitGeometry.sweptIntersects(movingBox, shortBox, target), "box sweep stops short");
		check(HitGeometry.sweptIntersects(movingBox, reachedBox, target), "box sweep reaches target");
		WorldVolume capsuleStart = WorldVolume.capsule(new Vec3(0.0D, 0.0D, -1.0D), new Vec3(0.0D, 0.0D, 1.0D), 0.5D);
		WorldVolume capsuleEnd = WorldVolume.capsule(new Vec3(4.0D, 0.0D, -1.0D), new Vec3(4.0D, 0.0D, 1.0D), 0.5D);
		check(HitGeometry.sweptIntersects(capsuleStart, capsuleEnd, new AABB(1.9D, -0.1D, 0.4D, 2.1D, 0.1D, 0.6D)), "capsule sweep hits path");
		check(!HitGeometry.sweptIntersects(capsuleStart, capsuleEnd, new AABB(1.9D, 2.0D, 0.4D, 2.1D, 2.1D, 0.6D)), "capsule sweep misses above");
		check(!HitGeometry.sweptIntersects(capsuleStart, capsuleEnd, new AABB(4.6D, -0.1D, 0.4D, 4.8D, 0.1D, 0.6D)), "capsule sweep misses beyond end");
		check(HitGeometry.sweptIntersects(capsuleStart, capsuleEnd, new AABB(4.5D, -0.1D, 0.4D, 4.7D, 0.1D, 0.6D)), "capsule sweep touches boundary");
		WorldVolume badCapsule = WorldVolume.capsule(new Vec3(4.0D, 0.0D, -1.0D), new Vec3(4.0D, 0.0D, 2.0D), 0.5D);
		expectIllegal(() -> { HitGeometry.sweptIntersects(capsuleStart, badCapsule, cornerBox); }, "non rigid capsule sweep");
		expectIllegal(() -> { HitGeometry.sweptIntersects(sphereStart, movingBox, target); }, "mismatched shapes");
		Vec3 axis = new Vec3(0.0D, 0.0D, 2.0D);
		Vec3 delta = new Vec3(4.0D, 0.0D, 0.0D);
		near(HitGeometry.parallelogramToBoxDistanceSq(Vec3.ZERO, axis, delta, pointBox(2.0D, 1.0D, 1.0D)), 1.0D, "parallelogram interior xz");
		near(HitGeometry.parallelogramToBoxDistanceSq(Vec3.ZERO, axis, delta, pointBox(5.0D, 1.0D, 1.0D)), 2.0D, "parallelogram corner");
		near(HitGeometry.parallelogramToBoxDistanceSq(Vec3.ZERO, axis, delta, pointBox(2.0D, 0.0D, 3.0D)), 1.0D, "parallelogram z beyond");
		near(HitGeometry.parallelogramToBoxDistanceSq(Vec3.ZERO, axis, delta, pointBox(2.0D, 0.0D, 1.0D)), 0.0D, "parallelogram inside");
		WorldVolume staticSphere = WorldVolume.sphere(new Vec3(0.0D, 0.0D, 0.0D), 0.5D);
		check(HitGeometry.sweptIntersects(staticSphere, staticSphere, new AABB(0.0D, 0.0D, 0.0D, 1.0D, 1.0D, 1.0D)), "zero sweep equals static");
	}

	private static void testSweptContainer() {
		SweptVolume single = SweptVolume.of(WorldVolume.sphere(Vec3.ZERO, 1.0D));
		check(!single.isSwept() && single.getEnd() == null, "static swept volume");
		check(single.intersects(new AABB(0.5D, -0.5D, -0.5D, 1.5D, 0.5D, 0.5D)), "static swept intersects");
		WorldVolume start = WorldVolume.sphere(new Vec3(-2.0D, 0.0D, 0.0D), 0.2D);
		WorldVolume end = WorldVolume.sphere(new Vec3(2.0D, 0.0D, 0.0D), 0.2D);
		SweptVolume swept = SweptVolume.of(start, end);
		check(swept.isSwept() && swept.getStart() == start && swept.getEnd() == end, "swept accessors");
		near(swept.boundingBox().minX, -2.2D, "swept bounds min x");
		near(swept.boundingBox().maxX, 2.2D, "swept bounds max x");
		check(swept.intersects(new AABB(0.0D, 0.1D, 0.1D, 1.0D, 1.0D, 1.0D)), "swept container intersects");
		check(!SweptVolume.of(start, end).intersects(new AABB(0.0D, 3.0D, 0.1D, 1.0D, 4.0D, 1.0D)), "swept container misses");
	}

	private static void testHitStopPolicy() {
		check(HitStopPolicy.NONE.combine(5, 10) == 0, "hit stop none");
		check(HitStopPolicy.MAX.combine(5, 3) == 5, "hit stop max keeps larger");
		check(HitStopPolicy.MAX.combine(2, 7) == 7, "hit stop max takes next");
		check(HitStopPolicy.MAX.combine(2, -4) == 2, "hit stop max ignores negative");
		check(HitStopPolicy.SUM.combine(5, 3) == 8, "hit stop sum");
		check(HitStopPolicy.SUM.combine(5, -3) == 5, "hit stop sum ignores negative");
	}

	private static AABB pointBox(double x, double y, double z) {
		return new AABB(x, y, z, x, y, z);
	}

	private static void expectIllegal(Runnable action, String label) {
		try {
			action.run();
		} catch (IllegalArgumentException exception) {
			checks++;
			return;
		}
		throw new AssertionError("Expected IllegalArgumentException: " + label);
	}

	private static JsonObject json(String value) {
		return JsonParser.parseString(value).getAsJsonObject();
	}

	private static void near(double value, double expected, String label) {
		check(Math.abs(value - expected) < 0.00001D, label + ": expected " + expected + ", got " + value);
	}

	private static void check(boolean ok, String label) {
		if (!ok) {
			throw new AssertionError(label);
		}
		checks++;
	}
}