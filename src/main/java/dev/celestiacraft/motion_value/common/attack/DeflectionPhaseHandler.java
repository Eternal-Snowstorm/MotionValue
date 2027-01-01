package dev.celestiacraft.motion_value.common.attack;

import dev.celestiacraft.motion_value.api.attack.AttackContext;
import dev.celestiacraft.motion_value.api.attack.DeflectionRule;
import dev.celestiacraft.motion_value.api.attack.DeflectionRuleRegistry;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.api.damage.DamageFlag;
import top.matcha.somatics.api.damage.DamagePacket;
import top.matcha.somatics.api.damage.DamageResolutionPipeline;
import top.matcha.somatics.api.damage.DeflectionSpec;
import top.matcha.somatics.api.damage.ResolutionChannel;
import top.matcha.somatics.api.damage.ResolutionContext;
import top.matcha.somatics.api.damage.ResolutionStage;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public class DeflectionPhaseHandler {
	public static final int PRIORITY = 0;
	private static final AtomicBoolean REGISTERED = new AtomicBoolean(false);
	private static final ThreadLocal<Binding> CURRENT = new ThreadLocal<>();

	private DeflectionPhaseHandler() {
	}

	// 注册 SC 的弹刀阶段处理器, 重复调用幂等
	public static void register() {
		if (!REGISTERED.compareAndSet(false, true)) {
			return;
		}
		try {
			DamageResolutionPipeline.registerHandler(ResolutionStage.DEFLECTION, PRIORITY, DeflectionPhaseHandler::handle);
		} catch (RuntimeException exception) {
			REGISTERED.set(false);
			throw exception;
		}
	}

	// 绑定本次命中对应的招式上下文, 结束自动恢复上层
	static Scope enter(MoveDefinition move) {
		return enter(move, null);
	}

	// 实际结算仅允许绑定的原始伤害包进入弹刀判定
	public static Scope enter(MoveDefinition move, @Nullable AttackContext attack) {
		Objects.requireNonNull(move, "move");
		Binding previous = CURRENT.get();
		CURRENT.set(new Binding(move.getId(), move.getAttacker().getId(), attack));
		return new Scope(previous);
	}

	// SC 弹刀阶段入口: 读取斩味与心眼后按规则肉质阈值判定
	private static void handle(ResolutionContext context) {
		if (context.isPreview() || context.isCancelled() || context.isDeflected() || context.isInvalidated()) {
			return;
		}
		Binding binding = CURRENT.get();
		if (binding == null) {
			return;
		}
		DamagePacket packet = context.request().packet();
		if (packet == null || binding.attack != null && (binding.attack.getDamage() == null
				|| binding.attack.getDamage().getPacket() != packet)) {
			return;
		}
		DeflectionRule rule = DeflectionRuleRegistry.find(binding.moveId, binding.attackerId);
		if (rule == null) {
			return;
		}
		List<ChannelSample> samples = new ArrayList<>();
		for (ResolutionChannel channel : context.channels()) {
			samples.add(new ChannelSample(channel.rawDamage(), channel.damageTypeTag(), channel.hitzonePercent(), channel.flags()));
		}
		if (shouldDeflect(rule, packet.deflection(), samples)) {
			context.markDeflected();
		}
	}

	// 按规则阈值与参与通道的最低命中肉质判断弹刀
	static boolean shouldDeflect(DeflectionRule rule, @Nullable DeflectionSpec spec, List<ChannelSample> channels) {
		if (rule == null || spec == null || channels == null) {
			return false;
		}
		if (spec.ignoreDeflection()) {
			return false;
		}
		int threshold = rule.getThreshold(spec.sharpnessTier());
		if (threshold <= 0) {
			return false;
		}
		Set<ResourceLocation> tags = rule.getDamageTags();
		int lowest = Integer.MAX_VALUE;
		boolean matched = false;
		for (ChannelSample channel : channels) {
			if (channel == null || channel.rawDamage <= 0.0F || excludes(channel.flags)) {
				continue;
			}
			if (!tags.isEmpty() && !tags.contains(channel.damageTypeTag)) {
				continue;
			}
			lowest = Math.min(lowest, channel.hitzonePercent);
			matched = true;
		}
		if (!matched) {
			return false;
		}
		return lowest < threshold;
	}

	// 判断通道是否不参与弹刀肉质判定
	private static boolean excludes(Set<DamageFlag> flags) {
		return flags.contains(DamageFlag.IGNORE_HITZONE) || flags.contains(DamageFlag.FIXED)
				|| flags.contains(DamageFlag.PERCENT_MAX_HEALTH);
	}

	// 一次命中绑定的招式与攻击者 id
	private static class Binding {
		private final ResourceLocation moveId;
		private final ResourceLocation attackerId;
		private final @Nullable AttackContext attack;

		// 保存不可为空的招式与攻击者 id
		private Binding(ResourceLocation moveId, ResourceLocation attackerId, @Nullable AttackContext attack) {
			this.attack = attack;
			this.moveId = moveId;
			this.attackerId = attackerId;
		}
	}

	// 一次命中的弹刀判定所需的通道快照
	static class ChannelSample {
		private final float rawDamage;
		private final ResourceLocation damageTypeTag;
		private final int hitzonePercent;
		private final Set<DamageFlag> flags;

		// 记录通道原始伤害、类型标签、肉质与标志
		ChannelSample(float rawDamage, ResourceLocation damageTypeTag, int hitzonePercent, Set<DamageFlag> flags) {
			this.rawDamage = rawDamage;
			this.damageTypeTag = damageTypeTag;
			this.hitzonePercent = hitzonePercent;
			this.flags = Set.copyOf(flags);
		}
	}

	public static class Scope implements AutoCloseable {
		private final @Nullable Binding previous;

		// 保存上层绑定的快照以便恢复
		private Scope(@Nullable Binding previous) {
			this.previous = previous;
		}

		// 恢复上一层的招式绑定
		@Override
		public void close() {
			if (previous == null) {
				CURRENT.remove();
			} else {
				CURRENT.set(previous);
			}
		}
	}
}