package dev.celestiacraft.motion_value.common.network;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

public class CameraNetworkTest {
	private static final Gson GSON = new Gson();
	private static final ResourceLocation SOURCE = ResourceLocation.fromNamespaceAndPath("motion_value", "test_source");
	private static final ResourceLocation PRESET = ResourceLocation.fromNamespaceAndPath("motion_value", "test_preset");
	private static int checks;

	public static void main(String[] args) {
		testCueCodec();
		testMalformedCuePackets();
		testDataCodecAndBoundaries();
		testMalformedDataPackets();
		testSyncState();
		testServerSnapshotState();
		System.out.println("Camera network checks passed: " + checks);
	}

	private static void testCueCodec() {
		CameraNetwork.CueMessage cue = new CameraNetwork.CueMessage(7L, SOURCE, PRESET,
				new Vec3(1.5D, -2.25D, 3.0D), 0.75D, true);
		FriendlyByteBuf buffer = newBuffer();
		CameraNetwork.writeCue(buffer, cue);
		CameraNetwork.CueMessage decoded = CameraNetwork.readCue(buffer);
		check(decoded.getSequence() == 7L, "cue sequence round trip");
		check(SOURCE.equals(decoded.getSource()), "cue source round trip");
		check(PRESET.equals(decoded.getPreset()), "cue preset round trip");
		check(decoded.getOrigin().x == 1.5D && decoded.getOrigin().y == -2.25D && decoded.getOrigin().z == 3.0D,
				"cue origin round trip");
		check(decoded.getStrength() == 0.75D, "cue strength round trip");
		check(decoded.isImpact(), "cue impact round trip");
		check(!buffer.isReadable(), "cue consumes full buffer");
		CameraNetwork.CueMessage zeroStrength = new CameraNetwork.CueMessage(Long.MAX_VALUE, SOURCE, PRESET,
				new Vec3(0.0D, 0.0D, 0.0D), 0.0D, false);
		FriendlyByteBuf zeroBuffer = newBuffer();
		CameraNetwork.writeCue(zeroBuffer, zeroStrength);
		CameraNetwork.CueMessage zeroDecoded = CameraNetwork.readCue(zeroBuffer);
		check(zeroDecoded.getSequence() == Long.MAX_VALUE && zeroDecoded.getStrength() == 0.0D,
				"cue large sequence and zero strength");
		check(!zeroDecoded.isImpact(), "cue false impact round trip");
		ResourceLocation maxId = paddedId(CameraNetwork.MAX_ID_LENGTH);
		CameraNetwork.CueMessage maxIdCue = new CameraNetwork.CueMessage(1L, maxId, PRESET,
				new Vec3(1.0D, 2.0D, 3.0D), 1.0D, false);
		FriendlyByteBuf maxIdBuffer = newBuffer();
		CameraNetwork.writeCue(maxIdBuffer, maxIdCue);
		check(maxId.equals(CameraNetwork.readCue(maxIdBuffer).getSource()), "cue max id length accepted");
	}

	private static void testMalformedCuePackets() {
		CameraNetwork.CueMessage valid = new CameraNetwork.CueMessage(1L, SOURCE, PRESET,
				new Vec3(0.0D, 0.0D, 0.0D), 1.0D, false);
		expectIllegalArgument("cue encoder rejects null buffer", () -> {
			CameraNetwork.writeCue(null, valid);
		});
		expectIllegalArgument("cue encoder rejects null message", () -> {
			CameraNetwork.writeCue(newBuffer(), null);
		});
		expectIllegalArgument("cue encoder rejects zero sequence", () -> {
			CameraNetwork.writeCue(newBuffer(), new CameraNetwork.CueMessage(0L, SOURCE, PRESET,
					new Vec3(0.0D, 0.0D, 0.0D), 1.0D, false));
		});
		expectIllegalArgument("cue encoder rejects negative sequence", () -> {
			CameraNetwork.writeCue(newBuffer(), new CameraNetwork.CueMessage(-3L, SOURCE, PRESET,
					new Vec3(0.0D, 0.0D, 0.0D), 1.0D, false));
		});
		expectIllegalArgument("cue encoder rejects null source", () -> {
			CameraNetwork.writeCue(newBuffer(), new CameraNetwork.CueMessage(1L, null, PRESET,
					new Vec3(0.0D, 0.0D, 0.0D), 1.0D, false));
		});
		expectIllegalArgument("cue encoder rejects null preset", () -> {
			CameraNetwork.writeCue(newBuffer(), new CameraNetwork.CueMessage(1L, SOURCE, null,
					new Vec3(0.0D, 0.0D, 0.0D), 1.0D, false));
		});
		expectIllegalArgument("cue encoder rejects overlong source", () -> {
			CameraNetwork.writeCue(newBuffer(), new CameraNetwork.CueMessage(1L, paddedId(CameraNetwork.MAX_ID_LENGTH + 1),
					PRESET, new Vec3(0.0D, 0.0D, 0.0D), 1.0D, false));
		});
		expectIllegalArgument("cue encoder rejects null origin", () -> {
			CameraNetwork.writeCue(newBuffer(), new CameraNetwork.CueMessage(1L, SOURCE, PRESET, null, 1.0D, false));
		});
		expectIllegalArgument("cue encoder rejects NaN origin", () -> {
			CameraNetwork.writeCue(newBuffer(), new CameraNetwork.CueMessage(1L, SOURCE, PRESET,
					new Vec3(Double.NaN, 0.0D, 0.0D), 1.0D, false));
		});
		expectIllegalArgument("cue encoder rejects infinite origin", () -> {
			CameraNetwork.writeCue(newBuffer(), new CameraNetwork.CueMessage(1L, SOURCE, PRESET,
					new Vec3(0.0D, Double.POSITIVE_INFINITY, 0.0D), 1.0D, false));
		});
		expectIllegalArgument("cue encoder rejects NaN strength", () -> {
			CameraNetwork.writeCue(newBuffer(), new CameraNetwork.CueMessage(1L, SOURCE, PRESET,
					new Vec3(0.0D, 0.0D, 0.0D), Double.NaN, false));
		});
		expectIllegalArgument("cue encoder rejects infinite strength", () -> {
			CameraNetwork.writeCue(newBuffer(), new CameraNetwork.CueMessage(1L, SOURCE, PRESET,
					new Vec3(0.0D, 0.0D, 0.0D), Double.NEGATIVE_INFINITY, false));
		});
		expectIllegalArgument("cue decoder rejects zero sequence", () -> {
			CameraNetwork.readCue(rawCue(0L, "motion_value:a", "motion_value:b", 0.0D, 0.0D, 0.0D, 1.0D, 0));
		});
		expectIllegalArgument("cue decoder rejects negative sequence", () -> {
			CameraNetwork.readCue(rawCue(-1L, "motion_value:a", "motion_value:b", 0.0D, 0.0D, 0.0D, 1.0D, 0));
		});
		expectIllegalArgument("cue decoder rejects invalid source id", () -> {
			CameraNetwork.readCue(rawCue(1L, "Bad Id", "motion_value:b", 0.0D, 0.0D, 0.0D, 1.0D, 0));
		});
		expectIllegalArgument("cue decoder rejects empty preset id", () -> {
			CameraNetwork.readCue(rawCue(1L, "motion_value:a", "", 0.0D, 0.0D, 0.0D, 1.0D, 0));
		});
		expectIllegalArgument("cue decoder rejects NaN origin", () -> {
			CameraNetwork.readCue(rawCue(1L, "motion_value:a", "motion_value:b", Double.NaN, 0.0D, 0.0D, 1.0D, 0));
		});
		expectIllegalArgument("cue decoder rejects infinite origin", () -> {
			CameraNetwork.readCue(rawCue(1L, "motion_value:a", "motion_value:b", 0.0D, 0.0D,
					Double.NEGATIVE_INFINITY, 1.0D, 0));
		});
		expectIllegalArgument("cue decoder rejects NaN strength", () -> {
			CameraNetwork.readCue(rawCue(1L, "motion_value:a", "motion_value:b", 0.0D, 0.0D, 0.0D, Double.NaN, 0));
		});
		expectIllegalArgument("cue decoder rejects invalid impact byte", () -> {
			CameraNetwork.readCue(rawCue(1L, "motion_value:a", "motion_value:b", 0.0D, 0.0D, 0.0D, 1.0D, 2));
		});
		FriendlyByteBuf trailing = newBuffer();
		CameraNetwork.writeCue(trailing, valid);
		trailing.writeByte(0);
		expectIllegalArgument("cue decoder rejects trailing data", () -> {
			CameraNetwork.readCue(trailing);
		});
		expectIllegalArgument("cue decoder rejects null buffer", () -> {
			CameraNetwork.readCue(null);
		});
		expectRuntime("cue decoder rejects empty buffer", () -> {
			CameraNetwork.readCue(newBuffer());
		});
		expectRuntime("cue decoder rejects overlong raw source", () -> {
			CameraNetwork.readCue(rawCue(1L, "motion_value:" + "a".repeat(CameraNetwork.MAX_ID_LENGTH),
					"motion_value:b", 0.0D, 0.0D, 0.0D, 1.0D, 0));
		});
	}

	private static void testDataCodecAndBoundaries() {
		FriendlyByteBuf emptyBuffer = newBuffer();
		CameraNetwork.writeData(emptyBuffer, new CameraNetwork.DataMessage(0L, Map.of(), Map.of()));
		CameraNetwork.DataMessage empty = CameraNetwork.readData(emptyBuffer);
		check(empty.getRevision() == 0L, "empty data revision round trip");
		check(empty.getTracks().isEmpty() && empty.getShakes().isEmpty(), "empty data override round trip");
		check(!emptyBuffer.isReadable(), "empty data consumes full buffer");
		Map<ResourceLocation, JsonObject> tracks = new LinkedHashMap<>();
		tracks.put(ResourceLocation.fromNamespaceAndPath("motion_value", "tracks/one"),
				json("{\"duration\":10,\"nested\":{\"keys\":[1,2,3]},\"name\":\"track\"}"));
		tracks.put(ResourceLocation.fromNamespaceAndPath("motion_value", "tracks/two"), json("{}"));
		Map<ResourceLocation, JsonObject> shakes = new LinkedHashMap<>();
		shakes.put(ResourceLocation.fromNamespaceAndPath("motion_value", "shakes/one"),
				json("{\"duration\":4,\"firstPerson\":true}"));
		long revision = 1234567890123L;
		FriendlyByteBuf dataBuffer = newBuffer();
		CameraNetwork.writeData(dataBuffer, new CameraNetwork.DataMessage(revision, tracks, shakes));
		CameraNetwork.DataMessage decoded = CameraNetwork.readData(dataBuffer);
		check(decoded.getRevision() == revision, "data revision round trip");
		check(decoded.getTracks().size() == 2 && decoded.getShakes().size() == 1, "data map sizes round trip");
		check(tracks.get(ResourceLocation.fromNamespaceAndPath("motion_value", "tracks/one"))
				.equals(decoded.getTracks().get(ResourceLocation.fromNamespaceAndPath("motion_value", "tracks/one"))),
				"track JSON object round trip");
		check(shakes.get(ResourceLocation.fromNamespaceAndPath("motion_value", "shakes/one"))
				.equals(decoded.getShakes().get(ResourceLocation.fromNamespaceAndPath("motion_value", "shakes/one"))),
				"shake JSON object round trip");
		check(!dataBuffer.isReadable(), "data consumes full buffer");
		testDataEntryBoundary();
		testDataJsonSizeBoundaries();
	}

	private static void testDataEntryBoundary() {
		Map<ResourceLocation, JsonObject> maxTracks = new LinkedHashMap<>();
		for (int index = 0; index < CameraNetwork.MAX_DATA_ENTRIES; index++) {
			maxTracks.put(ResourceLocation.fromNamespaceAndPath("motion_value", "track_" + index), json("{}"));
		}
		FriendlyByteBuf maxBuffer = newBuffer();
		CameraNetwork.writeData(maxBuffer, new CameraNetwork.DataMessage(1L, maxTracks, Map.of()));
		CameraNetwork.DataMessage decoded = CameraNetwork.readData(maxBuffer);
		check(decoded.getTracks().size() == CameraNetwork.MAX_DATA_ENTRIES, "max entries accepted");
		check(decoded.getShakes().isEmpty(), "empty shakes accepted at entry boundary");
		Map<ResourceLocation, JsonObject> overflowTracks = new LinkedHashMap<>(maxTracks);
		overflowTracks.put(ResourceLocation.fromNamespaceAndPath("motion_value", "track_extra"), json("{}"));
		expectIllegalArgument("encoder rejects too many entries", () -> {
			CameraNetwork.writeData(newBuffer(), new CameraNetwork.DataMessage(1L, overflowTracks, Map.of()));
		});
		FriendlyByteBuf overflowRaw = newBuffer();
		overflowRaw.writeLong(1L);
		overflowRaw.writeVarInt(CameraNetwork.MAX_DATA_ENTRIES + 1);
		expectIllegalArgument("decoder rejects too many entries", () -> {
			CameraNetwork.readData(overflowRaw);
		});
	}

	private static void testDataJsonSizeBoundaries() {
		String maxJson = GSON.toJson(jsonWithLength(CameraNetwork.MAX_JSON_CHARS));
		check(maxJson.length() == CameraNetwork.MAX_JSON_CHARS, "max JSON fixture matches limit");
		Map<ResourceLocation, JsonObject> maxEntryTracks = new LinkedHashMap<>();
		maxEntryTracks.put(ResourceLocation.fromNamespaceAndPath("motion_value", "track_max"),
				jsonWithLength(CameraNetwork.MAX_JSON_CHARS));
		FriendlyByteBuf maxEntryBuffer = newBuffer();
		CameraNetwork.writeData(maxEntryBuffer, new CameraNetwork.DataMessage(1L, maxEntryTracks, Map.of()));
		CameraNetwork.DataMessage maxEntryDecoded = CameraNetwork.readData(maxEntryBuffer);
		JsonObject maxEntryObject = maxEntryDecoded.getTracks()
				.get(ResourceLocation.fromNamespaceAndPath("motion_value", "track_max"));
		check(GSON.toJson(maxEntryObject).length() == CameraNetwork.MAX_JSON_CHARS, "max JSON entry accepted");
		Map<ResourceLocation, JsonObject> overEntryTracks = new LinkedHashMap<>();
		overEntryTracks.put(ResourceLocation.fromNamespaceAndPath("motion_value", "track_over"),
				jsonWithLength(CameraNetwork.MAX_JSON_CHARS + 1));
		expectIllegalArgument("encoder rejects oversized JSON entry", () -> {
			CameraNetwork.writeData(newBuffer(), new CameraNetwork.DataMessage(1L, overEntryTracks, Map.of()));
		});
		int maxEntriesForTotal = CameraNetwork.MAX_TOTAL_JSON_CHARS / CameraNetwork.MAX_JSON_CHARS;
		Map<ResourceLocation, JsonObject> exactTotalTracks = new LinkedHashMap<>();
		for (int index = 0; index < maxEntriesForTotal; index++) {
			exactTotalTracks.put(ResourceLocation.fromNamespaceAndPath("motion_value", "total_" + index),
					jsonWithLength(CameraNetwork.MAX_JSON_CHARS));
		}
		FriendlyByteBuf exactTotalBuffer = newBuffer();
		CameraNetwork.writeData(exactTotalBuffer, new CameraNetwork.DataMessage(1L, exactTotalTracks, Map.of()));
		CameraNetwork.DataMessage exactTotalDecoded = CameraNetwork.readData(exactTotalBuffer);
		check(exactTotalDecoded.getTracks().size() == maxEntriesForTotal, "exact total JSON limit accepted");
		Map<ResourceLocation, JsonObject> overTotalTracks = new LinkedHashMap<>(exactTotalTracks);
		overTotalTracks.put(ResourceLocation.fromNamespaceAndPath("motion_value", "total_extra"), json("{}"));
		expectIllegalArgument("encoder rejects total JSON overflow", () -> {
			CameraNetwork.writeData(newBuffer(), new CameraNetwork.DataMessage(1L, overTotalTracks, Map.of()));
		});
		String[][] overTotalRawTracks = new String[maxEntriesForTotal + 1][2];
		for (int index = 0; index <= maxEntriesForTotal; index++) {
			overTotalRawTracks[index][0] = "motion_value:raw_total_" + index;
			overTotalRawTracks[index][1] = maxJson;
		}
		FriendlyByteBuf overTotalRaw = rawData(1L, overTotalRawTracks, new String[0][]);
		expectIllegalArgument("decoder rejects total JSON overflow", () -> {
			CameraNetwork.readData(overTotalRaw);
		});
	}

	private static void testMalformedDataPackets() {
		expectIllegalArgument("data encoder rejects null buffer", () -> {
			CameraNetwork.writeData(null, new CameraNetwork.DataMessage(1L, Map.of(), Map.of()));
		});
		expectIllegalArgument("data encoder rejects null message", () -> {
			CameraNetwork.writeData(newBuffer(), null);
		});
		expectIllegalArgument("data encoder rejects negative revision", () -> {
			CameraNetwork.writeData(newBuffer(), new CameraNetwork.DataMessage(-1L, Map.of(), Map.of()));
		});
		expectIllegalArgument("data encoder rejects null tracks", () -> {
			CameraNetwork.writeData(newBuffer(), new CameraNetwork.DataMessage(1L, null, Map.of()));
		});
		expectIllegalArgument("data encoder rejects null shakes", () -> {
			CameraNetwork.writeData(newBuffer(), new CameraNetwork.DataMessage(1L, Map.of(), null));
		});
		Map<ResourceLocation, JsonObject> nullValue = new LinkedHashMap<>();
		nullValue.put(ResourceLocation.fromNamespaceAndPath("motion_value", "bad"), null);
		expectIllegalArgument("data encoder rejects null JSON value", () -> {
			CameraNetwork.writeData(newBuffer(), new CameraNetwork.DataMessage(1L, nullValue, Map.of()));
		});
		Map<ResourceLocation, JsonObject> overId = new LinkedHashMap<>();
		overId.put(paddedId(CameraNetwork.MAX_ID_LENGTH + 1), json("{}"));
		expectIllegalArgument("data encoder rejects overlong id", () -> {
			CameraNetwork.writeData(newBuffer(), new CameraNetwork.DataMessage(1L, overId, Map.of()));
		});
		expectIllegalArgument("data decoder rejects null buffer", () -> {
			CameraNetwork.readData(null);
		});
		expectIllegalArgument("data decoder rejects negative revision", () -> {
			CameraNetwork.readData(rawData(-1L, new String[0][], new String[0][]));
		});
		FriendlyByteBuf negativeCount = newBuffer();
		negativeCount.writeLong(1L);
		negativeCount.writeVarInt(-1);
		expectIllegalArgument("data decoder rejects negative count", () -> {
			CameraNetwork.readData(negativeCount);
		});
		expectIllegalArgument("data decoder rejects invalid id", () -> {
			CameraNetwork.readData(rawData(1L, new String[][] { { "Bad Id", "{}" } }, new String[0][]));
		});
		expectIllegalArgument("data decoder rejects duplicate id", () -> {
			CameraNetwork.readData(rawData(1L, new String[][] { { "motion_value:dup", "{}" },
					{ "motion_value:dup", "{}" } }, new String[0][]));
		});
		String[] invalidJson = new String[] { "", "{", "[]", "null", "\"text\"", "123" };
		for (String badJson : invalidJson) {
			expectIllegalArgument("data decoder rejects malformed JSON: " + badJson, () -> {
				CameraNetwork.readData(rawData(1L, new String[][] { { "motion_value:bad", badJson } }, new String[0][]));
			});
		}
		String overJson = GSON.toJson(jsonWithLength(CameraNetwork.MAX_JSON_CHARS + 1));
		expectRuntime("data decoder rejects oversized JSON", () -> {
			CameraNetwork.readData(rawData(1L, new String[][] { { "motion_value:over", overJson } }, new String[0][]));
		});
		FriendlyByteBuf trailing = newBuffer();
		CameraNetwork.writeData(trailing, new CameraNetwork.DataMessage(1L, Map.of(), Map.of()));
		trailing.writeByte(0);
		expectIllegalArgument("data decoder rejects trailing data", () -> {
			CameraNetwork.readData(trailing);
		});
		expectRuntime("data decoder rejects empty buffer", () -> {
			CameraNetwork.readData(newBuffer());
		});
		expectRuntime("data decoder rejects truncated map", () -> {
			FriendlyByteBuf truncated = newBuffer();
			truncated.writeLong(1L);
			truncated.writeVarInt(1);
			CameraNetwork.readData(truncated);
		});
		FriendlyByteBuf invalidRawId = rawData(1L, new String[][] { { "Invalid Id", "{}" } }, new String[0][]);
		expectIllegalArgument("data decoder rejects whitespace id", () -> {
			CameraNetwork.readData(invalidRawId);
		});
	}

	private static void testSyncState() {
		CameraSyncState state = new CameraSyncState();
		check(state.getLastCueSequence() == 0L && state.getLastDataRevision() == -1L, "sync state starts fresh");
		check(!state.acceptCue(0L), "sync state rejects zero cue sequence");
		check(!state.acceptCue(-1L), "sync state rejects negative cue sequence");
		check(state.acceptCue(1L), "sync state accepts first cue");
		check(!state.acceptCue(1L), "sync state drops duplicate cue");
		check(!state.acceptCue(0L), "sync state drops old cue sequence");
		check(state.acceptCue(2L), "sync state accepts newer cue");
		check(!state.acceptCue(1L), "sync state drops stale cue");
		check(state.getLastCueSequence() == 2L, "sync state tracks latest cue");
		check(!state.acceptData(-1L), "sync state rejects negative data revision");
		check(state.acceptData(0L), "sync state accepts initial data revision zero");
		check(!state.acceptData(0L), "sync state drops duplicate data revision");
		check(state.acceptData(7L), "sync state accepts newer data revision");
		check(!state.acceptData(3L), "sync state drops stale data revision");
		check(state.getLastDataRevision() == 7L, "sync state tracks latest data revision");
		state.reset();
		check(state.getLastCueSequence() == 0L && state.getLastDataRevision() == -1L, "sync state resets");
		check(state.acceptCue(1L), "sync state accepts old number after reset");
		check(state.acceptData(0L), "sync state accepts old revision after reset");
		CameraSyncState other = new CameraSyncState();
		check(other.acceptCue(1L) && other.acceptData(0L), "sync states are independent");
	}

	private static void testServerSnapshotState() {
		CameraNetwork.resetServer();
		long baseRevision = CameraNetwork.currentRevision();
		long baseCue = CameraNetwork.currentCueSequence();
		long firstCue = CameraNetwork.nextCueSequence();
		long secondCue = CameraNetwork.nextCueSequence();
		check(firstCue == baseCue + 1L && secondCue == firstCue + 1L, "server cue sequence increments");
		Map<ResourceLocation, JsonObject> tracks = new LinkedHashMap<>();
		JsonObject trackJson = json("{\"duration\":5}");
		tracks.put(ResourceLocation.fromNamespaceAndPath("motion_value", "track/one"), trackJson);
		Map<ResourceLocation, JsonObject> shakes = new LinkedHashMap<>();
		shakes.put(ResourceLocation.fromNamespaceAndPath("motion_value", "shake/one"), json("{\"duration\":2}"));
		CameraNetwork.replaceServerData(tracks, shakes);
		CameraNetwork.DataMessage message = CameraNetwork.currentDataMessage();
		check(message.getRevision() == baseRevision + 1L, "server data revision increments");
		check(message.getTracks().size() == 1 && message.getShakes().size() == 1, "server snapshot stores maps");
		trackJson.addProperty("mutated", true);
		tracks.clear();
		CameraNetwork.DataMessage still = CameraNetwork.currentDataMessage();
		check(!still.getTracks().get(ResourceLocation.fromNamespaceAndPath("motion_value", "track/one"))
				.has("mutated"), "server snapshot isolates input JSON");
		check(still.getTracks().size() == 1, "server snapshot isolates input map");
		FriendlyByteBuf sendBuffer = newBuffer();
		CameraNetwork.writeData(sendBuffer, still);
		CameraNetwork.DataMessage decoded = CameraNetwork.readData(sendBuffer);
		check(decoded.getRevision() == still.getRevision() && decoded.getTracks().size() == 1,
				"server snapshot codec round trip");
		CameraNetwork.replaceServerData(Map.of(), Map.of());
		CameraNetwork.DataMessage empty = CameraNetwork.currentDataMessage();
		check(empty.getRevision() == baseRevision + 2L, "empty override increments revision");
		check(empty.getTracks().isEmpty() && empty.getShakes().isEmpty(), "empty override clears maps");
		CameraNetwork.replaceServerData(null, null);
		CameraNetwork.DataMessage nullEmpty = CameraNetwork.currentDataMessage();
		check(nullEmpty.getRevision() == baseRevision + 3L, "null maps increment revision");
		check(nullEmpty.getTracks().isEmpty() && nullEmpty.getShakes().isEmpty(), "null maps become empty override");
		CameraNetwork.resetServer();
		CameraNetwork.DataMessage reset = CameraNetwork.currentDataMessage();
		check(reset.getTracks().isEmpty() && reset.getShakes().isEmpty(), "reset clears server maps");
		check(reset.getRevision() >= nullEmpty.getRevision(), "reset keeps monotonic revision");
		CameraNetwork.replaceServerData(Map.of(), Map.of());
		check(CameraNetwork.currentDataMessage().getRevision() == nullEmpty.getRevision() + 1L,
				"revision continues after reset");
		long thirdCue = CameraNetwork.nextCueSequence();
		check(thirdCue > secondCue, "cue sequence continues after reset");
		testSanitizeBoundaries();
	}

	private static void testSanitizeBoundaries() {
		Map<ResourceLocation, JsonObject> mixed = new LinkedHashMap<>();
		mixed.put(ResourceLocation.fromNamespaceAndPath("motion_value", "valid"), json("{\"ok\":true}"));
		mixed.put(null, json("{}"));
		mixed.put(ResourceLocation.fromNamespaceAndPath("motion_value", "null_json"), null);
		mixed.put(ResourceLocation.fromNamespaceAndPath("motion_value", "oversized"),
				jsonWithLength(CameraNetwork.MAX_JSON_CHARS + 1));
		CameraNetwork.replaceServerData(mixed, Map.of());
		CameraNetwork.DataMessage clean = CameraNetwork.currentDataMessage();
		check(clean.getTracks().size() == 1 && clean.getTracks().containsKey(
				ResourceLocation.fromNamespaceAndPath("motion_value", "valid")), "sanitize keeps valid entries only");
		Map<ResourceLocation, JsonObject> many = new LinkedHashMap<>();
		for (int index = 0; index <= CameraNetwork.MAX_DATA_ENTRIES; index++) {
			many.put(ResourceLocation.fromNamespaceAndPath("motion_value", "many_" + index), json("{}"));
		}
		CameraNetwork.replaceServerData(many, Map.of());
		check(CameraNetwork.currentDataMessage().getTracks().size() == CameraNetwork.MAX_DATA_ENTRIES,
				"sanitize caps entry count");
		Map<ResourceLocation, JsonObject> overTotal = new LinkedHashMap<>();
		int count = CameraNetwork.MAX_TOTAL_JSON_CHARS / CameraNetwork.MAX_JSON_CHARS;
		for (int index = 0; index <= count; index++) {
			overTotal.put(ResourceLocation.fromNamespaceAndPath("motion_value", "total_" + index),
					jsonWithLength(CameraNetwork.MAX_JSON_CHARS));
		}
		Map<ResourceLocation, JsonObject> extraShake = new LinkedHashMap<>();
		extraShake.put(ResourceLocation.fromNamespaceAndPath("motion_value", "shake_extra"), json("{}"));
		CameraNetwork.replaceServerData(overTotal, extraShake);
		CameraNetwork.DataMessage capped = CameraNetwork.currentDataMessage();
		check(capped.getTracks().size() == count, "sanitize caps total JSON budget");
		check(capped.getShakes().isEmpty(), "sanitize shares total JSON budget");
		CameraNetwork.replaceServerData(Map.of(), Map.of());
	}

	private static FriendlyByteBuf rawCue(long sequence, String source, String preset, double x, double y,
			double z, double strength, int impactByte) {
		FriendlyByteBuf buffer = newBuffer();
		buffer.writeLong(sequence);
		writeRawUtf(buffer, source);
		writeRawUtf(buffer, preset);
		buffer.writeDouble(x);
		buffer.writeDouble(y);
		buffer.writeDouble(z);
		buffer.writeDouble(strength);
		buffer.writeByte(impactByte);
		return buffer;
	}

	private static FriendlyByteBuf rawData(long revision, String[][] tracks, String[][] shakes) {
		FriendlyByteBuf buffer = newBuffer();
		buffer.writeLong(revision);
		writeRawEntries(buffer, tracks);
		writeRawEntries(buffer, shakes);
		return buffer;
	}

	private static void writeRawEntries(FriendlyByteBuf buffer, String[][] entries) {
		buffer.writeVarInt(entries.length);
		for (String[] entry : entries) {
			writeRawUtf(buffer, entry[0]);
			writeRawUtf(buffer, entry[1]);
		}
	}

	private static void writeRawUtf(FriendlyByteBuf buffer, String text) {
		byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		buffer.writeVarInt(bytes.length);
		buffer.writeBytes(bytes);
	}

	private static JsonObject json(String text) {
		return JsonParser.parseString(text).getAsJsonObject();
	}

	private static JsonObject jsonWithLength(int length) {
		JsonObject object = new JsonObject();
		object.addProperty("p", "");
		int padding = length - GSON.toJson(object).length();
		if (padding < 0) {
			throw new IllegalArgumentException("JSON length too short: " + length);
		}
		object.addProperty("p", "x".repeat(padding));
		return object;
	}

	private static ResourceLocation paddedId(int length) {
		String namespace = "motion_value:";
		if (length <= namespace.length()) {
			throw new IllegalArgumentException("id length too short");
		}
		return ResourceLocation.fromNamespaceAndPath("motion_value", "a".repeat(length - namespace.length()));
	}

	private static FriendlyByteBuf newBuffer() {
		return new FriendlyByteBuf(Unpooled.buffer());
	}

	private static void expectIllegalArgument(String message, Runnable action) {
		boolean thrown = false;
		try {
			action.run();
		} catch (IllegalArgumentException expected) {
			thrown = true;
		}
		check(thrown, message);
	}

	private static void expectRuntime(String message, Runnable action) {
		boolean thrown = false;
		try {
			action.run();
		} catch (RuntimeException expected) {
			thrown = true;
		}
		check(thrown, message);
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}