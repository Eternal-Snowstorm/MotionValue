package dev.celestiacraft.motion_value.api.feedback;

import dev.celestiacraft.motion_value.api.attack.AttackDamage;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.api.damage.ChannelReceipt;
import top.matcha.somatics.api.damage.DamagePacket;
import top.matcha.somatics.api.damage.DamageResultFlags;
import top.matcha.somatics.api.damage.HitContext;
import top.matcha.somatics.api.damage.HitReceipt;
import top.matcha.somatics.api.damage.ResolutionOutcome;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

class FeedbackEngine<R, E> {
	interface Host<R, E> {
		// 返回接收者唯一标识
		UUID id(R recipient);

		// 判断接收者当前是否可收包
		boolean recipientValid(R recipient);

		// 返回接收者已学技能列表
		Collection<ResourceLocation> activeSkills(R recipient);

		// 返回目标网络实体编号
		int entityId(E target);

		// 返回目标位置作为命中回退
		Vec3 targetPosition(E target);

		// 向接收者发送一条反馈
		void send(R recipient, HitFeedback feedback);
	}

	private static class State {
		private long epoch;
		private long sequence;
	}

	private final Host<R, E> host;
	private final Map<UUID, State> states = new HashMap<>();
	private long epochCounter;

	// 绑定宿主并初始化空状态
	FeedbackEngine(Host<R, E> host) {
		this.host = host;
	}

	// 登录或重连开启新的正数 epoch 并清零序号
	synchronized void login(R recipient) {
		if (recipient == null) {
			return;
		}
		UUID id = host.id(recipient);
		if (id == null) {
			return;
		}
		states.put(id, newState());
	}

	// 退出时丢弃状态, 不补发断线反馈
	synchronized void logout(R recipient) {
		if (recipient == null) {
			return;
		}
		UUID id = host.id(recipient);
		if (id != null) {
			states.remove(id);
		}
	}

	// 清空在线玩家状态但保持 epoch 单调
	synchronized void clearAll() {
		states.clear();
	}

	// 过滤无效回执并发送一条语义反馈
	synchronized void publish(R recipient, @Nullable ResourceLocation attackerId,
			@Nullable ResourceLocation moveId, E target, @Nullable DamagePacket packet,
			@Nullable HitReceipt receipt, @Nullable ResourceLocation criticalKind) {
		if (recipient == null || target == null || receipt == null) {
			return;
		}
		if (!host.recipientValid(recipient)) {
			return;
		}
		if (receipt.outcome() != ResolutionOutcome.SETTLED || receipt.invalidated()) {
			return;
		}
		float rawFinal = receipt.finalDamage();
		if (!Float.isFinite(rawFinal) || rawFinal < 0.0F) {
			return;
		}
		UUID id = host.id(recipient);
		if (id == null) {
			return;
		}
		State state = states.get(id);
		if (state == null) {
			state = newState();
			states.put(id, state);
		}
		Collection<ResourceLocation> activeSkills = activeSkills(recipient);
		boolean weakPoint = evaluateWeakness(attackerId, moveId, activeSkills, packet, receipt);
		ResourceLocation styleId = resolveStyle(attackerId, moveId, activeSkills);
		ResourceLocation resolvedCritical = criticalKind == null ? AttackDamage.NORMAL : criticalKind;
		long sequence = state.sequence + 1L;
		HitFeedback feedback = new HitFeedback(state.epoch, sequence, host.entityId(target), receipt.partId(),
				receipt.boxIndex(), hitPosition(packet, target), rawFinal, resolvedCritical, weakPoint, styleId,
				buildChannels(receipt), buildFlags(receipt));
		state.sequence = sequence;
		try {
			host.send(recipient, feedback);
		} catch (RuntimeException exception) {
			return;
		}
	}

	// 创建正数递增 epoch 的新反馈状态
	private State newState() {
		State state = new State();
		state.epoch = ++epochCounter;
		state.sequence = 0L;
		return state;
	}

	// 安全读取玩家已学技能列表
	private Collection<ResourceLocation> activeSkills(R recipient) {
		try {
			Collection<ResourceLocation> skills = host.activeSkills(recipient);
			if (skills == null) {
				return List.of();
			}
			return skills;
		} catch (RuntimeException exception) {
			return List.of();
		}
	}

	// 按绑定规则判定弱点并回退默认规则
	private boolean evaluateWeakness(@Nullable ResourceLocation attackerId, @Nullable ResourceLocation moveId,
			Collection<ResourceLocation> activeSkills, @Nullable DamagePacket packet, HitReceipt receipt) {
		WeaknessRule rule;
		try {
			rule = WeaknessRuleRegistry.resolveRule(attackerId, moveId, activeSkills);
		} catch (RuntimeException exception) {
			rule = WeaknessRuleRegistry.getDefaultRule();
		}
		try {
			return rule.evaluate(packet, receipt);
		} catch (RuntimeException exception) {
			WeaknessRule fallback = WeaknessRuleRegistry.getDefaultRule();
			if (fallback == rule) {
				return false;
			}
			return fallback.evaluate(packet, receipt);
		}
	}

	// 按绑定样式解析并容忍自定义异常
	@Nullable
	private ResourceLocation resolveStyle(@Nullable ResourceLocation attackerId, @Nullable ResourceLocation moveId,
			Collection<ResourceLocation> activeSkills) {
		try {
			return WeaknessRuleRegistry.resolveStyle(attackerId, moveId, activeSkills);
		} catch (RuntimeException exception) {
			return null;
		}
	}

	// 取包内命中位置, 缺失时回退目标位置
	private Vec3 hitPosition(@Nullable DamagePacket packet, E target) {
		if (packet != null) {
			HitContext context = packet.hitContext();
			if (context != null && context.hitPosition() != null) {
				return context.hitPosition();
			}
		}
		Vec3 fallback = host.targetPosition(target);
		return fallback == null ? Vec3.ZERO : fallback;
	}

	// 按通道 id 排序复制回执通道结果
	private static List<HitFeedback.Channel> buildChannels(HitReceipt receipt) {
		Map<ResourceLocation, ChannelReceipt> results = receipt.channels();
		if (results == null || results.isEmpty()) {
			return List.of();
		}
		Map<ResourceLocation, ChannelReceipt> sorted = new TreeMap<>(results);
		List<HitFeedback.Channel> channels = new ArrayList<>(sorted.size());
		for (Map.Entry<ResourceLocation, ChannelReceipt> entry : sorted.entrySet()) {
			if (entry.getKey() == null || entry.getValue() == null) {
				continue;
			}
			channels.add(new HitFeedback.Channel(entry.getKey(), entry.getValue().finalDamage()));
		}
		return List.copyOf(channels);
	}

	// 汇总回执标志并补充盾牌与弹刀标志
	private static Set<ResourceLocation> buildFlags(HitReceipt receipt) {
		LinkedHashSet<ResourceLocation> flags = new LinkedHashSet<>();
		if (receipt.flags() != null) {
			for (ResourceLocation flag : receipt.flags()) {
				if (flag != null) {
					flags.add(flag);
				}
			}
		}
		if (receipt.shieldHit()) {
			flags.add(DamageResultFlags.SHIELDED);
		}
		if (receipt.shieldBroken()) {
			flags.add(DamageResultFlags.SHIELD_BROKEN);
		}
		if (receipt.deflected() || receipt.projectileDeflected()) {
			flags.add(DamageResultFlags.DEFLECTED);
		}
		return Collections.unmodifiableSet(flags);
	}
}