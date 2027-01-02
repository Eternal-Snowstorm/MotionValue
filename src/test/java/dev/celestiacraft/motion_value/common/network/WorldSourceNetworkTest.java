package dev.celestiacraft.motion_value.common.network;

import dev.celestiacraft.motion_value.client.WorldSourceClient;
import dev.celestiacraft.motion_value.common.attack.WorldSourceSnapshot;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public class WorldSourceNetworkTest {
	private static final ResourceLocation TYPE = ResourceLocation.fromNamespaceAndPath("motion_value", "projectile");
	private static final UUID ACTOR = UUID.fromString("00000000-0000-0000-0000-0000000000bb");
	private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
	private static int checks;

	public static void main(String[] args) {
		testCodecRoundTrip();
		testSplitUpdate();
		testMalformedPackets();
		testClientMirror();
		System.out.println("World source network checks passed: " + checks);
	}

	private static void testCodecRoundTrip() {
		List<Long> removals = List.of(3L, 9L);
		List<WorldSourceSnapshot> snapshots = List.of(
				snapshot(5L, true, OWNER, 1.5D, 2, 10),
				snapshot(6L, false, null, -4.0D, 0, 1),
				snapshot(11L, true, null, 12550821.25D, 9, 10));
		FriendlyByteBuf buffer = newBuffer();
		WorldSourceNetwork.writeUpdate(buffer, removals, snapshots);
		WorldSourceNetwork.UpdateMessage message = WorldSourceNetwork.readUpdate(buffer);
		check(message.getRemovals().equals(removals), "removals round trip");
		check(message.getSnapshots().size() == snapshots.size(), "snapshot count round trip");
		for (int index = 0; index < snapshots.size(); index++) {
			checkSnapshot(snapshots.get(index), message.getSnapshots().get(index), "round trip " + index);
		}
		check(!buffer.isReadable(), "update consumes full buffer");
		FriendlyByteBuf empty = newBuffer();
		WorldSourceNetwork.writeUpdate(empty, List.of(), List.of());
		WorldSourceNetwork.UpdateMessage emptyMessage = WorldSourceNetwork.readUpdate(empty);
		check(emptyMessage.getRemovals().isEmpty() && emptyMessage.getSnapshots().isEmpty(), "empty update round trip");
		FriendlyByteBuf single = newBuffer();
		WorldSourceSnapshot bare = snapshot(17L, false, null, 0.0D, 0, 2);
		WorldSourceNetwork.writeSnapshot(single, bare);
		checkSnapshot(bare, WorldSourceNetwork.readSnapshot(single), "single snapshot round trip");
		FriendlyByteBuf rawValid = rawSnapshotPacket(1L, 2.5D, 2, 5, 5, 1, 1);
		WorldSourceNetwork.UpdateMessage rawMessage = WorldSourceNetwork.readUpdate(rawValid);
		check(rawMessage.getSnapshots().size() == 1, "raw valid packet decodes");
		checkSnapshot(new WorldSourceSnapshot(1L, TYPE, new Vec3(2.5D, 0.0D, 0.0D), 2, 5, true, 5, ACTOR,
				OWNER), rawMessage.getSnapshots().get(0), "raw valid control");
	}

	private static void testSplitUpdate() {
		List<Long> removals = new ArrayList<>();
		for (long id = 1L; id <= 300L; id++) {
			removals.add(Long.valueOf(id));
		}
		List<WorldSourceSnapshot> snapshots = new ArrayList<>();
		for (long id = 1000L; id < 1150L; id++) {
			snapshots.add(snapshot(id, true, OWNER, (double) id, 0, 20));
		}
		List<WorldSourceNetwork.UpdateMessage> batches = WorldSourceNetwork.splitUpdate(removals, snapshots);
		check(batches.size() == 3, "split uses minimal batches");
		List<Long> collectedRemovals = new ArrayList<>();
		List<Long> collectedSnapshots = new ArrayList<>();
		for (WorldSourceNetwork.UpdateMessage batch : batches) {
			check(batch.getRemovals().size() <= WorldSourceNetwork.MAX_REMOVALS_PER_PACKET, "removal batch bounded");
			check(batch.getSnapshots().size() <= WorldSourceNetwork.MAX_SNAPSHOTS_PER_PACKET, "snapshot batch bounded");
			check(!(batch.getRemovals().isEmpty() && batch.getSnapshots().isEmpty()), "batch is not empty");
			collectedRemovals.addAll(batch.getRemovals());
			for (WorldSourceSnapshot snapshot : batch.getSnapshots()) {
				collectedSnapshots.add(Long.valueOf(snapshot.getId()));
			}
		}
		check(collectedRemovals.equals(removals), "split preserves removal order");
		List<Long> expectedSnapshotIds = new ArrayList<>();
		for (WorldSourceSnapshot snapshot : snapshots) {
			expectedSnapshotIds.add(Long.valueOf(snapshot.getId()));
		}
		check(collectedSnapshots.equals(expectedSnapshotIds), "split preserves snapshot order");
		check(WorldSourceNetwork.splitUpdate(List.of(), List.of()).isEmpty(), "empty update has no batches");
		List<Long> longRemovals = new ArrayList<>();
		for (long id = 1L; id <= 200L; id++) {
			longRemovals.add(Long.valueOf(id));
		}
		check(WorldSourceNetwork.splitUpdate(longRemovals, List.of()).size() == 2, "removal-only split count");
		List<WorldSourceSnapshot> manySnapshots = new ArrayList<>();
		for (long id = 1L; id <= 65L; id++) {
			manySnapshots.add(snapshot(id, false, null, 0.0D, 0, 5));
		}
		check(WorldSourceNetwork.splitUpdate(List.of(), manySnapshots).size() == 2, "snapshot-only split count");
	}

	private static void testMalformedPackets() {
		FriendlyByteBuf oversizedRemovals = newBuffer();
		oversizedRemovals.writeVarInt(WorldSourceNetwork.MAX_REMOVALS_PER_PACKET + 1);
		expectIllegalArgument("rejects oversized removal count", () -> {
			WorldSourceNetwork.readUpdate(oversizedRemovals);
		});
		FriendlyByteBuf negativeRemovals = newBuffer();
		negativeRemovals.writeVarInt(-1);
		expectIllegalArgument("rejects negative removal count", () -> {
			WorldSourceNetwork.readUpdate(negativeRemovals);
		});
		FriendlyByteBuf zeroRemoval = newBuffer();
		zeroRemoval.writeVarInt(1);
		zeroRemoval.writeLong(0L);
		expectIllegalArgument("rejects zero removal id", () -> {
			WorldSourceNetwork.readUpdate(zeroRemoval);
		});
		FriendlyByteBuf negativeRemoval = newBuffer();
		negativeRemoval.writeVarInt(1);
		negativeRemoval.writeLong(-7L);
		expectIllegalArgument("rejects negative removal id", () -> {
			WorldSourceNetwork.readUpdate(negativeRemoval);
		});
		FriendlyByteBuf oversizedSnapshots = newBuffer();
		oversizedSnapshots.writeVarInt(0);
		oversizedSnapshots.writeVarInt(WorldSourceNetwork.MAX_SNAPSHOTS_PER_PACKET + 1);
		expectIllegalArgument("rejects oversized snapshot count", () -> {
			WorldSourceNetwork.readUpdate(oversizedSnapshots);
		});
		FriendlyByteBuf negativeSnapshots = newBuffer();
		negativeSnapshots.writeVarInt(0);
		negativeSnapshots.writeVarInt(-1);
		expectIllegalArgument("rejects negative snapshot count", () -> {
			WorldSourceNetwork.readUpdate(negativeSnapshots);
		});
		expectIllegalArgument("rejects null update buffer", () -> {
			WorldSourceNetwork.readUpdate(null);
		});
		FriendlyByteBuf zeroId = rawSnapshotPacket(0L, 0.0D, 0, 5, 5, 1, 0);
		expectIllegalArgument("rejects zero snapshot id", () -> {
			WorldSourceNetwork.readUpdate(zeroId);
		});
		FriendlyByteBuf zeroLifetime = rawSnapshotPacket(1L, 0.0D, 0, 0, 5, 1, 0);
		expectIllegalArgument("rejects zero snapshot lifetime", () -> {
			WorldSourceNetwork.readUpdate(zeroLifetime);
		});
		FriendlyByteBuf badAge = rawSnapshotPacket(1L, 0.0D, 5, 5, 5, 1, 0);
		expectIllegalArgument("rejects age equal to lifetime", () -> {
			WorldSourceNetwork.readUpdate(badAge);
		});
		FriendlyByteBuf nanPosition = rawSnapshotPacket(1L, Double.NaN, 0, 5, 5, 1, 0);
		expectIllegalArgument("rejects NaN snapshot position", () -> {
			WorldSourceNetwork.readUpdate(nanPosition);
		});
		FriendlyByteBuf hugePosition = rawSnapshotPacket(1L, 30000001.0D, 0, 5, 5, 1, 0);
		expectIllegalArgument("rejects oversized snapshot position", () -> {
			WorldSourceNetwork.readUpdate(hugePosition);
		});
		FriendlyByteBuf zeroActor = rawSnapshotPacket(1L, 0.0D, 0, 5, 0, 1, 0);
		expectIllegalArgument("rejects zero actor entity id", () -> {
			WorldSourceNetwork.readUpdate(zeroActor);
		});
		FriendlyByteBuf badProjectileFlag = rawSnapshotPacket(1L, 0.0D, 0, 5, 5, 2, 0);
		expectIllegalArgument("rejects non-boolean projectile byte", () -> {
			WorldSourceNetwork.readUpdate(badProjectileFlag);
		});
		FriendlyByteBuf badOwnerFlag = rawSnapshotPacket(1L, 0.0D, 0, 5, 5, 1, 2);
		expectIllegalArgument("rejects non-boolean owner byte", () -> {
			WorldSourceNetwork.readUpdate(badOwnerFlag);
		});
		FriendlyByteBuf truncatedOwner = rawOwnerTruncatedPacket();
		expectRuntime("rejects truncated owner uuid", () -> {
			WorldSourceNetwork.readUpdate(truncatedOwner);
		});
		FriendlyByteBuf truncatedRemoval = newBuffer();
		truncatedRemoval.writeVarInt(1);
		expectRuntime("rejects truncated removal id", () -> {
			WorldSourceNetwork.readUpdate(truncatedRemoval);
		});
		FriendlyByteBuf truncatedCount = newBuffer();
		expectRuntime("rejects empty buffer", () -> {
			WorldSourceNetwork.readUpdate(truncatedCount);
		});
		List<Long> tooManyRemovals = new ArrayList<>();
		for (long id = 1L; id <= WorldSourceNetwork.MAX_REMOVALS_PER_PACKET + 1; id++) {
			tooManyRemovals.add(Long.valueOf(id));
		}
		expectIllegalArgument("encoder rejects oversized removals", () -> {
			WorldSourceNetwork.writeUpdate(newBuffer(), tooManyRemovals, List.of());
		});
		List<WorldSourceSnapshot> tooManySnapshots = new ArrayList<>();
		for (long id = 1L; id <= WorldSourceNetwork.MAX_SNAPSHOTS_PER_PACKET + 1; id++) {
			tooManySnapshots.add(snapshot(id, false, null, 0.0D, 0, 5));
		}
		expectIllegalArgument("encoder rejects oversized snapshots", () -> {
			WorldSourceNetwork.writeUpdate(newBuffer(), List.of(), tooManySnapshots);
		});
		expectIllegalArgument("encoder rejects null lists", () -> {
			WorldSourceNetwork.writeUpdate(newBuffer(), null, List.of());
		});
		List<Long> invalidRemoval = Arrays.asList(Long.valueOf(0L));
		expectIllegalArgument("encoder rejects invalid removal id", () -> {
			WorldSourceNetwork.writeUpdate(newBuffer(), invalidRemoval, List.of());
		});
		List<WorldSourceSnapshot> nullSnapshot = Arrays.asList((WorldSourceSnapshot) null);
		expectIllegalArgument("encoder rejects null snapshot", () -> {
			WorldSourceNetwork.writeUpdate(newBuffer(), List.of(), nullSnapshot);
		});
	}

	private static void testClientMirror() {
		WorldSourceClient.clear();
		check(WorldSourceClient.size() == 0 && WorldSourceClient.getSources().isEmpty(), "client starts empty");
		WorldSourceSnapshot first = snapshot(9L, true, OWNER, 1.5D, 2, 10);
		WorldSourceSnapshot second = snapshot(3L, false, null, -2.0D, 0, 5);
		WorldSourceClient.applyUpdate(List.of(), List.of(first, second));
		check(WorldSourceClient.size() == 2, "client accepts snapshots");
		List<WorldSourceSnapshot> sorted = WorldSourceClient.getSources();
		check(sorted.size() == 2 && sorted.get(0).getId() == 3L && sorted.get(1).getId() == 9L,
				"client sorts sources by id");
		checkSnapshot(second, WorldSourceClient.getSource(3L), "client stores full snapshot");
		check(WorldSourceClient.getSource(0L) == null && WorldSourceClient.getSource(-1L) == null,
				"client rejects invalid lookup ids");
		WorldSourceSnapshot changed = snapshot(3L, false, null, 8.0D, 1, 5);
		WorldSourceClient.applyUpdate(List.of(9L), List.of(changed));
		check(WorldSourceClient.size() == 1 && WorldSourceClient.getSource(9L) == null, "client removes ids");
		checkSnapshot(changed, WorldSourceClient.getSource(3L), "client replaces changed snapshot");
		WorldSourceClient.applyUpdate(List.of(3L), List.of());
		check(WorldSourceClient.size() == 0 && WorldSourceClient.getSources().isEmpty(), "client removes last source");
		WorldSourceClient.applyUpdate(List.of(), List.of(first));
		check(WorldSourceClient.size() == 1, "client re-adds source");
		WorldSourceClient.applyUpdate(List.of(0L), List.of(second));
		check(WorldSourceClient.size() == 1 && WorldSourceClient.getSource(3L) == null,
				"client rejects invalid removal without partial apply");
		WorldSourceClient.applyUpdate(List.of(-4L), List.of(second));
		check(WorldSourceClient.size() == 1 && WorldSourceClient.getSource(3L) == null,
				"client rejects negative removal");
		WorldSourceClient.applyUpdate(null, List.of(second));
		check(WorldSourceClient.size() == 1 && WorldSourceClient.getSource(3L) == null,
				"client rejects null removal list");
		WorldSourceClient.applyUpdate(List.of(9L), null);
		check(WorldSourceClient.size() == 1 && WorldSourceClient.getSource(9L) != null,
				"client rejects null snapshot list");
		WorldSourceClient.applyUpdate(List.of(9L), Arrays.asList(second, null));
		check(WorldSourceClient.size() == 1 && WorldSourceClient.getSource(9L) != null
				&& WorldSourceClient.getSource(3L) == null, "client rejects null snapshot element");
		WorldSourceClient.clear();
		check(WorldSourceClient.size() == 0 && WorldSourceClient.getSources().isEmpty(), "client clear works");
		List<WorldSourceSnapshot> many = new ArrayList<>();
		for (long id = 1L; id <= WorldSourceClient.MAX_SOURCES; id++) {
			many.add(snapshot(id, false, null, 0.0D, 0, 5));
		}
		WorldSourceClient.applyUpdate(List.of(), many);
		check(WorldSourceClient.size() == WorldSourceClient.MAX_SOURCES, "client fills source limit");
		WorldSourceClient.applyUpdate(List.of(), List.of(snapshot(9999L, false, null, 0.0D, 0, 5)));
		check(WorldSourceClient.size() == WorldSourceClient.MAX_SOURCES && WorldSourceClient.getSource(9999L) == null,
				"client rejects update above source limit");
		WorldSourceClient.clear();
	}

	private static FriendlyByteBuf rawSnapshotPacket(long id, double x, int age, int lifetime, int actorEntityId,
			int projectileFlag, int ownerFlag) {
		FriendlyByteBuf buffer = newBuffer();
		buffer.writeLong(id);
		buffer.writeResourceLocation(TYPE);
		buffer.writeDouble(x);
		buffer.writeDouble(0.0D);
		buffer.writeDouble(0.0D);
		buffer.writeVarInt(age);
		buffer.writeVarInt(lifetime);
		buffer.writeByte(projectileFlag);
		buffer.writeVarInt(actorEntityId);
		buffer.writeUUID(ACTOR);
		buffer.writeByte(ownerFlag);
		if (ownerFlag == 1) {
			buffer.writeUUID(OWNER);
		}
		FriendlyByteBuf packet = newBuffer();
		packet.writeVarInt(0);
		packet.writeVarInt(1);
		packet.writeBytes(buffer);
		return packet;
	}

	private static FriendlyByteBuf rawOwnerTruncatedPacket() {
		FriendlyByteBuf inner = newBuffer();
		inner.writeLong(1L);
		inner.writeResourceLocation(TYPE);
		inner.writeDouble(0.0D);
		inner.writeDouble(0.0D);
		inner.writeDouble(0.0D);
		inner.writeVarInt(0);
		inner.writeVarInt(5);
		inner.writeByte(0);
		inner.writeVarInt(1);
		inner.writeUUID(ACTOR);
		inner.writeByte(1);
		FriendlyByteBuf packet = newBuffer();
		packet.writeVarInt(0);
		packet.writeVarInt(1);
		packet.writeBytes(inner);
		return packet;
	}

	private static WorldSourceSnapshot snapshot(long id, boolean projectile, UUID owner, double x, int age,
			int lifetime) {
		return new WorldSourceSnapshot(id, TYPE, new Vec3(x, 64.0D, -2.5D), age, lifetime, projectile, 7, ACTOR,
				owner);
	}

	private static FriendlyByteBuf newBuffer() {
		return new FriendlyByteBuf(Unpooled.buffer());
	}

	private static void checkSnapshot(WorldSourceSnapshot expected, WorldSourceSnapshot actual, String message) {
		check(actual != null, message + " exists");
		check(actual.getId() == expected.getId(), message + " id");
		check(expected.getType().equals(actual.getType()), message + " type");
		check(actual.getPosition().x == expected.getPosition().x && actual.getPosition().y == expected.getPosition().y
				&& actual.getPosition().z == expected.getPosition().z, message + " position");
		check(actual.getAge() == expected.getAge() && actual.getLifetime() == expected.getLifetime(), message + " age");
		check(actual.isProjectile() == expected.isProjectile(), message + " projectile");
		check(actual.getActorEntityId() == expected.getActorEntityId(), message + " actor entity id");
		check(Objects.equals(expected.getActorId(), actual.getActorId()), message + " actor uuid");
		check(Objects.equals(expected.getOwnerId(), actual.getOwnerId()), message + " owner");
	}

	private static void expectIllegalArgument(String message, Runnable action) {
		boolean thrown = false;
		try {
			action.run();
		} catch (IllegalArgumentException expected) {
			thrown = true;
		}
		check(thrown, message);
	}

	private static void expectRuntime(String message, Runnable action) {
		boolean thrown = false;
		try {
			action.run();
		} catch (RuntimeException expected) {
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
}