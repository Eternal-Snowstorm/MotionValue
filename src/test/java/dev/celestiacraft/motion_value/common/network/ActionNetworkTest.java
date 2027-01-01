package dev.celestiacraft.motion_value.common.network;

import dev.celestiacraft.motion_value.api.action.ActionPhase;
import dev.celestiacraft.motion_value.api.action.ActionSnapshot;
import dev.celestiacraft.motion_value.client.ActionClient;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

public class ActionNetworkTest {
	private static int checks;

	public static void main(String[] args) {
		testActiveSnapshot();
		testExtendedSnapshot();
		testIdleSnapshot();
		testAimingIdleSnapshot();
		testClientMirror();
		System.out.println("Action network checks passed: " + checks);
	}

	// 验证活动快照字段编解码往返
	private static void testActiveSnapshot() {
		UUID actorId = new UUID(11L, 22L);
		ResourceLocation moveId = ResourceLocation.fromNamespaceAndPath("test_action", "slash");
		ActionSnapshot source = new ActionSnapshot(true, 7, actorId, moveId, 99L, 3, 8, 2, ActionPhase.HIT_STOP);
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		ActionNetwork.writeSnapshot(buffer, source);
		check(buffer.readableBytes() > 0, "encoded bytes");
		ActionSnapshot decoded = ActionNetwork.readSnapshot(buffer);
		check(decoded.isActive() && decoded.getEntityId() == 7 && actorId.equals(decoded.getActorId()),
				"active identity roundtrip");
		check(moveId.equals(decoded.getMoveId()) && decoded.getInstanceId() == 99L, "active move roundtrip");
		check(decoded.getTick() == 3 && decoded.getDuration() == 8 && decoded.getHitStopRemaining() == 2,
				"active timing roundtrip");
		check(decoded.getPhase() == ActionPhase.HIT_STOP && buffer.readableBytes() == 0,
				"active phase and complete read");
		check(decoded.getMode() == null && decoded.getChargeLevel() == 0 && decoded.getChargeTicks() == 0
				&& decoded.getChargeMax() == 0 && !decoded.isCharging() && !decoded.isChanneling()
				&& decoded.getBufferedInput() == null && decoded.getPendingMove() == null && !decoded.isAiming(),
				"legacy snapshot defaults");
	}

	// 验证扩展动作与瞄准字段往返
	private static void testExtendedSnapshot() {
		UUID actorId = new UUID(33L, 44L);
		ResourceLocation moveId = ResourceLocation.fromNamespaceAndPath("test_action", "aim");
		ResourceLocation mode = ResourceLocation.fromNamespaceAndPath("test_action", "sword");
		ResourceLocation buffered = ResourceLocation.fromNamespaceAndPath("motion_value", "attack");
		ResourceLocation pending = ResourceLocation.fromNamespaceAndPath("test_action", "heavy");
		ActionSnapshot source = new ActionSnapshot(true, 9, actorId, moveId, 77L, 2, 6, 1, ActionPhase.HIT_STOP,
				mode, 2, 5, 3, true, true, buffered, pending, true);
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		ActionNetwork.writeSnapshot(buffer, source);
		ActionSnapshot decoded = ActionNetwork.readSnapshot(buffer);
		check(decoded.isActive() && decoded.getEntityId() == 9 && actorId.equals(decoded.getActorId()),
				"extended identity roundtrip");
		check(moveId.equals(decoded.getMoveId()) && decoded.getInstanceId() == 77L
				&& decoded.getTick() == 2 && decoded.getDuration() == 6, "extended move roundtrip");
		check(mode.equals(decoded.getMode()) && decoded.getChargeLevel() == 2 && decoded.getChargeTicks() == 5
				&& decoded.getChargeMax() == 3, "extended mode and charge roundtrip");
		check(decoded.isCharging() && decoded.isChanneling() && decoded.isAiming(),
				"extended state flags roundtrip");
		check(buffered.equals(decoded.getBufferedInput()) && pending.equals(decoded.getPendingMove()),
				"extended input ids roundtrip");
		check(buffer.readableBytes() == 0, "extended complete read");
	}

	// 验证空闲快照只写实体编号与瞄准状态
	private static void testIdleSnapshot() {
		ActionSnapshot source = ActionSnapshot.idle(12, null);
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		ActionNetwork.writeSnapshot(buffer, source);
		ActionSnapshot decoded = ActionNetwork.readSnapshot(buffer);
		check(!decoded.isActive() && decoded.getEntityId() == 12 && decoded.getPhase() == ActionPhase.IDLE
				&& !decoded.isAiming(), "idle roundtrip");
		check(buffer.readableBytes() == 0, "idle complete read");
	}

	// 验证空闲瞄准状态独立同步
	private static void testAimingIdleSnapshot() {
		ActionSnapshot source = new ActionSnapshot(false, 15, null, null, 0L, 0, 0, 0, ActionPhase.IDLE,
				null, 0, 0, 0, false, false, null, null, true);
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		ActionNetwork.writeSnapshot(buffer, source);
		ActionSnapshot decoded = ActionNetwork.readSnapshot(buffer);
		check(!decoded.isActive() && decoded.getEntityId() == 15 && decoded.isAiming(),
				"idle aiming roundtrip");
		check(buffer.readableBytes() == 0, "idle aiming complete read");
		ActionClient.accept(decoded);
		check(ActionClient.getSnapshot(15) == decoded, "client mirror stores aiming idle");
		ActionClient.accept(new ActionSnapshot(false, 15, null, null, 0L, 0, 0, 0, ActionPhase.IDLE,
				null, 0, 0, 0, false, false, null, null, false));
		check(ActionClient.getSnapshot(15) == ActionSnapshot.NONE, "client mirror clears released aiming");
		ResourceLocation mode = ResourceLocation.fromNamespaceAndPath("test_action", "mode");
		ActionNetwork.writeSnapshot(buffer, new ActionSnapshot(false, 15, null, null, 0L, 0, 0, 0, ActionPhase.IDLE,
				mode, 0, 0, 0, false, false, null, null, false));
		ActionClient.accept(ActionNetwork.readSnapshot(buffer));
		check(mode.equals(ActionClient.getSnapshot(15).getMode()), "mode retained between actions");
		ActionClient.accept(ActionSnapshot.idle(15, null));
		check(ActionClient.getSnapshot(15) == ActionSnapshot.NONE, "mode cleared on weapon change");
	}

	// 验证客户端只读镜像增删与清空
	private static void testClientMirror() {
		UUID actorId = new UUID(33L, 44L);
		ActionSnapshot source = new ActionSnapshot(true, 5, actorId, ResourceLocation.fromNamespaceAndPath("test_action", "hit"),
				1L, 1, 4, 0, ActionPhase.ACTIVE);
		ActionClient.accept(source);
		check(ActionClient.getSnapshot(5) == source, "client mirror stores snapshot");
		ActionClient.accept(ActionSnapshot.idle(5, null));
		check(ActionClient.getSnapshot(5) == ActionSnapshot.NONE, "idle clears mirror");
		ActionClient.accept(source);
		ActionClient.accept(source);
		check(ActionClient.getSnapshot(5) == source, "client mirror repeat");
	}

	private static void check(boolean ok, String label) {
		if (!ok) {
			throw new AssertionError(label);
		}
		checks++;
	}
}