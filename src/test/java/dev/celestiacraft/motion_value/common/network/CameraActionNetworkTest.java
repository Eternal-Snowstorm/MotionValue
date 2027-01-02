package dev.celestiacraft.motion_value.common.network;

import dev.celestiacraft.motion_value.api.action.ActionPhase;
import dev.celestiacraft.motion_value.api.action.ActionSnapshot;
import dev.celestiacraft.motion_value.client.ActionClient;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.lang.reflect.Field;
import java.util.Set;
import java.util.UUID;

public class CameraActionNetworkTest {
	private static final ResourceLocation MOVE = id("move");
	private static final ResourceLocation MODE = id("mode");
	private static final ResourceLocation BUFFERED = id("buffered");
	private static final ResourceLocation PENDING = id("pending");
	private static final ResourceLocation TRACK = id("track");
	private static final ResourceLocation TAG_A = id("tag_a");
	private static final ResourceLocation TAG_B = id("tag_b");
	private static int checks;

	public static void main(String[] args) throws Exception {
		testProtocolVersion();
		testCameraRoundtrip();
		testInactiveCameraRoundtrip();
		testLegacyDefaults();
		testClientMirror();
		System.out.println("Camera action network checks passed: " + checks);
	}

	// 验证动作频道协议版本已升级
	private static void testProtocolVersion() throws Exception {
		Field field = ActionNetwork.class.getDeclaredField("VERSION");
		field.setAccessible(true);
		check("3".equals(field.get(null)), "protocol version bumped");
	}

	// 验证活动快照相机字段编解码往返
	private static void testCameraRoundtrip() {
		UUID actorId = new UUID(11L, 22L);
		ActionSnapshot source = new ActionSnapshot(true, 9, actorId, MOVE, 77L, 2, 6, 1, ActionPhase.HIT_STOP,
				MODE, 2, 5, 3, true, true, BUFFERED, PENDING, true, TRACK, 0.75D, Set.of(TAG_A, TAG_B));
		ActionSnapshot decoded = roundtrip(source);
		check(decoded.isActive() && decoded.getEntityId() == 9 && actorId.equals(decoded.getActorId()),
				"camera identity roundtrip");
		check(MOVE.equals(decoded.getMoveId()) && decoded.getInstanceId() == 77L && decoded.getTick() == 2
				&& decoded.getDuration() == 6 && decoded.getHitStopRemaining() == 1, "camera timing roundtrip");
		check(decoded.getPhase() == ActionPhase.HIT_STOP && MODE.equals(decoded.getMode())
				&& decoded.getChargeLevel() == 2 && decoded.getChargeTicks() == 5 && decoded.getChargeMax() == 3
				&& decoded.isCharging() && decoded.isChanneling() && decoded.isAiming(), "camera fields roundtrip");
		check(BUFFERED.equals(decoded.getBufferedInput()) && PENDING.equals(decoded.getPendingMove()),
				"camera input roundtrip");
		check(TRACK.equals(decoded.getCameraTrack()) && decoded.getCameraStrength() == 0.75D
				&& decoded.getCameraTags().equals(Set.of(TAG_A, TAG_B)), "camera reference roundtrip");
		ActionSnapshot untracked = new ActionSnapshot(true, 10, actorId, MOVE, 78L, 1, 3, 0, ActionPhase.ACTIVE,
				null, 0, 0, 0, false, false, null, null, false, null, 2.5D, Set.of());
		ActionSnapshot untrackedDecoded = roundtrip(untracked);
		check(untrackedDecoded.getCameraTrack() == null && untrackedDecoded.getCameraStrength() == 2.5D
				&& untrackedDecoded.getCameraTags().isEmpty(), "null track and empty tags roundtrip");
	}

	// 验证空闲快照同样保留相机字段往返
	private static void testInactiveCameraRoundtrip() {
		ActionSnapshot source = new ActionSnapshot(false, 12, null, null, 0L, 0, 0, 0, ActionPhase.IDLE,
				MODE, 0, 0, 0, false, false, null, null, true, TRACK, 0.5D, Set.of(TAG_A));
		ActionSnapshot decoded = roundtrip(source);
		check(!decoded.isActive() && decoded.getEntityId() == 12 && MODE.equals(decoded.getMode())
				&& decoded.isAiming(), "inactive identity roundtrip");
		check(TRACK.equals(decoded.getCameraTrack()) && decoded.getCameraStrength() == 0.5D
				&& decoded.getCameraTags().equals(Set.of(TAG_A)), "inactive camera roundtrip");
	}

	// 验证旧构造器与空闲快照的兼容默认值
	private static void testLegacyDefaults() {
		UUID actorId = new UUID(33L, 44L);
		ActionSnapshot oldActive = new ActionSnapshot(true, 5, actorId, MOVE, 1L, 0, 4, 0, ActionPhase.ACTIVE,
				MODE, 1, 2, 3, true, false, BUFFERED, null, true);
		ActionSnapshot decodedActive = roundtrip(oldActive);
		check(decodedActive.getCameraTrack() == null && decodedActive.getCameraStrength() == 1.0D
				&& decodedActive.getCameraTags().isEmpty(), "legacy active camera defaults");
		ActionSnapshot oldIdle = new ActionSnapshot(false, 15, null, null, 0L, 0, 0, 0, ActionPhase.IDLE,
				null, 0, 0, 0, false, false, null, null, true);
		ActionSnapshot decodedIdle = roundtrip(oldIdle);
		check(!decodedIdle.isActive() && decodedIdle.isAiming() && decodedIdle.getCameraTrack() == null
				&& decodedIdle.getCameraStrength() == 1.0D && decodedIdle.getCameraTags().isEmpty(),
				"legacy idle camera defaults");
	}

	// 验证客户端只读镜像保留相机字段并随空闲清理
	private static void testClientMirror() {
		ActionSnapshot source = new ActionSnapshot(true, 21, new UUID(5L, 6L), MOVE, 9L, 1, 4, 0,
				ActionPhase.ACTIVE, null, 0, 0, 0, false, false, null, null, false, TRACK, 0.8D, Set.of(TAG_B));
		ActionClient.accept(source);
		ActionSnapshot mirrored = ActionClient.getSnapshot(21);
		check(mirrored == source && TRACK.equals(mirrored.getCameraTrack())
				&& mirrored.getCameraStrength() == 0.8D && mirrored.getCameraTags().equals(Set.of(TAG_B)),
				"client mirror exposes camera reference");
		ActionClient.accept(ActionSnapshot.idle(21, null));
		check(ActionClient.getSnapshot(21) == ActionSnapshot.NONE, "idle clears camera mirror");
	}

	private static ActionSnapshot roundtrip(ActionSnapshot source) {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		ActionNetwork.writeSnapshot(buffer, source);
		ActionSnapshot decoded = ActionNetwork.readSnapshot(buffer);
		check(buffer.readableBytes() == 0, "complete read");
		return decoded;
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("test_camera_net", path);
	}

	private static void check(boolean ok, String label) {
		if (!ok) {
			throw new AssertionError(label);
		}
		checks++;
	}
}