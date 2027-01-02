package dev.celestiacraft.motion_value.common.network;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.action.ActionPhase;
import dev.celestiacraft.motion_value.api.action.ActionSnapshot;
import dev.celestiacraft.motion_value.client.ActionClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Set;
import java.util.UUID;

public class ActionNetwork {
	private static final String VERSION = "3";
	private static SimpleChannel channel;
	private static boolean registered;

	private ActionNetwork() {
	}

	// 注册只读动作快照消息
	public static synchronized void register() {
		if (registered) {
			return;
		}
		registered = true;
		SimpleChannel channel = channel();
		channel.messageBuilder(SnapshotMessage.class, 1, NetworkDirection.PLAY_TO_CLIENT)
				.encoder((message, buffer) -> {
					writeSnapshot(buffer, message.snapshot);
				}).decoder((buffer) -> {
					return new SnapshotMessage(readSnapshot(buffer));
				}).consumerMainThread((message, context) -> {
					ActionClient.accept(message.snapshot);
				}).add();
	}

	// 向追踪该实体的客户端发送只读动作快照
	public static void snapshot(LivingEntity actor, ActionSnapshot snapshot) {
		channel().send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> {
			return actor;
		}), new SnapshotMessage(snapshot));
	}

	// 惰性创建动作网络通道
	private static synchronized SimpleChannel channel() {
		if (channel == null) {
			channel = NetworkRegistry.newSimpleChannel(MotionValue.loadResource("action"), () -> {
				return VERSION;
			}, VERSION::equals, VERSION::equals);
		}
		return channel;
	}

	// 编码动作快照
	static void writeSnapshot(FriendlyByteBuf buffer, ActionSnapshot snapshot) {
		buffer.writeVarInt(snapshot.getEntityId());
		buffer.writeBoolean(snapshot.isActive());
		if (!snapshot.isActive()) {
			writeOptionalId(buffer, snapshot.getMode());
			buffer.writeBoolean(snapshot.isAiming());
			writeCamera(buffer, snapshot);
			return;
		}
		UUID actorId = snapshot.getActorId();
		ResourceLocation moveId = snapshot.getMoveId();
		buffer.writeUUID(actorId == null ? new UUID(0L, 0L) : actorId);
		buffer.writeResourceLocation(moveId == null ? MotionValue.loadResource("empty") : moveId);
		buffer.writeLong(snapshot.getInstanceId());
		buffer.writeVarInt(snapshot.getTick());
		buffer.writeVarInt(snapshot.getDuration());
		buffer.writeVarInt(snapshot.getHitStopRemaining());
		buffer.writeVarInt(snapshot.getPhase().ordinal());
		writeOptionalId(buffer, snapshot.getMode());
		buffer.writeVarInt(snapshot.getChargeLevel());
		buffer.writeVarInt(snapshot.getChargeTicks());
		buffer.writeVarInt(snapshot.getChargeMax());
		buffer.writeBoolean(snapshot.isCharging());
		buffer.writeBoolean(snapshot.isChanneling());
		writeOptionalId(buffer, snapshot.getBufferedInput());
		writeOptionalId(buffer, snapshot.getPendingMove());
		buffer.writeBoolean(snapshot.isAiming());
		writeCamera(buffer, snapshot);
	}

	// 解码动作快照
	static ActionSnapshot readSnapshot(FriendlyByteBuf buffer) {
		int entityId = buffer.readVarInt();
		boolean active = buffer.readBoolean();
		if (!active) {
			ResourceLocation mode = readOptionalId(buffer);
			boolean aiming = buffer.readBoolean();
			CameraFields camera = readCamera(buffer);
			return new ActionSnapshot(false, entityId, null, null, 0L, 0, 0, 0, ActionPhase.IDLE, mode, 0, 0, 0,
					false, false, null, null, aiming, camera.track, camera.strength, camera.tags);
		}
		UUID actorId = buffer.readUUID();
		ResourceLocation moveId = buffer.readResourceLocation();
		long instanceId = buffer.readLong();
		int tick = buffer.readVarInt();
		int duration = buffer.readVarInt();
		int hitStop = buffer.readVarInt();
		int ordinal = buffer.readVarInt();
		ActionPhase[] phases = ActionPhase.values();
		ActionPhase phase = ordinal >= 0 && ordinal < phases.length ? phases[ordinal] : ActionPhase.IDLE;
		ResourceLocation mode = readOptionalId(buffer);
		int chargeLevel = buffer.readVarInt();
		int chargeTicks = buffer.readVarInt();
		int chargeMax = buffer.readVarInt();
		boolean charging = buffer.readBoolean();
		boolean channeling = buffer.readBoolean();
		ResourceLocation bufferedInput = readOptionalId(buffer);
		ResourceLocation pendingMove = readOptionalId(buffer);
		boolean aiming = buffer.readBoolean();
		CameraFields camera = readCamera(buffer);
		return new ActionSnapshot(true, entityId, actorId, moveId, instanceId, tick, duration, hitStop, phase,
				mode, chargeLevel, chargeTicks, chargeMax, charging, channeling, bufferedInput, pendingMove,
				aiming, camera.track, camera.strength, camera.tags);
	}

	// 写入动作快照的相机引用
	private static void writeCamera(FriendlyByteBuf buffer, ActionSnapshot snapshot) {
		writeOptionalId(buffer, snapshot.getCameraTrack());
		buffer.writeDouble(snapshot.getCameraStrength());
		buffer.writeCollection(snapshot.getCameraTags(), FriendlyByteBuf::writeResourceLocation);
	}

	// 读取动作快照的相机引用并校验有限强度
	private static CameraFields readCamera(FriendlyByteBuf buffer) {
		ResourceLocation track = readOptionalId(buffer);
		double strength = buffer.readDouble();
		if (!Double.isFinite(strength)) {
			strength = 1.0D;
		}
		Set<ResourceLocation> tags = Set.copyOf(buffer.readList(FriendlyByteBuf::readResourceLocation));
		return new CameraFields(track, strength, tags);
	}

	// 写入可空的资源 id
	private static void writeOptionalId(FriendlyByteBuf buffer, ResourceLocation id) {
		buffer.writeBoolean(id != null);
		if (id != null) {
			buffer.writeResourceLocation(id);
		}
	}

	// 读取可空的资源 id
	private static ResourceLocation readOptionalId(FriendlyByteBuf buffer) {
		if (!buffer.readBoolean()) {
			return null;
		}
		return buffer.readResourceLocation();
	}

	private static class SnapshotMessage {
		private final ActionSnapshot snapshot;

		// 承载只读动作快照
		private SnapshotMessage(ActionSnapshot snapshot) {
			this.snapshot = snapshot;
		}
	}

	private static class CameraFields {
		private final ResourceLocation track;
		private final double strength;
		private final Set<ResourceLocation> tags;

		// 保存从网络读取的相机引用
		private CameraFields(ResourceLocation track, double strength, Set<ResourceLocation> tags) {
			this.track = track;
			this.strength = strength;
			this.tags = tags;
		}
	}
}