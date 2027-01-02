package dev.celestiacraft.motion_value.common.event;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;

public class CameraReloadEventsTest {
	private static final ResourceLocation ID_A = ResourceLocation.fromNamespaceAndPath("motion_value", "track/a");
	private static final ResourceLocation ID_B = ResourceLocation.fromNamespaceAndPath("motion_value", "shake/b");
	private static int checks;

	public static void main(String[] args) {
		testPaths();
		testObjectsOnly();
		testBuildDataAndApply();
		System.out.println("Camera reload checks passed: " + checks);
	}

	private static void testPaths() {
		check("motion_value/camera/tracks".equals(CameraReloadEvents.TRACKS_PATH), "tracks data path");
		check("motion_value/camera/shakes".equals(CameraReloadEvents.SHAKES_PATH), "shakes data path");
	}

	private static void testObjectsOnly() {
		Map<ResourceLocation, JsonElement> raw = new LinkedHashMap<>();
		JsonObject valid = json("{\"duration\":10,\"tracks\":[]}");
		raw.put(ID_A, valid);
		raw.put(ResourceLocation.fromNamespaceAndPath("motion_value", "array"), new JsonArray());
		raw.put(ResourceLocation.fromNamespaceAndPath("motion_value", "primitive"), new JsonPrimitive("text"));
		raw.put(ResourceLocation.fromNamespaceAndPath("motion_value", "null"), JsonNull.INSTANCE);
		raw.put(null, json("{}"));
		raw.put(ResourceLocation.fromNamespaceAndPath("motion_value", "null_object"), null);
		Map<ResourceLocation, JsonObject> filtered = CameraReloadEvents.objectsOnly(raw, "tracks");
		check(filtered.size() == 1, "objectsOnly keeps only valid objects");
		check(valid.equals(filtered.get(ID_A)), "objectsOnly preserves raw object");
		check(CameraReloadEvents.objectsOnly(null, "tracks").isEmpty(), "objectsOnly handles null map");
		boolean immutable = false;
		try {
			filtered.put(ID_B, json("{}"));
		} catch (UnsupportedOperationException expected) {
			immutable = true;
		}
		check(immutable, "objectsOnly returns immutable map");
		Map<ResourceLocation, JsonElement> emptyRaw = new LinkedHashMap<>();
		check(CameraReloadEvents.objectsOnly(emptyRaw, "shakes").isEmpty(), "objectsOnly accepts empty map");
	}

	private static void testBuildDataAndApply() {
		Map<ResourceLocation, JsonElement> rawTracks = new LinkedHashMap<>();
		JsonObject track = json("{\"duration\":12,\"name\":\"raw\"}");
		rawTracks.put(ID_A, track);
		rawTracks.put(ResourceLocation.fromNamespaceAndPath("motion_value", "bad"), new JsonPrimitive(1));
		Map<ResourceLocation, JsonElement> rawShakes = new LinkedHashMap<>();
		JsonObject shake = json("{\"duration\":3,\"firstPerson\":false}");
		rawShakes.put(ID_B, shake);
		CameraReloadEvents.Data data = CameraReloadEvents.buildData(rawTracks, rawShakes);
		check(data.getTracks().size() == 1 && data.getTracks().get(ID_A).equals(track), "buildData keeps raw tracks");
		check(data.getShakes().size() == 1 && data.getShakes().get(ID_B).equals(shake), "buildData keeps raw shakes");
		CameraReloadEvents.Data empty = CameraReloadEvents.buildData(new LinkedHashMap<>(), new LinkedHashMap<>());
		check(empty.getTracks().isEmpty() && empty.getShakes().isEmpty(), "buildData accepts empty maps");
		CameraReloadEvents listener = new CameraReloadEvents();
		boolean applied = true;
		try {
			listener.apply(data, null, null);
		} catch (RuntimeException error) {
			applied = false;
		}
		check(applied, "apply forwards raw data");
		boolean emptyApplied = true;
		try {
			listener.apply(empty, null, null);
		} catch (RuntimeException error) {
			emptyApplied = false;
		}
		check(emptyApplied, "apply forwards empty override");
	}

	private static JsonObject json(String text) {
		return JsonParser.parseString(text).getAsJsonObject();
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}