package dev.celestiacraft.motion_value.common.network;

import dev.celestiacraft.motion_value.api.feedback.HitFeedback;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import top.matcha.somatics.api.damage.DamageResultFlags;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class FeedbackNetworkTest {
	private static int checks;

	public static void main(String[] args) {
		testRoundTripFull();
		testRoundTripMinimal();
		testMalformedFrame();
		testFractionalDamageTransport();
		testEncodeLimits();
		testDecodeValidation();
		System.out.println("FeedbackNetwork checks passed: " + checks);
	}

	private static void testRoundTripFull() {
		List<HitFeedback.Channel> channels = new ArrayList<>();
		channels.add(new HitFeedback.Channel(id("slash"), 11));
		channels.add(new HitFeedback.Channel(id("blunt"), 0));
		Set<ResourceLocation> flags = new LinkedHashSet<>();
		flags.add(DamageResultFlags.DEFLECTED);
		flags.add(DamageResultFlags.SHIELDED);
		HitFeedback source = new HitFeedback(7L, 9L, 123, id("head"), -1,
				new Vec3(1.25D, -2.5D, 3.75D), 1.25F, id("motion_value:boosted_critical"), true,
				id("style_custom"), channels, flags);
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		FeedbackNetwork.writeFeedback(buffer, source);
		check(buffer.readableBytes() > 0, "encoded bytes present");
		HitFeedback decoded = FeedbackNetwork.readFeedback(buffer);
		check(decoded.getEpoch() == 7L, "epoch roundtrip");
		check(decoded.getSequence() == 9L, "sequence roundtrip");
		check(decoded.getTargetEntityId() == 123, "target id roundtrip");
		check(id("head").equals(decoded.getPartId()), "part id roundtrip");
		check(decoded.getBoxIndex() == -1, "box index roundtrip");
		check(decoded.getHitPosition().equals(new Vec3(1.25D, -2.5D, 3.75D)), "position roundtrip");
		check(Float.floatToIntBits(decoded.getFinalDamage()) == Float.floatToIntBits(1.25F),
				"float final damage exact roundtrip");
		check(id("motion_value:boosted_critical").equals(decoded.getCriticalKind()), "critical roundtrip");
		check(decoded.isWeakPoint(), "weak point roundtrip");
		check(id("style_custom").equals(decoded.getStyleId()), "style roundtrip");
		check(decoded.getChannels().size() == 2, "channel count roundtrip");
		check(id("slash").equals(decoded.getChannels().get(0).getChannelId()), "channel first id");
		check(decoded.getChannels().get(0).getFinalDamage() == 11, "channel first int damage");
		check(id("blunt").equals(decoded.getChannels().get(1).getChannelId()), "channel second id");
		check(decoded.getChannels().get(1).getFinalDamage() == 0, "channel second zero int damage");
		check(decoded.getFlags().contains(DamageResultFlags.DEFLECTED), "flag deflected roundtrip");
		check(decoded.getFlags().contains(DamageResultFlags.SHIELDED), "flag shielded roundtrip");
		check(decoded.getFlags().size() == 2, "flags size roundtrip");
	}

	private static void testMalformedFrame() {
		HitFeedback sample = new HitFeedback(1L, 1L, 2, null, -1, Vec3.ZERO, 1.25F,
				id("motion_value:normal"), false, null, List.of(), Set.of());
		FriendlyByteBuf valid = new FriendlyByteBuf(Unpooled.buffer());
		FeedbackNetwork.writeFeedback(valid, sample);
		FriendlyByteBuf trailing = new FriendlyByteBuf(valid.copy());
		trailing.writeByte(0);
		expectIllegalArgument(() -> {
			FeedbackNetwork.readFeedback(trailing);
		}, "trailing bytes");
		valid.setLong(8, 0L);
		expectIllegalArgument(() -> {
			FeedbackNetwork.readFeedback(valid);
		}, "zero sequence");
	}

	private static void testRoundTripMinimal() {
		HitFeedback source = new HitFeedback(Long.MAX_VALUE, 1L, 1, null, 0, Vec3.ZERO, 0.0F,
				id("motion_value:normal"), false, null, List.of(), Set.of());
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		FeedbackNetwork.writeFeedback(buffer, source);
		HitFeedback decoded = FeedbackNetwork.readFeedback(buffer);
		check(decoded.getEpoch() == Long.MAX_VALUE, "large epoch roundtrip");
		check(decoded.getPartId() == null, "null part id roundtrip");
		check(decoded.getStyleId() == null, "null style id roundtrip");
		check(Float.floatToIntBits(decoded.getFinalDamage()) == Float.floatToIntBits(0.0F), "zero damage exact");
		check(decoded.getChannels().isEmpty(), "empty channels roundtrip");
		check(decoded.getFlags().isEmpty(), "empty flags roundtrip");
		check(decoded.getHitPosition().equals(Vec3.ZERO), "zero position roundtrip");
	}

	private static void testFractionalDamageTransport() {
		float[] values = {1.25F, 0.5F, 12.75F, 100.125F};
		for (float value : values) {
			HitFeedback source = new HitFeedback(2L, 3L, 8, null, 4, new Vec3(0.1D, 0.2D, 0.3D), value,
					id("motion_value:critical"), true, null, List.of(new HitFeedback.Channel(id("slash"), 4)),
					Set.of());
			FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
			FeedbackNetwork.writeFeedback(buffer, source);
			HitFeedback decoded = FeedbackNetwork.readFeedback(buffer);
			check(Float.floatToIntBits(decoded.getFinalDamage()) == Float.floatToIntBits(value),
					"fractional float preserved: " + value);
			check(decoded.getChannels().get(0).getFinalDamage() == 4, "channel int stays int: " + value);
		}
	}

	private static void testEncodeLimits() {
		List<HitFeedback.Channel> channels = new ArrayList<>();
		for (int index = 0; index < 65; index++) {
			channels.add(new HitFeedback.Channel(id("c" + index), index));
		}
		final HitFeedback tooManyChannels = new HitFeedback(1L, 1L, 1, null, -1, Vec3.ZERO, 1.0F,
				id("motion_value:normal"), false, null, channels, Set.of());
		expectIllegalArgument(new Runnable() {
			@Override
			public void run() {
				FeedbackNetwork.writeFeedback(new FriendlyByteBuf(Unpooled.buffer()), tooManyChannels);
			}
		}, "channel count limit");
		Set<ResourceLocation> flags = new LinkedHashSet<>();
		for (int index = 0; index < 65; index++) {
			flags.add(id("f" + index));
		}
		final HitFeedback tooManyFlags = new HitFeedback(1L, 1L, 1, null, -1, Vec3.ZERO, 1.0F,
				id("motion_value:normal"), false, null, List.of(), flags);
		expectIllegalArgument(new Runnable() {
			@Override
			public void run() {
				FeedbackNetwork.writeFeedback(new FriendlyByteBuf(Unpooled.buffer()), tooManyFlags);
			}
		}, "flag count limit");
		StringBuilder longPath = new StringBuilder();
		for (int index = 0; index < 300; index++) {
			longPath.append('a');
		}
		final ResourceLocation longId = ResourceLocation.fromNamespaceAndPath("motion_value", longPath.toString());
		final HitFeedback longIdFeedback = new HitFeedback(1L, 1L, 1, longId, -1, Vec3.ZERO, 1.0F,
				id("motion_value:normal"), false, null, List.of(), Set.of());
		expectIllegalArgument(new Runnable() {
			@Override
			public void run() {
				FeedbackNetwork.writeFeedback(new FriendlyByteBuf(Unpooled.buffer()), longIdFeedback);
			}
		}, "resource id length limit");
	}

	private static void testDecodeValidation() {
		FriendlyByteBuf channelCount = prefix(0.0D, 1.0F);
		channelCount.writeVarInt(65);
		expectIllegalArgument(new Runnable() {
			@Override
			public void run() {
				FeedbackNetwork.readFeedback(channelCount);
			}
		}, "decoded channel count limit");
		FriendlyByteBuf flagCount = prefix(0.0D, 1.0F);
		flagCount.writeVarInt(0);
		flagCount.writeVarInt(65);
		expectIllegalArgument(new Runnable() {
			@Override
			public void run() {
				FeedbackNetwork.readFeedback(flagCount);
			}
		}, "decoded flag count limit");
		FriendlyByteBuf badIdBuffer = new FriendlyByteBuf(Unpooled.buffer());
		writePrefix(badIdBuffer, 0.0D, 1.0F);
		badIdBuffer.writeUtf("bad id!", 256);
		expectIllegalArgument(new Runnable() {
			@Override
			public void run() {
				FeedbackNetwork.readFeedback(badIdBuffer);
			}
		}, "invalid critical id");
		final FriendlyByteBuf nan = prefix(0.0D, Float.NaN);
		expectIllegalArgument(new Runnable() {
			@Override
			public void run() {
				FeedbackNetwork.readFeedback(nan);
			}
		}, "NaN damage rejected");
		final FriendlyByteBuf negative = prefix(0.0D, -0.25F);
		expectIllegalArgument(new Runnable() {
			@Override
			public void run() {
				FeedbackNetwork.readFeedback(negative);
			}
		}, "negative damage rejected");
		final FriendlyByteBuf infinitePos = prefix(Double.POSITIVE_INFINITY, 1.0F);
		expectIllegalArgument(new Runnable() {
			@Override
			public void run() {
				FeedbackNetwork.readFeedback(infinitePos);
			}
		}, "non-finite position rejected");
	}

	private static FriendlyByteBuf prefix(double x, float finalDamage) {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		writePrefix(buffer, x, finalDamage);
		return buffer;
	}

	private static void writePrefix(FriendlyByteBuf buffer, double x, float finalDamage) {
		buffer.writeLong(1L);
		buffer.writeLong(1L);
		buffer.writeVarInt(5);
		buffer.writeBoolean(false);
		buffer.writeVarInt(-1);
		buffer.writeDouble(x);
		buffer.writeDouble(0.0D);
		buffer.writeDouble(0.0D);
		buffer.writeFloat(finalDamage);
		buffer.writeUtf("motion_value:normal", 256);
		buffer.writeBoolean(false);
		buffer.writeBoolean(false);
	}

	private static ResourceLocation id(String path) {
		ResourceLocation parsed = ResourceLocation.tryParse(path);
		if (parsed != null) {
			return parsed;
		}
		return ResourceLocation.fromNamespaceAndPath("test", path);
	}

	private static void expectIllegalArgument(Runnable action, String label) {
		try {
			action.run();
		} catch (RuntimeException exception) {
			checks++;
			return;
		}
		throw new AssertionError("Expected decode/encode rejection: " + label);
	}

	private static void check(boolean ok, String label) {
		if (!ok) {
			throw new AssertionError(label);
		}
		checks++;
	}
}