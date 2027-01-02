package dev.celestiacraft.motion_value.api.feedback;

import lombok.Getter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public class HitFeedback {
	@Getter
	private final long epoch;
	@Getter
	private final long sequence;
	@Getter
	private final int targetEntityId;
	@Getter
	private final @Nullable ResourceLocation partId;
	@Getter
	private final int boxIndex;
	@Getter
	private final Vec3 hitPosition;
	@Getter
	private final float finalDamage;
	@Getter
	private final ResourceLocation criticalKind;
	@Getter
	private final boolean weakPoint;
	@Getter
	private final @Nullable ResourceLocation styleId;
	@Getter
	private final List<Channel> channels;
	@Getter
	private final Set<ResourceLocation> flags;

	// 固化反馈语义并复制集合保证不可变
	public HitFeedback(long epoch, long sequence, int targetEntityId, @Nullable ResourceLocation partId,
			int boxIndex, Vec3 hitPosition, float finalDamage, ResourceLocation criticalKind, boolean weakPoint,
			@Nullable ResourceLocation styleId, List<Channel> channels, Set<ResourceLocation> flags) {
		this.epoch = epoch;
		this.sequence = sequence;
		this.targetEntityId = targetEntityId;
		this.partId = partId;
		this.boxIndex = boxIndex;
		this.hitPosition = Objects.requireNonNull(hitPosition, "hitPosition");
		if (!Float.isFinite(finalDamage) || finalDamage < 0.0F) {
			throw new IllegalArgumentException("Invalid hit feedback final damage: " + finalDamage);
		}
		this.finalDamage = finalDamage;
		this.criticalKind = Objects.requireNonNull(criticalKind, "criticalKind");
		this.weakPoint = weakPoint;
		this.styleId = styleId;
		this.channels = channels == null ? List.of() : List.copyOf(channels);
		this.flags = flags == null ? Collections.emptySet()
				: Collections.unmodifiableSet(new LinkedHashSet<>(flags));
	}

	public static class Channel {
		@Getter
		private final ResourceLocation channelId;
		@Getter
		private final int finalDamage;

		// 保存单通道最终伤害结果
		public Channel(ResourceLocation channelId, int finalDamage) {
			this.channelId = Objects.requireNonNull(channelId, "channelId");
			this.finalDamage = finalDamage;
		}
	}
}