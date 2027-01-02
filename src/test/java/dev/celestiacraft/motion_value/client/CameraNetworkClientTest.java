package dev.celestiacraft.motion_value.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.celestiacraft.motion_value.api.camera.CameraApi;
import dev.celestiacraft.motion_value.api.camera.CameraRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.Map;

public class CameraNetworkClientTest {
	private static final ResourceLocation SHAKE_ID = ResourceLocation.fromNamespaceAndPath("motion_value", "test_shake");
	private static final ResourceLocation SOURCE_ID = ResourceLocation.fromNamespaceAndPath("motion_value", "test_source");
	private static int checks;

	public static void main(String[] args) {
		testDataRevisionAndOverrideCleanup();
		testCueSequenceAndConnectionReset();
		System.out.println("Camera network client checks passed: " + checks);
	}

	private static void testDataRevisionAndOverrideCleanup() {
		CameraNetworkClient.resetConnection();
		CameraApi.clear();
		Map<ResourceLocation, JsonObject> shakes = Map.of(SHAKE_ID, validShakeJson());
		long before = CameraRegistry.revision();
		CameraNetworkClient.acceptData(10L, Map.of(), shakes);
		check(CameraRegistry.revision() == before + 1L, "client applies newer data revision");
		check(CameraRegistry.getShake(SHAKE_ID) != null, "client loads raw shake override");
		long loaded = CameraRegistry.revision();
		CameraNetworkClient.acceptData(10L, Map.of(), Map.of());
		check(CameraRegistry.revision() == loaded, "client drops duplicate data revision");
		check(CameraRegistry.getShake(SHAKE_ID) != null, "duplicate does not clear override");
		CameraNetworkClient.acceptData(9L, Map.of(), Map.of());
		check(CameraRegistry.revision() == loaded, "client drops stale data revision");
		check(CameraRegistry.getShake(SHAKE_ID) != null, "stale does not clear override");
		CameraNetworkClient.acceptData(11L, Map.of(), Map.of());
		check(CameraRegistry.revision() == loaded + 1L, "client applies empty newer override");
		check(CameraRegistry.getShake(SHAKE_ID) == null, "empty newer override clears shake");
		CameraNetworkClient.acceptData(12L, Map.of(), shakes);
		check(CameraRegistry.getShake(SHAKE_ID) != null, "client reloads shake before disconnect");
		long beforeReset = CameraRegistry.revision();
		CameraNetworkClient.resetConnection();
		check(CameraRegistry.revision() == beforeReset + 1L, "disconnect triggers empty override reload");
		check(CameraRegistry.getShake(SHAKE_ID) == null, "disconnect clears data override");
		CameraNetworkClient.acceptData(1L, Map.of(), shakes);
		check(CameraRegistry.getShake(SHAKE_ID) != null, "revision restarts after disconnect reset");
		CameraNetworkClient.resetConnection();
		check(CameraRegistry.getShake(SHAKE_ID) == null, "final reset clears override");
	}

	private static void testCueSequenceAndConnectionReset() {
		CameraNetworkClient.resetConnection();
		CameraApi.clear();
		Map<ResourceLocation, JsonObject> shakes = Map.of(SHAKE_ID, validShakeJson());
		CameraNetworkClient.acceptData(100L, Map.of(), shakes);
		check(CameraRegistry.getShake(SHAKE_ID) != null, "data provides cue shake preset");
		Vec3 origin = new Vec3(1.0D, 2.0D, 3.0D);
		CameraNetworkClient.acceptCue(5L, SOURCE_ID, SHAKE_ID, origin, 1.0D, false);
		check(CameraApi.shaking(), "client applies cue with accepted sequence");
		CameraApi.clear();
		CameraNetworkClient.acceptCue(5L, SOURCE_ID, SHAKE_ID, origin, 1.0D, false);
		check(!CameraApi.shaking(), "client drops duplicate cue sequence");
		CameraNetworkClient.acceptCue(4L, SOURCE_ID, SHAKE_ID, origin, 1.0D, false);
		check(!CameraApi.shaking(), "client drops stale cue sequence");
		CameraNetworkClient.acceptCue(6L, SOURCE_ID, SHAKE_ID, origin, 1.0D, false);
		check(CameraApi.shaking(), "client applies newer cue sequence");
		CameraApi.clear();
		CameraNetworkClient.resetConnection();
		check(!CameraApi.shaking(), "connection reset leaves code-side clear responsibility intact");
		CameraNetworkClient.acceptCue(1L, SOURCE_ID, SHAKE_ID, origin, 1.0D, false);
		check(!CameraApi.shaking(), "reset clears preset so old cue is ignored");
		CameraNetworkClient.acceptData(1L, Map.of(), shakes);
		CameraNetworkClient.acceptCue(2L, SOURCE_ID, SHAKE_ID, origin, 1.0D, false);
		check(CameraApi.shaking(), "client accepts low sequence after disconnect reset");
		CameraApi.clear();
		CameraNetworkClient.resetConnection();
	}

	private static JsonObject validShakeJson() {
		return JsonParser.parseString("{\"duration\":5.0,\"frequency\":1.0,\"position\":[0.1,0.1,0.1],\"roll\":0.5}")
				.getAsJsonObject();
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}