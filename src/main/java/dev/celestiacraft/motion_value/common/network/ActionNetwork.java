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

import java.util.UUID;

public class ActionNetwork {
	private static final String VERSION = "2";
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
	}

	// 解码动作快照
	static ActionSnapshot readSnapshot(FriendlyByteBuf buffer) {
		int entityId = buffer.readVarInt();
		boolean active = buffer.readBoolean();
		if (!active) {
			return new ActionSnapshot(false, entityId, null, null, 0L, 0, 0, 0, ActionPhase.IDLE,
					readOptionalId(buffer), 0, 0, 0, false, false, null, null, buffer.readBoolean());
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
		return new ActionSnapshot(true, entityId, actorId, moveId, instanceId, tick, duration, hitStop, phase,
				mode, chargeLevel, chargeTicks, chargeMax, charging, channeling, bufferedInput, pendingMove,
				aiming);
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
}