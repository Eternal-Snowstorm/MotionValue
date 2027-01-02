package dev.celestiacraft.motion_value.common.network;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.feedback.HitFeedback;
import dev.celestiacraft.motion_value.client.HitFeedbackClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class FeedbackNetwork {
	private static final String VERSION = "1";
	private static final int MAX_CHANNELS = 64;
	private static final int MAX_FLAGS = 64;
	private static final int MAX_ID_LENGTH = 256;
	private static SimpleChannel channel;
	private static boolean registered;

	private FeedbackNetwork() {
	}

	// 幂等注册命中反馈定向通道
	public static synchronized void register() {
		if (registered) {
			return;
		}
		registered = true;
		SimpleChannel simple = channel();
		simple.messageBuilder(FeedbackMessage.class, 0, NetworkDirection.PLAY_TO_CLIENT)
				.encoder((message, buffer) -> {
					writeFeedback(buffer, message.feedback);
				}).decoder((buffer) -> {
					return new FeedbackMessage(readFeedback(buffer));
				}).consumerMainThread((message, context) -> {
					HitFeedbackClient.accept(message.feedback);
				}).add();
	}

	// 向负责该次攻击的玩家发送语义反馈
	public static void send(@Nullable ServerPlayer player, @Nullable HitFeedback feedback) {
		if (!registered || player == null || feedback == null) {
			return;
		}
		try {
			channel().send(PacketDistributor.PLAYER.with(() -> {
				return player;
			}), new FeedbackMessage(feedback));
		} catch (RuntimeException exception) {
			MotionValue.LOGGER.warn("Failed to send hit feedback", exception);
		}
	}

	// 惰性创建命中反馈网络通道
	private static synchronized SimpleChannel channel() {
		if (channel == null) {
			channel = NetworkRegistry.newSimpleChannel(MotionValue.loadResource("hit_feedback"), () -> {
				return VERSION;
			}, VERSION::equals, VERSION::equals);
		}
		return channel;
	}

	// 编码完整命中反馈并校验长度上限
	static void writeFeedback(FriendlyByteBuf buffer, HitFeedback feedback) {
		buffer.writeLong(feedback.getEpoch());
		buffer.writeLong(feedback.getSequence());
		buffer.writeVarInt(feedback.getTargetEntityId());
		writeNullableId(buffer, feedback.getPartId());
		buffer.writeVarInt(feedback.getBoxIndex());
		Vec3 position = feedback.getHitPosition();
		buffer.writeDouble(position.x);
		buffer.writeDouble(position.y);
		buffer.writeDouble(position.z);
		float finalDamage = feedback.getFinalDamage();
		if (!Float.isFinite(finalDamage) || finalDamage < 0.0F) {
			throw new IllegalArgumentException("Invalid hit feedback final damage: " + finalDamage);
		}
		buffer.writeFloat(finalDamage);
		writeId(buffer, feedback.getCriticalKind());
		buffer.writeBoolean(feedback.isWeakPoint());
		writeNullableId(buffer, feedback.getStyleId());
		List<HitFeedback.Channel> channels = feedback.getChannels();
		if (channels.size() > MAX_CHANNELS) {
			throw new IllegalArgumentException("Too many hit feedback channels: " + channels.size());
		}
		buffer.writeVarInt(channels.size());
		for (HitFeedback.Channel entry : channels) {
			writeId(buffer, entry.getChannelId());
			buffer.writeVarInt(entry.getFinalDamage());
		}
		Set<ResourceLocation> flags = feedback.getFlags();
		if (flags.size() > MAX_FLAGS) {
			throw new IllegalArgumentException("Too many hit feedback flags: " + flags.size());
		}
		buffer.writeVarInt(flags.size());
		for (ResourceLocation flag : flags) {
			writeId(buffer, flag);
		}
	}

	// 解码命中反馈并拒绝超限或非法标记
	static HitFeedback readFeedback(FriendlyByteBuf buffer) {
		long epoch = buffer.readLong();
		long sequence = buffer.readLong();
		if (epoch <= 0L || sequence <= 0L) {
			throw new IllegalArgumentException("Invalid feedback ordering");
		}
		int targetEntityId = buffer.readVarInt();
		ResourceLocation partId = readNullableId(buffer);
		int boxIndex = buffer.readVarInt();
		double x = buffer.readDouble();
		double y = buffer.readDouble();
		double z = buffer.readDouble();
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
			throw new IllegalArgumentException("Invalid hit feedback position");
		}
		float finalDamage = buffer.readFloat();
		if (!Float.isFinite(finalDamage) || finalDamage < 0.0F) {
			throw new IllegalArgumentException("Invalid hit feedback final damage: " + finalDamage);
		}
		ResourceLocation criticalKind = readId(buffer);
		boolean weakPoint = readFlag(buffer);
		ResourceLocation styleId = readNullableId(buffer);
		int channelCount = readCount(buffer, MAX_CHANNELS, "channels");
		List<HitFeedback.Channel> channels = new ArrayList<>(channelCount);
		for (int index = 0; index < channelCount; index++) {
			ResourceLocation channelId = readId(buffer);
			int damage = buffer.readVarInt();
			if (damage < 0) {
				throw new IllegalArgumentException("Invalid channel damage");
			}
			channels.add(new HitFeedback.Channel(channelId, damage));
		}
		int flagCount = readCount(buffer, MAX_FLAGS, "flags");
		Set<ResourceLocation> flags = new LinkedHashSet<>();
		for (int index = 0; index < flagCount; index++) {
			flags.add(readId(buffer));
		}
		if (buffer.isReadable()) {
			throw new IllegalArgumentException("Trailing feedback data");
		}
		return new HitFeedback(epoch, sequence, targetEntityId, partId, boxIndex, new Vec3(x, y, z),
				finalDamage, criticalKind, weakPoint, styleId, channels, flags);
	}

	// 只接受标准布尔编码
	private static boolean readFlag(FriendlyByteBuf buffer) {
		int value = buffer.readUnsignedByte();
		if (value > 1) {
			throw new IllegalArgumentException("Invalid feedback boolean");
		}
		return value == 1;
	}

	private static int readCount(FriendlyByteBuf buffer, int max, String label) {
		int size = buffer.readVarInt();
		if (size < 0 || size > max) {
			throw new IllegalArgumentException("Invalid hit feedback " + label + " count: " + size);
		}
		return size;
	}

	// 写入非空且长度受限的资源位置
	private static void writeId(FriendlyByteBuf buffer, @Nullable ResourceLocation id) {
		if (id == null) {
			throw new IllegalArgumentException("Hit feedback resource location must not be null");
		}
		String value = id.toString();
		if (value.length() > MAX_ID_LENGTH) {
			throw new IllegalArgumentException("Hit feedback resource location too long: " + value.length());
		}
		buffer.writeUtf(value, MAX_ID_LENGTH);
	}

	// 写入可空资源位置
	private static void writeNullableId(FriendlyByteBuf buffer, @Nullable ResourceLocation id) {
		buffer.writeBoolean(id != null);
		if (id != null) {
			writeId(buffer, id);
		}
	}

	// 读取并解析合法资源位置
	private static ResourceLocation readId(FriendlyByteBuf buffer) {
		String value = buffer.readUtf(MAX_ID_LENGTH);
		ResourceLocation id = ResourceLocation.tryParse(value);
		if (id == null) {
			throw new IllegalArgumentException("Invalid hit feedback resource location: " + value);
		}
		return id;
	}

	// 读取可空资源位置
	@Nullable
	private static ResourceLocation readNullableId(FriendlyByteBuf buffer) {
		if (!readFlag(buffer)) {
			return null;
		}
		return readId(buffer);
	}

	private static class FeedbackMessage {
		private final HitFeedback feedback;

		// 承载单条语义反馈
		private FeedbackMessage(HitFeedback feedback) {
			this.feedback = feedback;
		}
	}
}