package dev.celestiacraft.motion_value.common.network;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.client.CameraNetworkClient;
import lombok.Getter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class CameraNetwork {
	private static final String VERSION = "1";
	private static final Gson GSON = new Gson();
	private static final Object LOCK = new Object();
	static final int MAX_ID_LENGTH = 256;
	static final int MAX_DATA_ENTRIES = 256;
	static final int MAX_JSON_CHARS = 32768;
	static final int MAX_TOTAL_JSON_CHARS = 131072;
	private static SimpleChannel channel;
	private static boolean registered;
	private static long cueSequence;
	private static long dataRevision;
	private static Map<ResourceLocation, JsonObject> serverTracks = Map.of();
	private static Map<ResourceLocation, JsonObject> serverShakes = Map.of();

	private CameraNetwork() {
	}

	// 幂等注册相机提示与数据同步通道
	public static synchronized void register() {
		if (registered) {
			return;
		}
		registered = true;
		SimpleChannel simple = channel();
		simple.messageBuilder(CueMessage.class, 0, NetworkDirection.PLAY_TO_CLIENT)
				.encoder((message, buffer) -> {
					writeCue(buffer, message);
				}).decoder((buffer) -> {
					return readCue(buffer);
				}).consumerMainThread((message, context) -> {
					CameraNetworkClient.acceptCue(message.getSequence(), message.getSource(), message.getPreset(),
							message.getOrigin(), message.getStrength(), message.isImpact());
				}).add();
		simple.messageBuilder(DataMessage.class, 1, NetworkDirection.PLAY_TO_CLIENT)
				.encoder((message, buffer) -> {
					writeData(buffer, message);
				}).decoder((buffer) -> {
					return readData(buffer);
				}).consumerMainThread((message, context) -> {
					CameraNetworkClient.acceptData(message.getRevision(), message.getTracks(), message.getShakes());
				}).add();
	}

	// 向指定世界范围内的玩家发送相机语义提示
	public static void send(ServerLevel level, Vec3 origin, double radius, ResourceLocation source,
			ResourceLocation preset, double strength, boolean impact) {
		if (!registered || level == null || origin == null) {
			return;
		}
		if (!Double.isFinite(radius) || radius < 0.0D || !isValidCue(source, preset, origin, strength)) {
			return;
		}
		double radiusSqr = radius * radius;
		List<ServerPlayer> recipients = new ArrayList<>();
		for (ServerPlayer player : level.players()) {
			if (player == null) {
				continue;
			}
			if (player.position().distanceToSqr(origin) <= radiusSqr) {
				recipients.add(player);
			}
		}
		for (ServerPlayer player : recipients) {
			send(player, origin, source, preset, strength, impact);
		}
	}

	// 向指定玩家发送一条相机语义提示
	public static void send(ServerPlayer player, Vec3 origin, ResourceLocation source, ResourceLocation preset,
			double strength, boolean impact) {
		if (!registered || player == null || !isValidCue(source, preset, origin, strength)) {
			return;
		}
		try {
			long sequence = nextCueSequence();
			channel().send(PacketDistributor.PLAYER.with(() -> {
				return player;
			}), new CueMessage(sequence, source, preset, origin, strength, impact));
		} catch (RuntimeException error) {
			MotionValue.LOGGER.warn("Failed to send camera cue", error);
		}
	}

	// 服务端原子替换相机 JSON 快照
	public static void replaceServerData(@Nullable Map<ResourceLocation, JsonObject> tracks,
			@Nullable Map<ResourceLocation, JsonObject> shakes) {
		synchronized (LOCK) {
			dataRevision++;
			if (dataRevision <= 0L) {
				dataRevision = 1L;
			}
			int[] remainingChars = new int[] { MAX_TOTAL_JSON_CHARS };
			serverTracks = sanitizeMap(tracks, "tracks", remainingChars);
			serverShakes = sanitizeMap(shakes, "shakes", remainingChars);
		}
	}

	// 向指定玩家发送当前原始相机数据快照
	public static void sendServerData(ServerPlayer player) {
		if (!registered || player == null) {
			return;
		}
		DataMessage message;
		synchronized (LOCK) {
			message = new DataMessage(dataRevision, serverTracks, serverShakes);
		}
		sendDataMessage(player, message);
	}

	// 清空服务端相机数据快照但保留单调计数
	public static void resetServer() {
		synchronized (LOCK) {
			serverTracks = Map.of();
			serverShakes = Map.of();
		}
	}

	// 发送单条原始相机数据消息并吞掉发送异常
	private static void sendDataMessage(ServerPlayer player, DataMessage message) {
		try {
			channel().send(PacketDistributor.PLAYER.with(() -> {
				return player;
			}), message);
		} catch (RuntimeException error) {
			MotionValue.LOGGER.warn("Failed to sync camera data", error);
		}
	}

	// 清理并复制服务端原始相机对象映射
	static Map<ResourceLocation, JsonObject> sanitizeMap(@Nullable Map<ResourceLocation, JsonObject> source,
			String label, int[] remainingChars) {
		Map<ResourceLocation, JsonObject> result = new LinkedHashMap<>();
		if (source == null) {
			return Collections.unmodifiableMap(result);
		}
		for (Map.Entry<ResourceLocation, JsonObject> entry : source.entrySet()) {
			ResourceLocation id = entry.getKey();
			JsonObject json = entry.getValue();
			if (id == null || json == null || !isValidId(id)) {
				MotionValue.LOGGER.error("Skipping invalid camera {} entry", label);
				continue;
			}
			if (result.size() >= MAX_DATA_ENTRIES) {
				MotionValue.LOGGER.error("Camera {} exceeds entry limit {}", label, Integer.valueOf(MAX_DATA_ENTRIES));
				break;
			}
			String serialized;
			try {
				serialized = GSON.toJson(json);
			} catch (RuntimeException error) {
				MotionValue.LOGGER.error("Failed to serialize camera {} entry {}", label, id, error);
				continue;
			}
			if (serialized.length() > MAX_JSON_CHARS || serialized.length() > remainingChars[0]) {
				MotionValue.LOGGER.error("Skipping oversized camera {} entry {}", label, id);
				continue;
			}
			JsonObject copy;
			try {
				copy = JsonParser.parseString(serialized).getAsJsonObject();
			} catch (RuntimeException error) {
				MotionValue.LOGGER.error("Failed to copy camera {} entry {}", label, id, error);
				continue;
			}
			remainingChars[0] -= serialized.length();
			result.put(id, copy);
		}
		return Collections.unmodifiableMap(result);
	}

	// 分配单调递增的相机提示序号
	static long nextCueSequence() {
		synchronized (LOCK) {
			cueSequence++;
			if (cueSequence <= 0L) {
				cueSequence = 1L;
			}
			return cueSequence;
		}
	}

	// 读取当前服务端数据版本
	static long currentRevision() {
		synchronized (LOCK) {
			return dataRevision;
		}
	}

	// 读取当前服务端提示序号
	static long currentCueSequence() {
		synchronized (LOCK) {
			return cueSequence;
		}
	}

	// 构造当前服务端数据快照消息
	static DataMessage currentDataMessage() {
		synchronized (LOCK) {
			return new DataMessage(dataRevision, serverTracks, serverShakes);
		}
	}

	// 惰性创建相机网络通道
	private static synchronized SimpleChannel channel() {
		if (channel == null) {
			channel = NetworkRegistry.newSimpleChannel(MotionValue.loadResource("camera"), () -> {
				return VERSION;
			}, VERSION::equals, VERSION::equals);
		}
		return channel;
	}

	// 校验相机提示参数是否可被接受
	private static boolean isValidCue(@Nullable ResourceLocation source, @Nullable ResourceLocation preset,
			@Nullable Vec3 origin, double strength) {
		return isValidId(source) && isValidId(preset) && isFinite(origin) && Double.isFinite(strength);
	}

	// 校验资源位置非空且长度受限
	private static boolean isValidId(@Nullable ResourceLocation id) {
		return id != null && id.toString().length() <= MAX_ID_LENGTH;
	}

	// 判断向量坐标是否全部有限
	private static boolean isFinite(@Nullable Vec3 position) {
		if (position == null) {
			return false;
		}
		return Double.isFinite(position.x) && Double.isFinite(position.y) && Double.isFinite(position.z);
	}

	// 编码相机提示消息并校验边界
	static void writeCue(FriendlyByteBuf buffer, @Nullable CueMessage message) {
		if (buffer == null || message == null) {
			throw new IllegalArgumentException("Camera cue is incomplete");
		}
		if (message.getSequence() <= 0L) {
			throw new IllegalArgumentException("Invalid camera cue sequence: " + message.getSequence());
		}
		if (!isValidCue(message.getSource(), message.getPreset(), message.getOrigin(), message.getStrength())) {
			throw new IllegalArgumentException("Invalid camera cue fields");
		}
		Vec3 origin = message.getOrigin();
		buffer.writeLong(message.getSequence());
		writeId(buffer, message.getSource(), "source");
		writeId(buffer, message.getPreset(), "preset");
		buffer.writeDouble(origin.x);
		buffer.writeDouble(origin.y);
		buffer.writeDouble(origin.z);
		buffer.writeDouble(message.getStrength());
		buffer.writeBoolean(message.isImpact());
	}

	// 解码相机提示消息并拒绝异常载荷
	static CueMessage readCue(FriendlyByteBuf buffer) {
		if (buffer == null) {
			throw new IllegalArgumentException("Camera cue buffer is null");
		}
		long sequence = buffer.readLong();
		if (sequence <= 0L) {
			throw new IllegalArgumentException("Invalid camera cue sequence: " + sequence);
		}
		ResourceLocation source = readId(buffer, "source");
		ResourceLocation preset = readId(buffer, "preset");
		double x = buffer.readDouble();
		double y = buffer.readDouble();
		double z = buffer.readDouble();
		double strength = buffer.readDouble();
		boolean impact = readStrictBoolean(buffer);
		if (buffer.isReadable()) {
			throw new IllegalArgumentException("Trailing camera cue data");
		}
		Vec3 origin = new Vec3(x, y, z);
		if (!isValidCue(source, preset, origin, strength)) {
			throw new IllegalArgumentException("Invalid camera cue fields");
		}
		return new CueMessage(sequence, source, preset, origin, strength, impact);
	}

	// 编码相机数据快照并校验数量与体积
	static void writeData(FriendlyByteBuf buffer, @Nullable DataMessage message) {
		if (buffer == null || message == null) {
			throw new IllegalArgumentException("Camera data is incomplete");
		}
		if (message.getRevision() < 0L) {
			throw new IllegalArgumentException("Invalid camera data revision: " + message.getRevision());
		}
		int[] remaining = new int[] { MAX_TOTAL_JSON_CHARS };
		Map<ResourceLocation, String> tracks = encodeEntries(message.getTracks(), "tracks", remaining);
		Map<ResourceLocation, String> shakes = encodeEntries(message.getShakes(), "shakes", remaining);
		buffer.writeLong(message.getRevision());
		writeEncodedEntries(buffer, tracks);
		writeEncodedEntries(buffer, shakes);
	}

	// 解码相机数据快照并拒绝畸形 JSON
	static DataMessage readData(FriendlyByteBuf buffer) {
		if (buffer == null) {
			throw new IllegalArgumentException("Camera data buffer is null");
		}
		long revision = buffer.readLong();
		if (revision < 0L) {
			throw new IllegalArgumentException("Invalid camera data revision: " + revision);
		}
		int[] remaining = new int[] { MAX_TOTAL_JSON_CHARS };
		Map<ResourceLocation, JsonObject> tracks = readEntries(buffer, "tracks", remaining);
		Map<ResourceLocation, JsonObject> shakes = readEntries(buffer, "shakes", remaining);
		if (buffer.isReadable()) {
			throw new IllegalArgumentException("Trailing camera data");
		}
		return new DataMessage(revision, tracks, shakes);
	}

	// 序列化并校验一类相机对象条目
	private static Map<ResourceLocation, String> encodeEntries(@Nullable Map<ResourceLocation, JsonObject> source,
			String label, int[] remaining) {
		if (source == null || source.size() > MAX_DATA_ENTRIES) {
			throw new IllegalArgumentException("Invalid camera " + label + " entry count");
		}
		Map<ResourceLocation, String> encoded = new LinkedHashMap<>();
		for (Map.Entry<ResourceLocation, JsonObject> entry : source.entrySet()) {
			ResourceLocation id = entry.getKey();
			JsonObject json = entry.getValue();
			if (!isValidId(id) || json == null) {
				throw new IllegalArgumentException("Invalid camera " + label + " entry");
			}
			String text;
			try {
				text = GSON.toJson(json);
			} catch (RuntimeException error) {
				throw new IllegalArgumentException("Failed to encode camera " + label + " JSON", error);
			}
			if (text.length() > MAX_JSON_CHARS || text.length() > remaining[0]) {
				throw new IllegalArgumentException("Camera " + label + " JSON exceeds limit");
			}
			remaining[0] -= text.length();
			encoded.put(id, text);
		}
		return encoded;
	}

	// 写入已序列化的相机条目映射
	private static void writeEncodedEntries(FriendlyByteBuf buffer, Map<ResourceLocation, String> encoded) {
		buffer.writeVarInt(encoded.size());
		for (Map.Entry<ResourceLocation, String> entry : encoded.entrySet()) {
			writeId(buffer, entry.getKey(), "entry");
			buffer.writeUtf(entry.getValue(), MAX_JSON_CHARS);
		}
	}

	// 读取并校验一类相机原始对象映射
	private static Map<ResourceLocation, JsonObject> readEntries(FriendlyByteBuf buffer, String label,
			int[] remaining) {
		int count = buffer.readVarInt();
		if (count < 0 || count > MAX_DATA_ENTRIES) {
			throw new IllegalArgumentException("Invalid camera " + label + " count: " + count);
		}
		Map<ResourceLocation, JsonObject> result = new LinkedHashMap<>();
		for (int index = 0; index < count; index++) {
			ResourceLocation id = readId(buffer, label);
			if (result.containsKey(id)) {
				throw new IllegalArgumentException("Duplicate camera " + label + " id: " + id);
			}
			String text = buffer.readUtf(MAX_JSON_CHARS);
			if (text.isEmpty() || text.length() > MAX_JSON_CHARS || text.length() > remaining[0]) {
				throw new IllegalArgumentException("Camera " + label + " JSON exceeds limit");
			}
			JsonElement element;
			try {
				element = JsonParser.parseString(text);
			} catch (RuntimeException error) {
				throw new IllegalArgumentException("Invalid camera " + label + " JSON", error);
			}
			if (!element.isJsonObject()) {
				throw new IllegalArgumentException("Camera " + label + " JSON must be an object");
			}
			remaining[0] -= text.length();
			result.put(id, element.getAsJsonObject());
		}
		return Collections.unmodifiableMap(result);
	}

	// 写入非空且长度受限的资源位置
	private static void writeId(FriendlyByteBuf buffer, @Nullable ResourceLocation id, String label) {
		if (!isValidId(id)) {
			throw new IllegalArgumentException("Camera " + label + " id is invalid");
		}
		buffer.writeUtf(id.toString(), MAX_ID_LENGTH);
	}

	// 读取并解析长度受限的资源位置
	private static ResourceLocation readId(FriendlyByteBuf buffer, String label) {
		String value = buffer.readUtf(MAX_ID_LENGTH);
		if (value.isEmpty() || value.length() > MAX_ID_LENGTH) {
			throw new IllegalArgumentException("Invalid camera " + label + " id length");
		}
		ResourceLocation id = ResourceLocation.tryParse(value);
		if (id == null) {
			throw new IllegalArgumentException("Invalid camera " + label + " id: " + value);
		}
		return id;
	}

	// 严格读取仅允许零或一的布尔字节
	private static boolean readStrictBoolean(FriendlyByteBuf buffer) {
		int value = buffer.readUnsignedByte();
		if (value > 1) {
			throw new IllegalArgumentException("Invalid camera cue boolean");
		}
		return value == 1;
	}

	@Getter
	static class CueMessage {
		private final long sequence;
		private final ResourceLocation source;
		private final ResourceLocation preset;
		private final Vec3 origin;
		private final double strength;
		private final boolean impact;

		// 保存一条相机语义提示载荷
		CueMessage(long sequence, ResourceLocation source, ResourceLocation preset, Vec3 origin,
				double strength, boolean impact) {
			this.sequence = sequence;
			this.source = source;
			this.preset = preset;
			this.origin = origin;
			this.strength = strength;
			this.impact = impact;
		}
	}

	@Getter
	static class DataMessage {
		private final long revision;
		private final Map<ResourceLocation, JsonObject> tracks;
		private final Map<ResourceLocation, JsonObject> shakes;

		// 保存完整相机原始对象快照
		DataMessage(long revision, Map<ResourceLocation, JsonObject> tracks,
				Map<ResourceLocation, JsonObject> shakes) {
			this.revision = revision;
			this.tracks = tracks;
			this.shakes = shakes;
		}
	}
}