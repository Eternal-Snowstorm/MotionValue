package dev.celestiacraft.motion_value.common.attack;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

public class WorldSourcesTest {
	private static final ResourceLocation TYPE = ResourceLocation.fromNamespaceAndPath("motion_value", "test_source");
	private static int checks;

	public static void main(String[] args) {
		testAddQueryRemove();
		testTickLifetimeAndEpoch();
		testStepExceptionAndReentrancy();
		testLimitsAndIsolation();
		testCleanupAndClear();
		testSnapshotValidation();
		System.out.println("World source checks passed: " + checks);
	}

	private static void testAddQueryRemove() {
		WorldSources.clearAll();
		String world = "add-remove";
		TestBinding binding = new TestBinding();
		binding.actorEntityId = 42;
		binding.ownerId = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
		Vec3 start = new Vec3(1.5D, 64.0D, -3.25D);
		long first = WorldSources.addBinding(world, binding, true, TYPE, start, 10, (age, pos) -> {
			return pos;
		});
		check(first > 0L, "first id is positive");
		check(WorldSources.matches(world, first, true), "projectile type accepted");
		check(!WorldSources.matches(world, first, false), "hazard access rejected");
		check(WorldSources.activeKey(world, first), "added source is active");
		WorldSourceSnapshot snapshot = WorldSources.snapshotKey(world, first);
		check(snapshot != null, "snapshot exists");
		check(snapshot.getId() == first, "snapshot id matches");
		check(TYPE.equals(snapshot.getType()), "snapshot type matches");
		check(snapshot.getPosition().x == 1.5D && snapshot.getPosition().y == 64.0D
				&& snapshot.getPosition().z == -3.25D, "snapshot position matches");
		check(snapshot.getAge() == 0 && snapshot.getLifetime() == 10, "initial age and lifetime");
		check(snapshot.isProjectile(), "snapshot projectile flag");
		check(snapshot.getActorEntityId() == 42, "snapshot actor entity id");
		check(binding.actorId.equals(snapshot.getActorId()), "snapshot actor uuid");
		check(binding.ownerId.equals(snapshot.getOwnerId()), "snapshot owner id");
		long second = WorldSources.addBinding(world, new TestBinding(), false, TYPE, start, 10, (age, pos) -> {
			return pos;
		});
		check(second > first, "ids increase uniquely");
		check(WorldSources.countKey(world) == 2, "count tracks entries");
		check(WorldSources.removeKey(world, first), "remove returns true");
		check(!WorldSources.activeKey(world, first), "removed source is inactive");
		check(WorldSources.snapshotKey(world, first) == null, "removed source has no snapshot");
		check(!WorldSources.removeKey(world, first), "second remove returns false");
		check(!WorldSources.removeKey(world, 999999L), "unknown id remove returns false");
		check(!WorldSources.activeKey(world, 0L), "zero id is inactive");
		WorldSources.Step noop = (age, pos) -> {
			return pos;
		};
		check(WorldSources.addBinding(null, binding, false, TYPE, start, 10, noop) == 0L, "null world rejected");
		check(WorldSources.addBinding(world, null, false, TYPE, start, 10, noop) == 0L, "null binding rejected");
		check(WorldSources.addBinding(world, binding, false, null, start, 10, noop) == 0L, "null type rejected");
		check(WorldSources.addBinding(world, binding, false, TYPE, null, 10, noop) == 0L, "null position rejected");
		check(WorldSources.addBinding(world, binding, false, TYPE, start, 0, noop) == 0L, "zero lifetime rejected");
		check(WorldSources.addBinding(world, binding, false, TYPE, start, -2, noop) == 0L, "negative lifetime rejected");
		check(WorldSources.addBinding(world, binding, false, TYPE, start, 10, null) == 0L, "null step rejected");
		check(WorldSources.addBinding(world, binding, false, TYPE, new Vec3(Double.NaN, 0.0D, 0.0D), 10, noop) == 0L,
				"NaN position rejected");
		check(WorldSources.addBinding(world, binding, false, TYPE, new Vec3(30000001.0D, 0.0D, 0.0D), 10, noop) == 0L,
				"oversized position rejected");
		binding.valid = false;
		check(WorldSources.addBinding(world, binding, false, TYPE, start, 10, noop) == 0L, "invalid binding rejected");
		binding.valid = true;
		binding.actorEntityId = 0;
		check(WorldSources.addBinding(world, binding, false, TYPE, start, 10, noop) == 0L, "invalid actor id rejected");
		binding.actorEntityId = 7;
		binding.actorId = null;
		check(WorldSources.addBinding(world, binding, false, TYPE, start, 10, noop) == 0L, "null actor uuid rejected");
		binding.actorId = UUID.fromString("00000000-0000-0000-0000-000000000007");
		binding.throwValidity = true;
		check(WorldSources.addBinding(world, binding, false, TYPE, start, 10, noop) == 0L, "throwing binding rejected");
		binding.throwValidity = false;
	}

	private static void testTickLifetimeAndEpoch() {
		WorldSources.clearAll();
		String world = "lifetime";
		int[] calls = new int[1];
		int[] lastAge = new int[] { -1 };
		long id = WorldSources.addBinding(world, new TestBinding(), false, TYPE, new Vec3(0.0D, 64.0D, 0.0D), 3,
				(age, pos) -> {
					calls[0]++;
					lastAge[0] = age;
					return pos.add(1.0D, 0.0D, 0.0D);
				});
		WorldSources.beginTickKey(world);
		check(WorldSources.tickKey(world), "first tick ran");
		check(calls[0] == 1 && lastAge[0] == 0, "first advance receives age zero");
		WorldSourceSnapshot snapshot = WorldSources.snapshotKey(world, id);
		check(snapshot.getAge() == 1 && snapshot.getPosition().x == 1.0D, "position and age updated");
		WorldSources.beginTickKey(world);
		WorldSources.tickKey(world);
		check(calls[0] == 2 && lastAge[0] == 1, "second advance receives age one");
		check(WorldSources.snapshotKey(world, id).getAge() == 2, "age reaches two");
		WorldSources.beginTickKey(world);
		WorldSources.tickKey(world);
		check(calls[0] == 3 && lastAge[0] == 2, "last advance receives age two");
		check(!WorldSources.activeKey(world, id), "source expires after lifetime");
		check(WorldSources.snapshotKey(world, id) == null, "expired source has no snapshot");
		WorldSources.beginTickKey(world);
		check(!WorldSources.tickKey(world), "empty world has no tick");
		check(calls[0] == 3, "expired source is not advanced again");
		WorldSources.clearAll();
		String epochWorld = "epoch";
		int[] existingCalls = new int[1];
		int[] newCalls = new int[1];
		long existing = WorldSources.addBinding(epochWorld, new TestBinding(), false, TYPE, new Vec3(0.0D, 0.0D, 0.0D),
				5, (age, pos) -> {
					existingCalls[0]++;
					return pos.add(0.0D, 1.0D, 0.0D);
				});
		WorldSources.beginTickKey(epochWorld);
		long addedAfterStart = WorldSources.addBinding(epochWorld, new TestBinding(), false, TYPE,
				new Vec3(5.0D, 0.0D, 0.0D), 5, (age, pos) -> {
					newCalls[0]++;
					return pos.add(0.0D, 1.0D, 0.0D);
				});
		check(WorldSources.tickKey(epochWorld), "epoch tick ran");
		check(existingCalls[0] == 1, "source existing before tick advances");
		check(newCalls[0] == 0, "source added after tick start waits");
		check(WorldSources.snapshotKey(epochWorld, addedAfterStart).getAge() == 0, "waiting source keeps age zero");
		WorldSources.beginTickKey(epochWorld);
		WorldSources.tickKey(epochWorld);
		check(newCalls[0] == 1, "source added this tick advances next tick");
		check(WorldSources.snapshotKey(epochWorld, existing).getAge() == 2, "existing source ticked twice");
		WorldSources.clearAll();
		String duringWorld = "during";
		int[] duringCalls = new int[1];
		WorldSources.beginTickKey(duringWorld);
		long duringId = WorldSources.addBinding(duringWorld, new TestBinding(), false, TYPE,
				new Vec3(0.0D, 0.0D, 0.0D), 5, (age, pos) -> {
					duringCalls[0]++;
					return pos;
				});
		WorldSources.tickKey(duringWorld);
		check(duringCalls[0] == 0, "source added in fresh tick waits");
		WorldSources.beginTickKey(duringWorld);
		WorldSources.tickKey(duringWorld);
		check(duringCalls[0] == 1 && WorldSources.snapshotKey(duringWorld, duringId).getAge() == 1,
				"fresh tick source advances on following tick");
		WorldSources.clearAll();
		String nullWorld = "destroy";
		int[] nullCalls = new int[1];
		long destroyId = WorldSources.addBinding(nullWorld, new TestBinding(), false, TYPE,
				new Vec3(0.0D, 0.0D, 0.0D), 5, (age, pos) -> {
					nullCalls[0]++;
					return null;
				});
		WorldSources.beginTickKey(nullWorld);
		WorldSources.tickKey(nullWorld);
		check(nullCalls[0] == 1 && !WorldSources.activeKey(nullWorld, destroyId), "null position destroys source");
		String invalidWorld = "invalid-pos";
		long nanId = WorldSources.addBinding(invalidWorld, new TestBinding(), false, TYPE,
				new Vec3(0.0D, 0.0D, 0.0D), 5, (age, pos) -> {
					return new Vec3(Double.NaN, 0.0D, 0.0D);
				});
		WorldSources.beginTickKey(invalidWorld);
		WorldSources.tickKey(invalidWorld);
		check(!WorldSources.activeKey(invalidWorld, nanId), "NaN step result destroys source");
		TestBinding invalidBinding = new TestBinding();
		int[] invalidCalls = new int[1];
		String bindWorld = "invalid-binding";
		long bindId = WorldSources.addBinding(bindWorld, invalidBinding, false, TYPE, new Vec3(0.0D, 0.0D, 0.0D),
				5, (age, pos) -> {
					invalidCalls[0]++;
					return pos;
				});
		invalidBinding.valid = false;
		WorldSources.beginTickKey(bindWorld);
		WorldSources.tickKey(bindWorld);
		check(invalidCalls[0] == 0 && !WorldSources.activeKey(bindWorld, bindId), "invalid binding removes before step");
		TestBinding throwingBinding = new TestBinding();
		String throwBindWorld = "throwing-binding";
		long throwBindId = WorldSources.addBinding(throwBindWorld, throwingBinding, false, TYPE,
				new Vec3(0.0D, 0.0D, 0.0D), 5, (age, pos) -> {
					return pos;
				});
		throwingBinding.throwValidity = true;
		WorldSources.beginTickKey(throwBindWorld);
		WorldSources.tickKey(throwBindWorld);
		check(!WorldSources.activeKey(throwBindWorld, throwBindId), "throwing binding removes source");
	}

	private static void testStepExceptionAndReentrancy() {
		WorldSources.clearAll();
		String errorWorld = "error";
		int[] goodCalls = new int[1];
		long badId = WorldSources.addBinding(errorWorld, new TestBinding(), false, TYPE, new Vec3(0.0D, 0.0D, 0.0D),
				5, (age, pos) -> {
					throw new IllegalStateException("step failure");
				});
		long goodId = WorldSources.addBinding(errorWorld, new TestBinding(), false, TYPE, new Vec3(2.0D, 0.0D, 0.0D),
				5, (age, pos) -> {
					goodCalls[0]++;
					return pos.add(0.0D, 1.0D, 0.0D);
				});
		WorldSources.beginTickKey(errorWorld);
		check(WorldSources.tickKey(errorWorld), "throwing step does not escape tick");
		check(!WorldSources.activeKey(errorWorld, badId), "throwing source is removed");
		check(WorldSources.activeKey(errorWorld, goodId) && goodCalls[0] == 1, "following source still advances");
		WorldSources.clearAll();
		String selfWorld = "self-remove";
		long[] selfId = new long[1];
		int[] selfCalls = new int[1];
		long self = WorldSources.addBinding(selfWorld, new TestBinding(), false, TYPE, new Vec3(5.0D, 0.0D, 0.0D),
				10, (age, pos) -> {
					selfCalls[0]++;
					check(WorldSources.removeKey(selfWorld, selfId[0]), "callback removes itself");
					return pos.add(0.0D, 1.0D, 0.0D);
				});
		selfId[0] = self;
		int[] otherCalls = new int[1];
		long other = WorldSources.addBinding(selfWorld, new TestBinding(), false, TYPE, new Vec3(6.0D, 0.0D, 0.0D),
				10, (age, pos) -> {
					otherCalls[0]++;
					return pos.add(0.0D, 1.0D, 0.0D);
				});
		WorldSources.beginTickKey(selfWorld);
		WorldSources.tickKey(selfWorld);
		check(selfCalls[0] == 1 && !WorldSources.activeKey(selfWorld, self), "self removal is not resurrected");
		check(WorldSources.activeKey(selfWorld, other) && otherCalls[0] == 1, "other source survives self removal");
		WorldSources.clearAll();
		String addWorld = "add-during-step";
		int[] newCalls = new int[1];
		long[] newId = new long[1];
		int[] existingCalls = new int[1];
		boolean[] added = new boolean[1];
		long trigger = WorldSources.addBinding(addWorld, new TestBinding(), false, TYPE, new Vec3(0.0D, 0.0D, 0.0D),
				10, (age, pos) -> {
					if (!added[0]) {
						added[0] = true;
						newId[0] = WorldSources.addBinding(addWorld, new TestBinding(), false, TYPE,
								new Vec3(9.0D, 0.0D, 0.0D), 5, (innerAge, innerPos) -> {
									newCalls[0]++;
									return innerPos;
								});
					}
					return pos.add(1.0D, 0.0D, 0.0D);
				});
		WorldSources.beginTickKey(addWorld);
		long existing = WorldSources.addBinding(addWorld, new TestBinding(), false, TYPE, new Vec3(3.0D, 0.0D, 0.0D),
				10, (age, pos) -> {
					existingCalls[0]++;
					return pos;
				});
		WorldSources.tickKey(addWorld);
		check(WorldSources.activeKey(addWorld, newId[0]) && newCalls[0] == 0, "new source waits current tick");
		check(WorldSources.activeKey(addWorld, trigger) && WorldSources.snapshotKey(addWorld, trigger).getAge() == 1,
				"adding trigger source advanced");
		check(WorldSources.activeKey(addWorld, existing) && existingCalls[0] == 0
				&& WorldSources.snapshotKey(addWorld, existing).getAge() == 0, "source added after start waits");
		WorldSources.beginTickKey(addWorld);
		WorldSources.tickKey(addWorld);
		check(newCalls[0] == 1 && WorldSources.snapshotKey(addWorld, newId[0]).getAge() == 1,
				"added source advances on next tick");
		check(existingCalls[0] == 1 && WorldSources.snapshotKey(addWorld, existing).getAge() == 1,
				"source added after start advances next tick");
		check(WorldSources.snapshotKey(addWorld, trigger).getAge() == 2, "trigger source advanced twice");
		WorldSources.clearAll();
		String clearWorld = "clear-during-step";
		int[] laterCalls = new int[1];
		long firstId = WorldSources.addBinding(clearWorld, new TestBinding(), false, TYPE, new Vec3(0.0D, 0.0D, 0.0D),
				10, (age, pos) -> {
					WorldSources.clearKey(clearWorld);
					return pos;
				});
		WorldSources.addBinding(clearWorld, new TestBinding(), false, TYPE, new Vec3(1.0D, 0.0D, 0.0D), 10,
				(age, pos) -> {
					laterCalls[0]++;
					return pos;
				});
		WorldSources.beginTickKey(clearWorld);
		WorldSources.tickKey(clearWorld);
		check(laterCalls[0] == 0 && !WorldSources.activeKey(clearWorld, firstId), "clear aborts remaining entries");
		check(WorldSources.countKey(clearWorld) == 0, "cleared world bucket is empty");
		WorldSources.clearAll();
		String nestedWorld = "nested-tick";
		int[] stepCalls = new int[1];
		boolean[] nestedResult = new boolean[] { true };
		long nestedId = WorldSources.addBinding(nestedWorld, new TestBinding(), false, TYPE,
				new Vec3(0.0D, 0.0D, 0.0D), 5, (age, pos) -> {
					stepCalls[0]++;
					nestedResult[0] = WorldSources.tickKey(nestedWorld);
					return pos.add(0.0D, 1.0D, 0.0D);
				});
		WorldSources.beginTickKey(nestedWorld);
		check(WorldSources.tickKey(nestedWorld), "outer tick ran");
		check(!nestedResult[0], "reentrant tick is skipped");
		check(stepCalls[0] == 1 && WorldSources.snapshotKey(nestedWorld, nestedId).getAge() == 1,
				"nested tick does not double advance");
	}

	private static void testLimitsAndIsolation() {
		WorldSources.clearAll();
		String worldA = "dimension-a";
		String worldB = "dimension-b";
		int[] callsA = new int[1];
		int[] callsB = new int[1];
		long idA = WorldSources.addBinding(worldA, new TestBinding(), false, TYPE, new Vec3(0.0D, 0.0D, 0.0D), 5,
				(age, pos) -> {
					callsA[0]++;
					return pos;
				});
		long idB = WorldSources.addBinding(worldB, new TestBinding(), false, TYPE, new Vec3(0.0D, 0.0D, 0.0D), 5,
				(age, pos) -> {
					callsB[0]++;
					return pos;
				});
		check(idA > 0L && idB > 0L && idA != idB, "ids are unique across worlds");
		WorldSources.beginTickKey(worldA);
		WorldSources.tickKey(worldA);
		check(callsA[0] == 1 && callsB[0] == 0, "world buckets advance independently");
		check(WorldSources.activeKey(worldA, idA) && WorldSources.activeKey(worldB, idB), "both buckets keep entries");
		check(WorldSources.snapshotKey(worldB, idA) == null, "ids do not cross worlds");
		WorldSources.removeKey(worldA, idA);
		check(!WorldSources.activeKey(worldA, idA) && WorldSources.activeKey(worldB, idB), "remove is per world");
		WorldSources.clearAll();
		String limitWorld = "limit-level";
		TestBinding limitBinding = new TestBinding();
		WorldSources.Step noop = (age, pos) -> {
			return pos;
		};
		for (int index = 0; index < WorldSources.MAX_SOURCES_PER_LEVEL; index++) {
			long id = WorldSources.addBinding(limitWorld, limitBinding, false, TYPE, new Vec3(0.0D, 0.0D, 0.0D), 100, noop);
			if (id <= 0L) {
				check(false, "level capacity rejects early at " + index);
			}
		}
		check(WorldSources.countKey(limitWorld) == WorldSources.MAX_SOURCES_PER_LEVEL, "level capacity filled");
		check(WorldSources.addBinding(limitWorld, limitBinding, false, TYPE, new Vec3(0.0D, 0.0D, 0.0D), 100, noop) == 0L,
				"level capacity rejects overflow");
		long otherWorld = WorldSources.addBinding("limit-other", limitBinding, false, TYPE,
				new Vec3(0.0D, 0.0D, 0.0D), 100, noop);
		check(otherWorld > 0L, "other level still accepts");
		WorldSources.clearAll();
		for (int worldIndex = 0; worldIndex < 4; worldIndex++) {
			String key = "global-" + worldIndex;
			for (int index = 0; index < WorldSources.MAX_SOURCES_PER_LEVEL; index++) {
				long id = WorldSources.addBinding(key, limitBinding, false, TYPE, new Vec3(0.0D, 0.0D, 0.0D), 100, noop);
				if (id <= 0L) {
					check(false, "global capacity rejects early");
				}
			}
		}
		check(WorldSources.addBinding("global-overflow", limitBinding, false, TYPE, new Vec3(0.0D, 0.0D, 0.0D), 100,
				noop) == 0L, "total capacity rejects overflow");
		long firstGlobal = WorldSources.snapshotsKey("global-0").get(0).getId();
		check(WorldSources.removeKey("global-0", firstGlobal), "remove frees global slot");
		check(WorldSources.addBinding("global-overflow", limitBinding, false, TYPE, new Vec3(0.0D, 0.0D, 0.0D), 100,
				noop) > 0L, "global slot reusable after remove");
		WorldSources.clearAll();
		check(WorldSources.countKey("global-0") == 0 && WorldSources.countKey("global-3") == 0, "clearAll empties buckets");
	}

	private static void testCleanupAndClear() {
		WorldSources.clearAll();
		UUID actor = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
		UUID owner = UUID.fromString("00000000-0000-0000-0000-0000000000b2");
		UUID unrelated = UUID.fromString("00000000-0000-0000-0000-0000000000c3");
		TestBinding actorBinding = new TestBinding();
		actorBinding.actorId = actor;
		TestBinding ownerBinding = new TestBinding();
		ownerBinding.actorId = UUID.fromString("00000000-0000-0000-0000-0000000000d4");
		ownerBinding.ownerId = owner;
		TestBinding otherBinding = new TestBinding();
		otherBinding.actorId = unrelated;
		WorldSources.Step noop = (age, pos) -> {
			return pos;
		};
		long actorId = WorldSources.addBinding("cleanup-a", actorBinding, false, TYPE, new Vec3(0.0D, 0.0D, 0.0D), 10,
				noop);
		long ownerId = WorldSources.addBinding("cleanup-b", ownerBinding, false, TYPE, new Vec3(0.0D, 0.0D, 0.0D), 10,
				noop);
		long otherId = WorldSources.addBinding("cleanup-b", otherBinding, false, TYPE, new Vec3(0.0D, 0.0D, 0.0D), 10,
				noop);
		WorldSources.cleanupById(actor);
		check(!WorldSources.activeKey("cleanup-a", actorId), "actor cleanup removes source");
		check(WorldSources.activeKey("cleanup-b", ownerId) && WorldSources.activeKey("cleanup-b", otherId),
				"actor cleanup leaves unrelated sources");
		WorldSources.cleanupById(owner);
		check(!WorldSources.activeKey("cleanup-b", ownerId), "owner cleanup removes source");
		check(WorldSources.activeKey("cleanup-b", otherId), "owner cleanup leaves unrelated source");
		check(WorldSources.countKey("cleanup-a") == 0, "empty cleanup bucket removed");
		long beforeClear = otherId;
		WorldSources.clearAll();
		check(!WorldSources.activeKey("cleanup-b", otherId), "clearAll removes remaining sources");
		long afterClear = WorldSources.addBinding("cleanup-b", otherBinding, false, TYPE, new Vec3(0.0D, 0.0D, 0.0D), 10,
				noop);
		check(afterClear > beforeClear, "ids stay unique after clearAll");
		WorldSources.clearKey("cleanup-b");
		check(WorldSources.countKey("cleanup-b") == 0, "clearKey empties one world");
	}

	private static void testSnapshotValidation() {
		UUID owner = UUID.fromString("00000000-0000-0000-0000-0000000000ee");
		UUID actor = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
		WorldSourceSnapshot valid = new WorldSourceSnapshot(3L, TYPE, new Vec3(1.0D, 2.0D, 3.0D), 1, 4, true, 8,
				actor, owner);
		check(valid.getId() == 3L && valid.getAge() == 1 && valid.getLifetime() == 4, "valid snapshot fields");
		check(valid.isProjectile() && valid.getActorEntityId() == 8 && actor.equals(valid.getActorId())
				&& owner.equals(valid.getOwnerId()), "valid snapshot metadata");
		rejectSnapshot(0L, TYPE, new Vec3(0.0D, 0.0D, 0.0D), 0, 1, 1, "snapshot rejects zero id");
		rejectSnapshot(1L, null, new Vec3(0.0D, 0.0D, 0.0D), 0, 1, 1, "snapshot rejects null type");
		rejectSnapshot(1L, TYPE, null, 0, 1, 1, "snapshot rejects null position");
		rejectSnapshot(1L, TYPE, new Vec3(Double.POSITIVE_INFINITY, 0.0D, 0.0D), 0, 1, 1, "snapshot rejects infinite");
		rejectSnapshot(1L, TYPE, new Vec3(30000001.0D, 0.0D, 0.0D), 0, 1, 1, "snapshot rejects huge coordinate");
		rejectSnapshot(1L, TYPE, new Vec3(0.0D, 0.0D, 0.0D), 0, 0, 1, "snapshot rejects zero lifetime");
		rejectSnapshot(1L, TYPE, new Vec3(0.0D, 0.0D, 0.0D), -1, 1, 1, "snapshot rejects negative age");
		rejectSnapshot(1L, TYPE, new Vec3(0.0D, 0.0D, 0.0D), 1, 1, 1, "snapshot rejects age equal lifetime");
		rejectSnapshot(1L, TYPE, new Vec3(0.0D, 0.0D, 0.0D), 0, 1, 0, "snapshot rejects zero actor id");
		boolean nullActorRejected = false;
		try {
			new WorldSourceSnapshot(1L, TYPE, new Vec3(0.0D, 0.0D, 0.0D), 0, 1, false, 1, null, null);
		} catch (IllegalArgumentException expected) {
			nullActorRejected = true;
		}
		check(nullActorRejected, "snapshot rejects null actor uuid");
	}

	private static void rejectSnapshot(long id, ResourceLocation type, Vec3 position, int age, int lifetime,
			int actorEntityId, String message) {
		boolean thrown = false;
		try {
			new WorldSourceSnapshot(id, type, position, age, lifetime, false, actorEntityId, UUID.randomUUID(), null);
		} catch (IllegalArgumentException expected) {
			thrown = true;
		}
		check(thrown, message);
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}

	static class TestBinding implements WorldSources.Binding {
		boolean valid = true;
		boolean throwValidity;
		int actorEntityId = 5;
		UUID actorId = UUID.fromString("00000000-0000-0000-0000-000000000005");
		UUID ownerId;

		// 返回测试设定的来源有效性
		@Override
		public boolean isValid(Object worldKey) {
			if (throwValidity) {
				throw new IllegalStateException("binding failure");
			}
			return valid;
		}

		@Override
		public int actorEntityId() {
			return actorEntityId;
		}

		@Override
		public UUID actorId() {
			return actorId;
		}

		@Override
		public UUID ownerId() {
			return ownerId;
		}
	}
}