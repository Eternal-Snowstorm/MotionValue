package dev.celestiacraft.motion_value.common.network;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.client.WorldSourceClient;
import dev.celestiacraft.motion_value.common.attack.WorldSourceSnapshot;
import lombok.Getter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public class WorldSourceNetwork {
	private static final String VERSION = "1";
	static final int MAX_REMOVALS_PER_PACKET = 128;
	static final int MAX_SNAPSHOTS_PER_PACKET = 64;
	private static final int UPDATE_MESSAGE_ID = 0;
	private static final int CLEAR_MESSAGE_ID = 1;
	private static SimpleChannel channel;
	private static boolean registered;

	private WorldSourceNetwork() {
	}

	// 注册世界来源只读快照通道
	public static synchronized void register() {
		if (registered) {
			return;
		}
		registered = true;
		SimpleChannel simple = channel();
		simple.messageBuilder(UpdateMessage.class, UPDATE_MESSAGE_ID, NetworkDirection.PLAY_TO_CLIENT)
				.encoder((message, buffer) -> {
					writeUpdate(buffer, message.removals, message.snapshots);
				}).decoder((buffer) -> {
					return readUpdate(buffer);
				}).consumerMainThread((message, context) -> {
					WorldSourceClient.applyUpdate(message.removals, message.snapshots);
				}).add();
		simple.messageBuilder(ClearMessage.class, CLEAR_MESSAGE_ID, NetworkDirection.PLAY_TO_CLIENT)
				.encoder((message, buffer) -> {
				}).decoder((buffer) -> {
					return new ClearMessage();
				}).consumerMainThread((message, context) -> {
					WorldSourceClient.clear();
				}).add();
	}

	// 向指定玩家发送分片的来源增量快照
	public static void sendUpdate(ServerPlayer player, List<Long> removedIds,
			List<WorldSourceSnapshot> snapshots) {
		if (!registered) {
			return;
		}
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(removedIds, "removedIds");
		Objects.requireNonNull(snapshots, "snapshots");
		List<UpdateMessage> messages = splitUpdate(removedIds, snapshots);
		SimpleChannel simple = channel();
		for (UpdateMessage message : messages) {
			simple.send(PacketDistributor.PLAYER.with(() -> {
				return player;
			}), message);
		}
	}

	// 通知玩家清空本地来源镜像
	public static void sendClear(ServerPlayer player) {
		if (!registered) {
			return;
		}
		Objects.requireNonNull(player, "player");
		channel().send(PacketDistributor.PLAYER.with(() -> {
			return player;
		}), new ClearMessage());
	}

	// 将增量列表拆成不超过上限的批次
	static List<UpdateMessage> splitUpdate(List<Long> removedIds, List<WorldSourceSnapshot> snapshots) {
		List<UpdateMessage> messages = new ArrayList<>();
		int removalIndex = 0;
		int snapshotIndex = 0;
		while (removalIndex < removedIds.size() || snapshotIndex < snapshots.size()) {
			int removalEnd = Math.min(removedIds.size(), removalIndex + MAX_REMOVALS_PER_PACKET);
			List<Long> removalChunk = new ArrayList<>(removedIds.subList(removalIndex, removalEnd));
			int snapshotEnd = Math.min(snapshots.size(), snapshotIndex + MAX_SNAPSHOTS_PER_PACKET);
			List<WorldSourceSnapshot> snapshotChunk = new ArrayList<>(snapshots.subList(snapshotIndex, snapshotEnd));
			messages.add(new UpdateMessage(removalChunk, snapshotChunk));
			removalIndex = removalEnd;
			snapshotIndex = snapshotEnd;
		}
		return messages;
	}

	// 惰性创建世界来源网络通道
	private static synchronized SimpleChannel channel() {
		if (channel == null) {
			channel = NetworkRegistry.newSimpleChannel(MotionValue.loadResource("world_sources"), () -> {
				return VERSION;
			}, VERSION::equals, VERSION::equals);
		}
		return channel;
	}

	// 编码移除列表与来源快照列表
	static void writeUpdate(FriendlyByteBuf buffer, List<Long> removedIds, List<WorldSourceSnapshot> snapshots) {
		if (buffer == null || removedIds == null || snapshots == null) {
			throw new IllegalArgumentException("World source update is incomplete");
		}
		if (removedIds.size() > MAX_REMOVALS_PER_PACKET || snapshots.size() > MAX_SNAPSHOTS_PER_PACKET) {
			throw new IllegalArgumentException("World source update exceeds packet limit");
		}
		buffer.writeVarInt(removedIds.size());
		for (Long id : removedIds) {
			if (id == null || id <= 0L) {
				throw new IllegalArgumentException("World source removal id is invalid");
			}
			buffer.writeLong(id);
		}
		buffer.writeVarInt(snapshots.size());
		for (WorldSourceSnapshot snapshot : snapshots) {
			writeSnapshot(buffer, snapshot);
		}
	}

	// 解码并校验移除列表与来源快照列表
	static UpdateMessage readUpdate(FriendlyByteBuf buffer) {
		if (buffer == null) {
			throw new IllegalArgumentException("World source update buffer is null");
		}
		int removalCount = buffer.readVarInt();
		if (removalCount < 0 || removalCount > MAX_REMOVALS_PER_PACKET) {
			throw new IllegalArgumentException("Invalid world source removal count: " + removalCount);
		}
		List<Long> removals = new ArrayList<>(removalCount);
		for (int index = 0; index < removalCount; index++) {
			long id = buffer.readLong();
			if (id <= 0L) {
				throw new IllegalArgumentException("Invalid world source removal id: " + id);
			}
			removals.add(Long.valueOf(id));
		}
		int snapshotCount = buffer.readVarInt();
		if (snapshotCount < 0 || snapshotCount > MAX_SNAPSHOTS_PER_PACKET) {
			throw new IllegalArgumentException("Invalid world source snapshot count: " + snapshotCount);
		}
		List<WorldSourceSnapshot> snapshots = new ArrayList<>(snapshotCount);
		for (int index = 0; index < snapshotCount; index++) {
			snapshots.add(readSnapshot(buffer));
		}
		return new UpdateMessage(removals, snapshots);
	}

	// 编码单个来源快照的全部只读字段
	static void writeSnapshot(FriendlyByteBuf buffer, WorldSourceSnapshot snapshot) {
		if (buffer == null || snapshot == null) {
			throw new IllegalArgumentException("World source snapshot is incomplete");
		}
		buffer.writeLong(snapshot.getId());
		buffer.writeResourceLocation(snapshot.getType());
		Vec3 position = snapshot.getPosition();
		buffer.writeDouble(position.x);
		buffer.writeDouble(position.y);
		buffer.writeDouble(position.z);
		buffer.writeVarInt(snapshot.getAge());
		buffer.writeVarInt(snapshot.getLifetime());
		buffer.writeBoolean(snapshot.isProjectile());
		buffer.writeVarInt(snapshot.getActorEntityId());
		buffer.writeUUID(snapshot.getActorId());
		UUID ownerId = snapshot.getOwnerId();
		buffer.writeBoolean(ownerId != null);
		if (ownerId != null) {
			buffer.writeUUID(ownerId);
		}
	}

	// 解码并校验单个来源快照字段
	static WorldSourceSnapshot readSnapshot(FriendlyByteBuf buffer) {
		long id = buffer.readLong();
		ResourceLocation type = buffer.readResourceLocation();
		double x = buffer.readDouble();
		double y = buffer.readDouble();
		double z = buffer.readDouble();
		int age = buffer.readVarInt();
		int lifetime = buffer.readVarInt();
		boolean projectile = readStrictBoolean(buffer);
		int actorEntityId = buffer.readVarInt();
		UUID actorId = buffer.readUUID();
		boolean hasOwner = readStrictBoolean(buffer);
		UUID ownerId = null;
		if (hasOwner) {
			ownerId = buffer.readUUID();
		}
		return new WorldSourceSnapshot(id, type, new Vec3(x, y, z), age, lifetime, projectile, actorEntityId,
				actorId, ownerId);
	}

	// 严格读取仅允许 0 或 1 的布尔字节
	private static boolean readStrictBoolean(FriendlyByteBuf buffer) {
		byte value = buffer.readByte();
		if (value != 0 && value != 1) {
			throw new IllegalArgumentException("Invalid boolean in world source packet: " + value);
		}
		return value == 1;
	}

	@Getter
	static class UpdateMessage {
		private final List<Long> removals;
		private final List<WorldSourceSnapshot> snapshots;

		// 保存一批增量移除与快照列表
		private UpdateMessage(List<Long> removals, List<WorldSourceSnapshot> snapshots) {
			this.removals = removals;
			this.snapshots = snapshots;
		}
	}

	static class ClearMessage {
		// 创建空载荷的清空镜像消息
		private ClearMessage() {
		}
	}
}