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
		testIdleSnapshot();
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
	}

	// 验证空闲快照只写实体编号
	private static void testIdleSnapshot() {
		ActionSnapshot source = ActionSnapshot.idle(12, null);
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		ActionNetwork.writeSnapshot(buffer, source);
		ActionSnapshot decoded = ActionNetwork.readSnapshot(buffer);
		check(!decoded.isActive() && decoded.getEntityId() == 12 && decoded.getPhase() == ActionPhase.IDLE,
				"idle roundtrip");
		check(buffer.readableBytes() == 0, "idle complete read");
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