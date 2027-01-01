package dev.celestiacraft.motion_value.common.network;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.skill.SkillSnapshot;
import dev.celestiacraft.motion_value.client.SkillClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class SkillNetwork {
	private static final String VERSION = "1";
	private static final int MAX_ENTRIES = 4096;
	private static SimpleChannel channel;
	private static boolean registered;

	private SkillNetwork() {
	}

	// 注册技能只读快照通道
	public static synchronized void register() {
		if (registered) {
			return;
		}
		registered = true;
		SimpleChannel simple = channel();
		simple.messageBuilder(SnapshotMessage.class, 0, NetworkDirection.PLAY_TO_CLIENT)
				.encoder((message, buffer) -> {
					writeSnapshot(buffer, message.snapshot);
				}).decoder((buffer) -> {
					return new SnapshotMessage(readSnapshot(buffer));
				}).consumerMainThread((message, context) -> {
					SkillClient.accept(message.snapshot);
				}).add();
	}

	// 向持有者发送私有技能快照
	public static void snapshot(ServerPlayer player, SkillSnapshot snapshot) {
		if (!registered) {
			return;
		}
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(snapshot, "snapshot");
		channel().send(PacketDistributor.PLAYER.with(() -> {
			return player;
		}), new SnapshotMessage(snapshot));
	}

	// 惰性创建技能网络通道
	private static synchronized SimpleChannel channel() {
		if (channel == null) {
			channel = NetworkRegistry.newSimpleChannel(MotionValue.loadResource("skill"), () -> {
				return VERSION;
			}, VERSION::equals, VERSION::equals);
		}
		return channel;
	}

	// 编码技能快照的全部条目
	static void writeSnapshot(FriendlyByteBuf buffer, SkillSnapshot snapshot) {
		List<SkillSnapshot.Entry> entries = snapshot.getEntries();
		buffer.writeVarInt(entries.size());
		for (SkillSnapshot.Entry entry : entries) {
			buffer.writeResourceLocation(entry.getSkillId());
			buffer.writeVarInt(entry.getPoints());
			buffer.writeVarInt(entry.getLevel());
			buffer.writeVarInt(entry.getCooldown());
			buffer.writeVarInt(entry.getInternalCooldown());
			buffer.writeVarInt(entry.getStacks());
			buffer.writeVarInt(entry.getDuration());
			buffer.writeVarInt(entry.getTemporaryModifiers());
		}
	}

	// 解码技能快照并校验条目数量
	static SkillSnapshot readSnapshot(FriendlyByteBuf buffer) {
		int size = buffer.readVarInt();
		if (size < 0 || size > MAX_ENTRIES) {
			throw new IllegalArgumentException("Invalid skill snapshot size: " + size);
		}
		List<SkillSnapshot.Entry> entries = new ArrayList<>(size);
		for (int index = 0; index < size; index++) {
			ResourceLocation skillId = buffer.readResourceLocation();
			int points = buffer.readVarInt();
			int level = buffer.readVarInt();
			int cooldown = buffer.readVarInt();
			int internalCooldown = buffer.readVarInt();
			int stacks = buffer.readVarInt();
			int duration = buffer.readVarInt();
			int temporary = buffer.readVarInt();
			entries.add(new SkillSnapshot.Entry(skillId, points, level, cooldown, internalCooldown,
					stacks, duration, temporary));
		}
		return new SkillSnapshot(entries);
	}

	private static class SnapshotMessage {
		private final SkillSnapshot snapshot;

		// 承载只读技能快照
		private SnapshotMessage(SkillSnapshot snapshot) {
			this.snapshot = snapshot;
		}
	}
}