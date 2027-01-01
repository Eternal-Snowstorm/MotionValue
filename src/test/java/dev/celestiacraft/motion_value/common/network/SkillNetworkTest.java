package dev.celestiacraft.motion_value.common.network;

import dev.celestiacraft.motion_value.api.skill.SkillSnapshot;
import dev.celestiacraft.motion_value.client.SkillClient;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

public class SkillNetworkTest {
	private static int checks;

	public static void main(String[] args) {
		testRoundtrip();
		testEmpty();
		testInvalidSize();
		testInvalidEntry();
		testClientMirror();
		System.out.println("Skill network checks passed: " + checks);
	}

	private static void testRoundtrip() {
		ResourceLocation first = ResourceLocation.fromNamespaceAndPath("test_skill", "alpha");
		ResourceLocation second = ResourceLocation.fromNamespaceAndPath("test_skill", "beta");
		SkillSnapshot snapshot = new SkillSnapshot(List.of(
				new SkillSnapshot.Entry(first, 12, 2, 35, 8, 3, 40, 2),
				new SkillSnapshot.Entry(second, 4, 1, 0, 0, 0, 0, 0)));
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		SkillNetwork.writeSnapshot(buffer, snapshot);
		check(buffer.readableBytes() > 0, "encoded bytes");
		SkillSnapshot decoded = SkillNetwork.readSnapshot(buffer);
		check(decoded.getEntries().size() == 2 && buffer.readableBytes() == 0, "entry count and complete read");
		SkillSnapshot.Entry one = decoded.get(first);
		check(one != null && one.getSkillId().equals(first) && one.getPoints() == 12 && one.getLevel() == 2
				&& one.getCooldown() == 35 && one.getInternalCooldown() == 8 && one.getStacks() == 3
				&& one.getDuration() == 40 && one.getTemporaryModifiers() == 2, "first entry roundtrip");
		SkillSnapshot.Entry two = decoded.get(second);
		check(two != null && two.getPoints() == 4 && two.getLevel() == 1 && two.getCooldown() == 0
				&& two.getInternalCooldown() == 0 && two.getStacks() == 0 && two.getDuration() == 0
				&& two.getTemporaryModifiers() == 0, "second entry roundtrip");
	}

	private static void testEmpty() {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		SkillNetwork.writeSnapshot(buffer, SkillSnapshot.EMPTY);
		SkillSnapshot decoded = SkillNetwork.readSnapshot(buffer);
		check(decoded.isEmpty() && decoded.getEntries().isEmpty() && buffer.readableBytes() == 0,
				"empty snapshot roundtrip");
	}

	private static void testInvalidSize() {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		buffer.writeVarInt(-1);
		expect(IllegalArgumentException.class, () -> {
			SkillNetwork.readSnapshot(buffer);
		});
		FriendlyByteBuf huge = new FriendlyByteBuf(Unpooled.buffer());
		huge.writeVarInt(4097);
		expect(IllegalArgumentException.class, () -> {
			SkillNetwork.readSnapshot(huge);
		});
	}

	private static void testInvalidEntry() {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		buffer.writeVarInt(1);
		buffer.writeResourceLocation(ResourceLocation.fromNamespaceAndPath("test_skill", "bad"));
		buffer.writeVarInt(-2);
		buffer.writeVarInt(0);
		buffer.writeVarInt(0);
		buffer.writeVarInt(0);
		buffer.writeVarInt(0);
		buffer.writeVarInt(0);
		buffer.writeVarInt(0);
		expect(IllegalArgumentException.class, () -> {
			SkillNetwork.readSnapshot(buffer);
		});
	}

	private static void testClientMirror() {
		ResourceLocation skillId = ResourceLocation.fromNamespaceAndPath("test_skill", "mirror");
		SkillSnapshot.Entry entry = new SkillSnapshot.Entry(skillId, 9, 2, 15, 4, 1, 20, 1);
		SkillSnapshot snapshot = new SkillSnapshot(List.of(entry));
		SkillClient.accept(snapshot);
		check(SkillClient.getSnapshot() == snapshot && SkillClient.getEntry(skillId) == entry,
				"client mirror stores snapshot");
		check(SkillClient.getEntry(null) == null
				&& SkillClient.getEntry(ResourceLocation.fromNamespaceAndPath("test_skill", "missing")) == null,
				"client mirror missing entry");
		SkillClient.accept(null);
		check(SkillClient.getSnapshot() == SkillSnapshot.EMPTY, "null snapshot clears mirror");
		SkillClient.accept(snapshot);
		SkillClient.accept(SkillSnapshot.EMPTY);
		check(SkillClient.getSnapshot().isEmpty(), "empty snapshot clears mirror");
	}

	private static void expect(Class<? extends Throwable> type, Runnable action) {
		try {
			action.run();
		} catch (Throwable error) {
			if (type.isInstance(error)) {
				checks++;
				return;
			}
			throw new AssertionError("Expected " + type.getSimpleName() + " but got " + error, error);
		}
		throw new AssertionError("Expected " + type.getSimpleName());
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
		checks++;
	}
}