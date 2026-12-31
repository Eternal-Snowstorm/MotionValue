package dev.celestiacraft.motion_value.common.network;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.action.ActionPhase;
import dev.celestiacraft.motion_value.api.action.ActionRuntimeApi;
import dev.celestiacraft.motion_value.api.action.ActionSnapshot;
import dev.celestiacraft.motion_value.client.ActionClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.UUID;

public class ActionNetwork {
	private static final String VERSION = "1";
	private static SimpleChannel channel;
	private static boolean registered;

	private ActionNetwork() {
	}

	// 注册动作意图请求与只读快照消息
	public static synchronized void register() {
		if (registered) {
			return;
		}
		registered = true;
		SimpleChannel channel = channel();
		channel.messageBuilder(AttackRequest.class, 0, NetworkDirection.PLAY_TO_SERVER)
				.encoder((message, buffer) -> {
				}).decoder((buffer) -> {
					return new AttackRequest();
				}).consumerMainThread((message, context) -> {
					ServerPlayer player = context.get().getSender();
					if (player != null) {
						ActionRuntimeApi.handleAttackRequest(player);
					}
				}).add();
		channel.messageBuilder(SnapshotMessage.class, 1, NetworkDirection.PLAY_TO_CLIENT)
				.encoder((message, buffer) -> {
					writeSnapshot(buffer, message.snapshot);
				}).decoder((buffer) -> {
					return new SnapshotMessage(readSnapshot(buffer));
				}).consumerMainThread((message, context) -> {
					ActionClient.accept(message.snapshot);
				}).add();
	}

	// 客户端发送攻击意图, 不携带招式与目标
	public static void requestAttack() {
		channel().sendToServer(new AttackRequest());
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
	}

	// 解码动作快照
	static ActionSnapshot readSnapshot(FriendlyByteBuf buffer) {
		int entityId = buffer.readVarInt();
		boolean active = buffer.readBoolean();
		if (!active) {
			return ActionSnapshot.idle(entityId, null);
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
		return new ActionSnapshot(true, entityId, actorId, moveId, instanceId, tick, duration, hitStop, phase);
	}

	private static class AttackRequest {
	}

	private static class SnapshotMessage {
		private final ActionSnapshot snapshot;

		// 承载只读动作快照
		private SnapshotMessage(ActionSnapshot snapshot) {
			this.snapshot = snapshot;
		}
	}
}