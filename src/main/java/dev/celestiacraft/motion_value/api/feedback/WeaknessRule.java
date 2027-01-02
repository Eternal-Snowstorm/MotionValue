package dev.celestiacraft.motion_value.api.feedback;

import lombok.Getter;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.api.damage.ChannelReceipt;
import top.matcha.somatics.api.damage.DamageChannelDefinition;
import top.matcha.somatics.api.damage.DamageChannelEntry;
import top.matcha.somatics.api.damage.DamageChannelKind;
import top.matcha.somatics.api.damage.DamageChannelRegistry;
import top.matcha.somatics.api.damage.DamageFlag;
import top.matcha.somatics.api.damage.DamagePacket;
import top.matcha.somatics.api.damage.HitReceipt;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

public class WeaknessRule {
	@Getter
	private final ResourceLocation id;
	@Getter
	private final int thresholdPercent;
	private final Predicate<ResourceLocation> channelPredicate;

	// 校验名称, 通道谓词与肉质阈值
	public WeaknessRule(ResourceLocation id, Predicate<ResourceLocation> channelPredicate, int thresholdPercent) {
		this.id = Objects.requireNonNull(id, "id");
		this.channelPredicate = Objects.requireNonNull(channelPredicate, "channelPredicate");
		if (thresholdPercent < 0 || thresholdPercent > 100) {
			throw new IllegalArgumentException("Weakness threshold out of range: " + thresholdPercent);
		}
		this.thresholdPercent = thresholdPercent;
	}

	// 判断规则是否关心指定通道
	public boolean acceptsChannel(@Nullable ResourceLocation channelId) {
		return channelId != null && channelPredicate.test(channelId);
	}

	// 只读回执肉质快照判定本次命中是否为弱点
	public boolean evaluate(@Nullable DamagePacket packet, @Nullable HitReceipt receipt) {
		if (packet == null || receipt == null) {
			return false;
		}
		DamageChannelEntry primary = primaryChannel(packet);
		if (primary == null) {
			return false;
		}
		Map<ResourceLocation, ChannelReceipt> results = receipt.channels();
		if (results == null) {
			return false;
		}
		ChannelReceipt result = results.get(primary.channelId());
		if (result == null || ignoresHitzone(result)) {
			return false;
		}
		int hitzone = result.hitzonePercent();
		return hitzone >= 0 && hitzone >= thresholdPercent;
	}

	// 按伤害取符合条件的物理主通道
	@Nullable
	private DamageChannelEntry primaryChannel(DamagePacket packet) {
		List<DamageChannelEntry> entries = packet.channels();
		if (entries == null || entries.isEmpty()) {
			return null;
		}
		DamageChannelEntry selected = null;
		for (DamageChannelEntry entry : entries) {
			if (!eligible(entry)) {
				continue;
			}
			if (selected == null || entry.rawDamage() > selected.rawDamage()) {
				selected = entry;
			}
		}
		return selected;
	}

	// 排除属性, 忽略肉质与不在谓词内的通道
	private boolean eligible(@Nullable DamageChannelEntry entry) {
		if (entry == null || entry.channelId() == null) {
			return false;
		}
		if (!acceptsChannel(entry.channelId())) {
			return false;
		}
		if (entry.effectiveElementId() != null) {
			return false;
		}
		if (entry.flags() != null && entry.flags().contains(DamageFlag.IGNORE_HITZONE)) {
			return false;
		}
		Optional<DamageChannelDefinition> definition = DamageChannelRegistry.get(entry.channelId());
		if (definition.isPresent() && definition.get().kind() != DamageChannelKind.PHYSICAL) {
			return false;
		}
		return Float.isFinite(entry.rawDamage()) && entry.rawDamage() >= 0.0F;
	}

	// 检查回执通道是否标记忽略肉质
	private static boolean ignoresHitzone(ChannelReceipt result) {
		return result.flags() != null && result.flags().contains(DamageFlag.IGNORE_HITZONE);
	}
}