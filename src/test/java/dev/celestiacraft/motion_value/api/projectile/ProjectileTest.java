package dev.celestiacraft.motion_value.api.projectile;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class ProjectileTest {
	private static int checks;

	public static void main(String[] args) {
		testDefinitionDefaults();
		testDefinitionJson();
		testDefinitionValidation();
		testRegistry();
		testBallistics();
		testLimitsAndSegmentValidation();
		testStraightFlight();
		testGravityAndDrag();
		testCollisionPriority();
		testInitialOverlap();
		testUnloadedAndInvalid();
		testDiagonalChunkAndInvalidation();
		testLifetimeAndExplosion();
		System.out.println("Projectile checks passed: " + checks);
	}

	// 验证定义默认值与构造器
	private static void testDefinitionDefaults() {
		ProjectileDefinition defaults = ProjectileDefinition.defaults();
		check(defaults.getSpeed() == ProjectileDefinition.DEFAULT_SPEED, "default speed");
		check(defaults.getGravity() == ProjectileDefinition.DEFAULT_GRAVITY, "default gravity");
		check(defaults.getDrag() == ProjectileDefinition.DEFAULT_DRAG, "default drag");
		check(defaults.getLifetime() == ProjectileDefinition.DEFAULT_LIFETIME, "default lifetime");
		check(defaults.getHitRadius() == ProjectileDefinition.DEFAULT_HIT_RADIUS, "default hit radius");
		check(defaults.getImpactSegment() == ProjectileDefinition.DEFAULT_IMPACT_SEGMENT, "default impact segment");
		check(defaults.getExplosionRadius() == null, "default no explosion");
		check(defaults.getExplosionSegment() == ProjectileDefinition.DEFAULT_EXPLOSION_SEGMENT, "default explosion segment");
		ProjectileDefinition fromEmpty = ProjectileDefinition.fromJson(json("{}"));
		check(fromEmpty.getSpeed() == defaults.getSpeed() && fromEmpty.getLifetime() == defaults.getLifetime(),
				"empty json defaults");
		ProjectileDefinition built = ProjectileDefinition.builder().speed(3.0D).gravity(0.1D).drag(0.5D).lifetime(5)
				.hitRadius(0.2D).impactSegment(1).explosion(2.0D, 4).build();
		check(built.getSpeed() == 3.0D && built.getGravity() == 0.1D && built.getDrag() == 0.5D, "builder motion");
		check(built.getLifetime() == 5 && built.getHitRadius() == 0.2D && built.getImpactSegment() == 1, "builder fields");
		check(built.getExplosionRadius() != null && built.getExplosionRadius().doubleValue() == 2.0D
				&& built.getExplosionSegment() == 4, "builder explosion");
	}

	// 验证完整 JSON 参数解析
	private static void testDefinitionJson() {
		ProjectileDefinition definition = ProjectileDefinition.fromJson(json(
				"{\"speed\":2.5,\"gravity\":0.4,\"drag\":0.25,\"lifetime\":30,\"hit_radius\":0.3,"
						+ "\"impact_segment\":2,\"explosion\":{\"radius\":4.0,\"segment\":3}}"));
		check(definition.getSpeed() == 2.5D && definition.getGravity() == 0.4D, "json speed gravity");
		check(definition.getDrag() == 0.25D && definition.getLifetime() == 30, "json drag lifetime");
		check(definition.getHitRadius() == 0.3D && definition.getImpactSegment() == 2, "json radius segment");
		check(definition.getExplosionRadius() != null && definition.getExplosionRadius().doubleValue() == 4.0D,
				"json explosion radius");
		check(definition.getExplosionSegment() == 3, "json explosion segment");
		ProjectileDefinition defaultExplosion = ProjectileDefinition.fromJson(json("{\"explosion\":{\"radius\":1.5}}"));
		check(defaultExplosion.getExplosionRadius() != null
				&& defaultExplosion.getExplosionRadius().doubleValue() == 1.5D
				&& defaultExplosion.getExplosionSegment() == 0, "json explosion default segment");
	}

	// 验证非法参数全部拒绝
	private static void testDefinitionValidation() {
		expectInvalid("zero speed", 0.0D, 0.0D, 0.0D, 1, 0.0D, 0, null, 0);
		expectInvalid("negative speed", -1.0D, 0.0D, 0.0D, 1, 0.0D, 0, null, 0);
		expectInvalid("nan speed", Double.NaN, 0.0D, 0.0D, 1, 0.0D, 0, null, 0);
		expectInvalid("infinite gravity", 1.0D, Double.POSITIVE_INFINITY, 0.0D, 1, 0.0D, 0, null, 0);
		expectInvalid("negative gravity", 1.0D, -0.1D, 0.0D, 1, 0.0D, 0, null, 0);
		expectInvalid("negative drag", 1.0D, 0.0D, -0.1D, 1, 0.0D, 0, null, 0);
		expectInvalid("excessive drag", 1.0D, 0.0D, 1.1D, 1, 0.0D, 0, null, 0);
		expectInvalid("zero lifetime", 1.0D, 0.0D, 0.0D, 0, 0.0D, 0, null, 0);
		expectInvalid("negative hit radius", 1.0D, 0.0D, 0.0D, 1, -0.1D, 0, null, 0);
		expectInvalid("negative impact segment", 1.0D, 0.0D, 0.0D, 1, 0.0D, -1, null, 0);
		expectInvalid("zero explosion radius", 1.0D, 0.0D, 0.0D, 1, 0.0D, 0, 0.0D, 0);
		expectInvalid("negative explosion segment", 1.0D, 0.0D, 0.0D, 1, 0.0D, 0, 1.0D, -1);
		expectInvalid("excessive speed", ProjectileDefinition.MAX_SPEED + 0.1D, 0.0D, 0.0D, 1, 0.0D, 0,
				null, 0);
		expectInvalid("excessive gravity", 1.0D, ProjectileDefinition.MAX_GRAVITY + 0.1D, 0.0D, 1, 0.0D, 0,
				null, 0);
		expectInvalid("excessive hit radius", 1.0D, 0.0D, 0.0D, 1, ProjectileDefinition.MAX_HIT_RADIUS + 0.1D,
				0, null, 0);
		expectInvalid("excessive explosion radius", 1.0D, 0.0D, 0.0D, 1, 0.0D, 0,
				ProjectileDefinition.MAX_EXPLOSION_RADIUS + 0.1D, 0);
		expectInvalidJson("unknown field", "{\"speed\":1.0,\"extra\":2}");
		expectInvalidJson("non numeric speed", "{\"speed\":\"fast\"}");
		expectInvalidJson("non integer lifetime", "{\"lifetime\":1.5}");
		expectInvalidJson("boolean lifetime", "{\"lifetime\":true}");
		expectInvalidJson("non object explosion", "{\"explosion\":true}");
		expectInvalidJson("missing explosion radius", "{\"explosion\":{\"segment\":1}}");
		expectInvalidJson("unknown explosion field", "{\"explosion\":{\"radius\":1.0,\"extra\":1}}");
		expectInvalidJson("negative explosion radius", "{\"explosion\":{\"radius\":-1.0}}");
		expectInvalidJson("non integer explosion segment", "{\"explosion\":{\"radius\":1.0,\"segment\":0.5}}");
	}

	// 验证按 id 注册复用与移除
	private static void testRegistry() {
		ResourceLocation first = id("first");
		ResourceLocation second = id("second");
		ProjectileDefinition a = ProjectileDefinition.builder().speed(1.0D).build();
		ProjectileDefinition b = ProjectileDefinition.builder().speed(2.0D).build();
		ProjectileRegistry.unregister(first);
		ProjectileRegistry.unregister(second);
		ProjectileRegistry.register(first, a);
		check(ProjectileRegistry.get(first) == a, "registry get same definition");
		ProjectileRegistry.register(first, b);
		check(ProjectileRegistry.get(first) == b, "registry replaces by id");
		ProjectileRegistry.register(second, json("{\"speed\":3.0}"));
		check(ProjectileRegistry.get(second) != null && ProjectileRegistry.get(second).getSpeed() == 3.0D,
				"registry json definition");
		check(ProjectileRegistry.get(id("missing")) == null, "registry unknown null");
		check(ProjectileRegistry.unregister(first), "registry unregister existing");
		check(ProjectileRegistry.get(first) == null, "registry removed");
		check(!ProjectileRegistry.unregister(first), "registry unregister missing");
		ProjectileRegistry.unregister(second);
	}

	// 验证弹道速度衰减、重力与方向归一化
	private static void testBallistics() {
		ProjectileDefinition definition = ProjectileDefinition.builder().gravity(0.5D).drag(0.5D).build();
		Vec3 first = ProjectileBallistics.nextVelocity(new Vec3(2.0D, 0.0D, 0.0D), definition);
		check(near(first.x, 1.0D) && near(first.y, -0.5D) && near(first.z, 0.0D), "ballistics first velocity");
		Vec3 second = ProjectileBallistics.nextVelocity(first, definition);
		check(near(second.x, 0.5D) && near(second.y, -0.75D) && near(second.z, 0.0D), "ballistics second velocity");
		Vec3 launch = ProjectileBallistics.launchVelocity(new Vec3(3.0D, 4.0D, 0.0D), 2.0D);
		check(launch != null && near(launch.x, 1.2D) && near(launch.y, 1.6D), "ballistics launch normalized");
		check(ProjectileBallistics.launchVelocity(Vec3.ZERO, 2.0D) == null, "ballistics zero direction");
		check(ProjectileBallistics.launchVelocity(new Vec3(Double.NaN, 0.0D, 0.0D), 2.0D) == null,
				"ballistics non finite direction");
		check(!ProjectileBallistics.isFinite(new Vec3(0.0D, Double.POSITIVE_INFINITY, 0.0D)), "ballistics finite check");
		check(ProjectileBallistics.distance(new Vec3(0.0D, 0.0D, 0.0D), new Vec3(3.0D, 4.0D, 0.0D)) == 5.0D,
				"ballistics distance");
	}

	// 验证参数上限与段下标范围校验
	private static void testLimitsAndSegmentValidation() {
		ProjectileDefinition boundary = new ProjectileDefinition(ProjectileDefinition.MAX_SPEED,
				ProjectileDefinition.MAX_GRAVITY, 1.0D, 1, ProjectileDefinition.MAX_HIT_RADIUS, 0,
				ProjectileDefinition.MAX_EXPLOSION_RADIUS, 0);
		check(boundary.getSpeed() == ProjectileDefinition.MAX_SPEED
				&& boundary.getHitRadius() == ProjectileDefinition.MAX_HIT_RADIUS, "boundary limits accepted");
		ProjectileDefinition impactOnly = ProjectileDefinition.builder().impactSegment(1).build();
		check(ProjectileBallistics.segmentRangeValid(impactOnly, 2), "impact segment in range");
		check(!ProjectileBallistics.segmentRangeValid(impactOnly, 1), "impact segment out of range");
		check(!ProjectileBallistics.segmentRangeValid(impactOnly, 0), "empty segment list rejected");
		ProjectileDefinition explosive = ProjectileDefinition.builder().explosion(2.0D, 1).build();
		check(ProjectileBallistics.segmentRangeValid(explosive, 2), "explosion segment in range");
		check(!ProjectileBallistics.segmentRangeValid(explosive, 1), "explosion segment out of range");
		ProjectileDefinition disabledExplosion = new ProjectileDefinition(1.0D, 0.0D, 0.0D, 1, 0.1D, 0,
				null, 5);
		check(ProjectileBallistics.segmentRangeValid(disabledExplosion, 1),
				"disabled explosion segment ignored");
		ProjectileDefinition farExplosion = ProjectileDefinition.builder().explosion(1.0D, 5).build();
		check(!ProjectileBallistics.segmentRangeValid(farExplosion, 2), "far explosion segment rejected");
		ProjectileDefinition normal = ProjectileDefinition.builder().lifetime(3).build();
		FakeWorld tooFast = new FakeWorld();
		ProjectileFlight tooFastFlight = new ProjectileFlight(normal,
				new Vec3(ProjectileDefinition.MAX_STEP_DISTANCE + 1.0D, 0.0D, 0.0D), tooFast);
		check(tooFastFlight.advance(0, Vec3.ZERO) == null, "overlong step removed");
		check(tooFast.clipCalls == 0 && tooFast.hasNoCollisionSettlement(), "overlong step no scan");
		FakeWorld boundaryWorld = new FakeWorld();
		ProjectileFlight boundaryFlight = new ProjectileFlight(normal,
				new Vec3(ProjectileDefinition.MAX_STEP_DISTANCE, 0.0D, 0.0D), boundaryWorld);
		Vec3 moved = boundaryFlight.advance(0, Vec3.ZERO);
		check(moved != null && near(moved.x, ProjectileDefinition.MAX_STEP_DISTANCE), "boundary step accepted");
		check(boundaryWorld.clipCalls == 1, "boundary step scanned");
	}

	// 验证直线飞行、连续扫描与寿命结束
	private static void testStraightFlight() {
		FakeWorld world = new FakeWorld();
		ProjectileDefinition definition = ProjectileDefinition.builder().speed(2.0D).gravity(0.0D).drag(0.0D)
				.lifetime(3).hitRadius(0.2D).build();
		ProjectileFlight flight = new ProjectileFlight(definition, new Vec3(2.0D, 0.0D, 0.0D), world);
		Vec3 first = flight.advance(0, Vec3.ZERO);
		check(first != null && near(first.x, 2.0D) && near(first.y, 0.0D), "straight tick 0");
		check(world.clipCalls == 1 && world.startTraceCalls == 1 && world.sweepTraceCalls == 1, "straight scans tick 0");
		check(near(world.lastTraceRadius, 0.2D), "straight trace radius");
		check(world.hasNoCollisionSettlement(), "straight no settlement tick 0");
		Vec3 second = flight.advance(1, first);
		check(second != null && near(second.x, 4.0D), "straight tick 1");
		check(world.clipCalls == 2 && world.sweepTraceCalls == 2, "straight scans tick 1");
		Vec3 expired = flight.advance(2, second);
		check(expired == null, "straight final tick removed");
		check(world.clipCalls == 3 && world.hasNoCollisionSettlement(), "straight final tick scanned");
		int clips = world.clipCalls;
		check(flight.advance(3, new Vec3(4.0D, 0.0D, 0.0D)) == null && world.clipCalls == clips,
				"straight finished stays removed");
		ProjectileFlight wide = new ProjectileFlight(definition, new Vec3(2.0D, 0.0D, 0.0D), world);
		check(wide.advance(-1, Vec3.ZERO) == null, "negative age removed");
	}

	// 验证重力与阻力逐 tick 推进
	private static void testGravityAndDrag() {
		FakeWorld world = new FakeWorld();
		ProjectileDefinition definition = ProjectileDefinition.builder().speed(2.0D).gravity(0.5D).drag(0.5D)
				.lifetime(4).build();
		Vec3 initial = ProjectileBallistics.launchVelocity(new Vec3(1.0D, 0.0D, 0.0D), 2.0D);
		ProjectileFlight flight = new ProjectileFlight(definition, initial, world);
		Vec3 first = flight.advance(0, Vec3.ZERO);
		check(first != null && near(first.x, 1.0D) && near(first.y, -0.5D), "gravity drag tick 0");
		Vec3 second = flight.advance(1, first);
		check(second != null && near(second.x, 1.5D) && near(second.y, -1.25D), "gravity drag tick 1");
		Vec3 third = flight.advance(2, second);
		check(third != null && near(third.x, 1.75D) && near(third.y, -2.125D), "gravity drag tick 2");
		check(flight.advance(3, third) == null, "gravity drag expires");
	}

	// 验证方块与实体最近距离优先及段下标
	private static void testCollisionPriority() {
		FakeWorld blockCloser = new FakeWorld();
		blockCloser.blockHit = new Vec3(2.0D, 0.0D, 0.0D);
		blockCloser.sweepContact = new ProjectileWorld.EntityContact(new Vec3(4.0D, 0.0D, 0.0D), "target");
		ProjectileDefinition explosive = ProjectileDefinition.builder().lifetime(5).hitRadius(0.2D)
				.impactSegment(1).explosion(2.5D, 3).build();
		ProjectileFlight blockFlight = new ProjectileFlight(explosive, new Vec3(6.0D, 0.0D, 0.0D), blockCloser);
		check(blockFlight.advance(0, Vec3.ZERO) == null, "block closer finishes");
		check(blockCloser.clipCalls == 1 && blockCloser.sweepTraceCalls == 1, "block closer scanned");
		check(blockCloser.countPrefix("impact:") == 0, "block closer no entity impact");
		check(blockCloser.calls.contains("area:3:2.0,0.0,0.0:2.5"), "block closer explosion segment");
		FakeWorld entityCloser = new FakeWorld();
		entityCloser.blockHit = new Vec3(5.0D, 0.0D, 0.0D);
		entityCloser.sweepContact = new ProjectileWorld.EntityContact(new Vec3(3.0D, 0.0D, 0.0D), "target");
		ProjectileFlight entityFlight = new ProjectileFlight(explosive, new Vec3(6.0D, 0.0D, 0.0D), entityCloser);
		check(entityFlight.advance(0, Vec3.ZERO) == null, "entity closer finishes");
		check(entityCloser.calls.contains("impact:1:target"), "entity closer impact segment");
		check(entityCloser.calls.contains("area:3:3.0,0.0,0.0:2.5"), "entity closer explosion");
		check(entityCloser.indexOf("impact:1:target") < entityCloser.indexOf("area:3:3.0,0.0,0.0:2.5"),
				"impact before explosion");
		FakeWorld tie = new FakeWorld();
		tie.blockHit = new Vec3(3.0D, 0.0D, 0.0D);
		tie.sweepContact = new ProjectileWorld.EntityContact(new Vec3(3.0D, 0.0D, 0.0D), "tie");
		ProjectileDefinition plain = ProjectileDefinition.builder().lifetime(5).impactSegment(2).build();
		ProjectileFlight tieFlight = new ProjectileFlight(plain, new Vec3(6.0D, 0.0D, 0.0D), tie);
		check(tieFlight.advance(0, Vec3.ZERO) == null && tie.countPrefix("impact:2:tie") == 1, "tie entity wins");
		check(tie.countPrefix("area:") == 0, "no explosion without config");
		FakeWorld blockOnly = new FakeWorld();
		blockOnly.blockHit = new Vec3(2.0D, 0.0D, 0.0D);
		ProjectileFlight blockOnlyFlight = new ProjectileFlight(plain, new Vec3(4.0D, 0.0D, 0.0D), blockOnly);
		check(blockOnlyFlight.advance(0, Vec3.ZERO) == null && blockOnly.countPrefix("impact:") == 0
				&& blockOnly.countPrefix("area:") == 0, "plain block hit silent");
	}

	// 验证初始实体重叠与方块重叠
	private static void testInitialOverlap() {
		FakeWorld entityOverlap = new FakeWorld();
		entityOverlap.startContact = new ProjectileWorld.EntityContact(Vec3.ZERO, "overlap");
		entityOverlap.blockHit = new Vec3(1.0D, 0.0D, 0.0D);
		entityOverlap.insideBlockAt = Vec3.ZERO;
		ProjectileDefinition definition = ProjectileDefinition.builder().lifetime(3).impactSegment(0)
				.explosion(1.5D, 1).build();
		ProjectileFlight entityFlight = new ProjectileFlight(definition, new Vec3(2.0D, 0.0D, 0.0D), entityOverlap);
		check(entityFlight.advance(0, Vec3.ZERO) == null, "initial entity overlap finishes");
		check(entityOverlap.clipCalls == 0 && entityOverlap.sweepTraceCalls == 0, "initial entity overlap stops motion");
		check(entityOverlap.calls.contains("impact:0:overlap"), "initial entity overlap impact");
		check(entityOverlap.calls.contains("area:1:0.0,0.0,0.0:1.5"), "initial entity overlap explosion");
		FakeWorld blockOverlap = new FakeWorld();
		blockOverlap.insideBlockAt = Vec3.ZERO;
		blockOverlap.blockHit = new Vec3(1.0D, 0.0D, 0.0D);
		ProjectileFlight blockFlight = new ProjectileFlight(definition, new Vec3(2.0D, 0.0D, 0.0D), blockOverlap);
		check(blockFlight.advance(0, Vec3.ZERO) == null, "initial block overlap finishes");
		check(blockOverlap.clipCalls == 0 && blockOverlap.sweepTraceCalls == 0, "initial block overlap stops motion");
		check(blockOverlap.countPrefix("impact:") == 0, "initial block overlap no entity impact");
		check(blockOverlap.calls.contains("area:1:0.0,0.0,0.0:1.5"), "initial block overlap explosion");
	}

	// 验证未加载区块与无效来源静默销毁
	private static void testUnloadedAndInvalid() {
		ProjectileDefinition definition = ProjectileDefinition.builder().lifetime(3).explosion(1.0D, 0).build();
		FakeWorld unloadedStart = new FakeWorld();
		unloadedStart.unloadedFromChunkX = 0;
		ProjectileFlight startFlight = new ProjectileFlight(definition, new Vec3(1.0D, 0.0D, 0.0D), unloadedStart);
		check(startFlight.advance(0, Vec3.ZERO) == null, "unloaded start removed");
		check(unloadedStart.clipCalls == 0 && unloadedStart.startTraceCalls == 0
				&& unloadedStart.countPrefix("impact:") == 0 && unloadedStart.countPrefix("area:") == 0,
				"unloaded start silent");
		FakeWorld unloadedPath = new FakeWorld();
		unloadedPath.unloadedFromChunkX = 1;
		ProjectileFlight pathFlight = new ProjectileFlight(definition, new Vec3(2.0D, 0.0D, 0.0D), unloadedPath);
		check(pathFlight.advance(0, new Vec3(15.0D, 0.0D, 0.0D)) == null, "unloaded path removed");
		check(unloadedPath.clipCalls == 0 && unloadedPath.sweepTraceCalls == 0
				&& unloadedPath.countPrefix("impact:") == 0 && unloadedPath.countPrefix("area:") == 0,
				"unloaded path silent");
		FakeWorld invalid = new FakeWorld();
		invalid.valid = false;
		ProjectileFlight invalidFlight = new ProjectileFlight(definition, new Vec3(1.0D, 0.0D, 0.0D), invalid);
		check(invalidFlight.advance(0, Vec3.ZERO) == null, "invalid source removed");
		check(invalid.traceCalls() == 0 && invalid.clipCalls == 0 && invalid.calls.size() == 0,
				"invalid source silent");
	}

	// 验证斜穿区块角落 DDA 与命中失效跳过爆炸
	private static void testDiagonalChunkAndInvalidation() {
		FakeWorld diagonal = new FakeWorld();
		diagonal.unloadChunk(0, 1);
		ProjectileDefinition definition = ProjectileDefinition.builder().lifetime(2).build();
		ProjectileFlight diagonalFlight = new ProjectileFlight(definition, new Vec3(16.0D, 0.0D, 0.5D), diagonal);
		Vec3 start = new Vec3(0.0D, 0.0D, 15.51D);
		check(diagonalFlight.advance(0, start) == null, "diagonal unloaded corner removed");
		check(diagonal.calls.contains("chunk:0:1"), "diagonal corner chunk visited");
		check(diagonal.clipCalls == 0 && diagonal.sweepTraceCalls == 0, "diagonal corner checked before clip");
		check(diagonal.countPrefix("impact:") == 0 && diagonal.countPrefix("area:") == 0,
				"diagonal unloaded silent");
		FakeWorld invalidated = new FakeWorld();
		invalidated.sweepContact = new ProjectileWorld.EntityContact(new Vec3(0.5D, 0.0D, 0.0D), "lethal");
		invalidated.invalidateOnImpact = true;
		ProjectileDefinition explosive = ProjectileDefinition.builder().lifetime(3).impactSegment(0)
				.explosion(2.0D, 1).build();
		ProjectileFlight invalidFlight = new ProjectileFlight(explosive, new Vec3(1.0D, 0.0D, 0.0D), invalidated);
		check(invalidFlight.advance(0, Vec3.ZERO) == null, "invalidating impact finishes");
		check(invalidated.countPrefix("impact:0:lethal") == 1, "impact before invalidation");
		check(invalidated.countPrefix("area:") == 0, "invalid source skips explosion");
	}

	// 验证寿命到期不触发爆炸且结束时不再推进
	private static void testLifetimeAndExplosion() {
		FakeWorld world = new FakeWorld();
		ProjectileDefinition definition = ProjectileDefinition.builder().lifetime(2).impactSegment(0)
				.explosion(2.0D, 1).build();
		ProjectileFlight flight = new ProjectileFlight(definition, new Vec3(1.0D, 0.0D, 0.0D), world);
		Vec3 first = flight.advance(0, Vec3.ZERO);
		check(first != null && near(first.x, 1.0D), "lifetime first tick moves");
		check(flight.advance(1, first) == null, "lifetime last tick expires");
		check(world.countPrefix("impact:") == 0 && world.countPrefix("area:") == 0, "expiry no settlement");
		int clips = world.clipCalls;
		check(flight.advance(2, new Vec3(1.0D, 0.0D, 0.0D)) == null && world.clipCalls == clips,
				"expired flight does not advance");
	}

	private static class FakeWorld implements ProjectileWorld {
		private final List<String> calls = new ArrayList<>();
		private final List<String> unloadedChunks = new ArrayList<>();
		private boolean valid = true;
		private int unloadedFromChunkX = Integer.MAX_VALUE;
		private boolean invalidateOnImpact;
		private @Nullable Vec3 insideBlockAt;
		private @Nullable Vec3 blockHit;
		private @Nullable ProjectileWorld.EntityContact startContact;
		private @Nullable ProjectileWorld.EntityContact sweepContact;
		private int clipCalls;
		private int startTraceCalls;
		private int sweepTraceCalls;
		private double lastTraceRadius;

		// 返回来源有效标记
		@Override
		public boolean sourceValid() {
			return valid;
		}

		// 模拟指定区块未加载
		private void unloadChunk(int chunkX, int chunkZ) {
			unloadedChunks.add(chunkX + ":" + chunkZ);
		}

		// 按区块下标与边界模拟加载状态
		@Override
		public boolean isChunkLoaded(int chunkX, int chunkZ) {
			calls.add("chunk:" + chunkX + ":" + chunkZ);
			if (chunkX >= unloadedFromChunkX) {
				return false;
			}
			return !unloadedChunks.contains(chunkX + ":" + chunkZ);
		}

		// 判断位置是否等于预设方块重叠点
		@Override
		public boolean insideBlock(Vec3 position) {
			if (insideBlockAt == null) {
				return false;
			}
			return position.distanceToSqr(insideBlockAt) < 0.0000001D;
		}

		// 返回预设方块命中位置
		@Override
		@Nullable
		public Vec3 clipBlock(Vec3 start, Vec3 end) {
			clipCalls++;
			calls.add("clip");
			return blockHit;
		}

		// 按是否零长度返回起点或扫掠实体接触
		@Override
		@Nullable
		public ProjectileWorld.EntityContact traceEntity(Vec3 start, Vec3 end, double radius) {
			lastTraceRadius = radius;
			if (start.distanceToSqr(end) < 0.0000001D) {
				startTraceCalls++;
				calls.add("trace-start");
				return startContact;
			}
			sweepTraceCalls++;
			calls.add("trace-sweep");
			return sweepContact;
		}

		// 记录实体碰撞结算
		@Override
		public void impact(int segmentIndex, ProjectileWorld.EntityContact contact) {
			calls.add("impact:" + segmentIndex + ":" + contact.getPayload());
			if (invalidateOnImpact) {
				valid = false;
			}
		}

		// 记录爆炸结算与中心半径
		@Override
		public void area(int segmentIndex, Vec3 center, double radius) {
			calls.add("area:" + segmentIndex + ":" + format(center) + ":" + radius);
		}

		// 统计指定前缀调用次数
		private int countPrefix(String prefix) {
			int count = 0;
			for (String call : calls) {
				if (call.startsWith(prefix)) {
					count++;
				}
			}
			return count;
		}

		// 查找指定调用的顺序下标
		private int indexOf(String call) {
			return calls.indexOf(call);
		}

		// 统计全部实体探测次数
		private int traceCalls() {
			return startTraceCalls + sweepTraceCalls;
		}

		// 判断是否没有命中结算调用
		private boolean hasNoCollisionSettlement() {
			return countPrefix("impact:") == 0 && countPrefix("area:") == 0;
		}
	}

	private static String format(Vec3 vector) {
		return vector.x + "," + vector.y + "," + vector.z;
	}

	private static boolean near(double left, double right) {
		return Math.abs(left - right) < 0.000001D;
	}

	private static JsonObject json(String text) {
		return JsonParser.parseString(text).getAsJsonObject();
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("test_projectile", path);
	}

	// 断言参数被构造器拒绝
	private static void expectInvalid(String label, double speed, double gravity, double drag, int lifetime,
			double hitRadius, int impactSegment, @Nullable Double explosionRadius, int explosionSegment) {
		try {
			new ProjectileDefinition(speed, gravity, drag, lifetime, hitRadius, impactSegment, explosionRadius,
					explosionSegment);
		} catch (IllegalArgumentException exception) {
			check(true, label);
			return;
		}
		throw new AssertionError(label);
	}

	// 断言非法 JSON 参数被拒绝
	private static void expectInvalidJson(String label, String text) {
		try {
			ProjectileDefinition.fromJson(json(text));
		} catch (IllegalArgumentException exception) {
			check(true, label);
			return;
		}
		throw new AssertionError(label);
	}

	private static void check(boolean condition, String label) {
		if (!condition) {
			throw new AssertionError(label);
		}
		checks++;
	}
}