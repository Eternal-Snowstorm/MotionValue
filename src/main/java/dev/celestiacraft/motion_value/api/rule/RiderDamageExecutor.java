package dev.celestiacraft.motion_value.api.rule;

import dev.celestiacraft.motion_value.api.attack.AttackContext;
import dev.celestiacraft.motion_value.api.event.RuleEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.api.damage.AttackForm;
import top.matcha.somatics.api.damage.DamageChannelEntry;
import top.matcha.somatics.api.damage.DamagePacket;
import top.matcha.somatics.api.damage.DamageResolver;
import top.matcha.somatics.api.damage.HitContext;
import top.matcha.somatics.api.damage.HitReceipt;
import top.matcha.somatics.common.parts.BodyPartEntity;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

public class RiderDamageExecutor {
	private static final ThreadLocal<Boolean> ACTIVE = new ThreadLocal<>();
	private static final AtomicLong SEQUENCE = new AtomicLong(1L);

	private RiderDamageExecutor() {
	}

	// 生成独立去重键, 不与父命中共享记录
	static Object nextKey() {
		return Long.valueOf(SEQUENCE.getAndIncrement());
	}

	// 包装效果处理器, 嵌套追加伤害直接跳过以保护递归
	static Consumer<RuleEvent> handler(RiderDamageSpec spec, Sink sink) {
		Objects.requireNonNull(spec, "spec");
		Objects.requireNonNull(sink, "sink");
		return (event) -> {
			if (event == null || event.getContext() == null) {
				return;
			}
			if (ACTIVE.get() != null) {
				return;
			}
			ACTIVE.set(Boolean.TRUE);
			try {
				sink.settle(event, spec, nextKey());
			} finally {
				ACTIVE.remove();
			}
		};
	}

	// 构造独立的追加伤害包, 保留原始来源与归属
	static DamagePacket createPacket(Entity source, Entity attacker, RiderDamageSpec spec,
			@Nullable ResourceLocation fallbackDamageType, HitContext hitContext, Object dedupeKey,
			AttackForm form, Set<ResourceLocation> traits) {
		DamageChannelEntry entry = spec.createEntry(fallbackDamageType);
		AttackForm attackForm = form == null ? AttackForm.OTHER : form;
		Set<ResourceLocation> attackTraits = traits == null ? Set.of() : Set.copyOf(traits);
		return new DamagePacket(source, attacker, List.of(entry), null, Map.of(), hitContext, null, dedupeKey,
				attackForm, attackTraits);
	}

	// 向 SC 提交追加伤害, 使用独立去重键并保留归属
	static @Nullable HitReceipt settleDefault(RuleEvent event, RiderDamageSpec spec, Object dedupeKey) {
		RuleContext context = event.getContext();
		LivingEntity target = context.getTarget();
		if (target == null) {
			return null;
		}
		DamagePacket origin = event.getPacket();
		Entity attacker = resolveAttacker(context, origin);
		Entity source = resolveSource(context, origin, attacker);
		if (attacker == null && source == null) {
			return null;
		}
		Entity resolvedAttacker = attacker != null ? attacker : source;
		Entity resolvedSource = source != null ? source : resolvedAttacker;
		if (!(target.level() instanceof ServerLevel level)) {
			return null;
		}
		AttackContext attack = context.getAttack();
		BodyPartEntity part = null;
		HitContext hitContext;
		if (attack != null && attack.getTarget() == target) {
			part = attack.getHitPart();
			hitContext = attack.getHit();
		} else if (origin != null && origin.hitContext() != null) {
			hitContext = origin.hitContext();
		} else {
			hitContext = createHitContext(resolvedSource, target);
		}
		ResourceLocation fallbackType = fallbackDamageType(event, attack);
		AttackForm form = origin == null ? AttackForm.OTHER : origin.attackForm();
		Set<ResourceLocation> traits = origin == null ? Set.of() : origin.attackTraits();
		DamagePacket packet = createPacket(resolvedSource, resolvedAttacker, spec, fallbackType, hitContext, dedupeKey,
				form, traits);
		int boxIndex = part == null ? -1 : part.getBoxIndex();
		BodyPartEntity hitPart = part;
		return TriggerRegistry.submit(context, () -> {
			return TriggerRegistry.settle(context, packet, () -> {
				return DamageResolver.resolve(level, packet, target, hitPart, boxIndex);
			});
		});
	}

	// 从规则上下文或原伤害包确定攻击者归属
	@Nullable
	private static Entity resolveAttacker(RuleContext context, @Nullable DamagePacket origin) {
		if (context.getCaster() != null) {
			return context.getCaster();
		}
		if (origin != null && origin.attacker() != null) {
			return origin.attacker();
		}
		return context.getSource();
	}

	// 从规则上下文或原伤害包确定伤害来源实体
	@Nullable
	private static Entity resolveSource(RuleContext context, @Nullable DamagePacket origin, @Nullable Entity attacker) {
		if (context.getSource() != null) {
			return context.getSource();
		}
		if (origin != null && origin.source() != null) {
			return origin.source();
		}
		return attacker;
	}

	// 优先复用原命中包或攻击上下文中的肉质标签
	@Nullable
	private static ResourceLocation fallbackDamageType(RuleEvent event, @Nullable AttackContext attack) {
		DamagePacket origin = event.getPacket();
		if (origin != null && !origin.channels().isEmpty()) {
			return origin.channels().get(0).damageTypeTag();
		}
		if (attack != null && attack.getDamage() != null && !attack.getDamage().getPacket().channels().isEmpty()) {
			return attack.getDamage().getPacket().channels().get(0).damageTypeTag();
		}
		return null;
	}

	// 没有原始命中上下文时按双方位置构造朝向信息
	private static HitContext createHitContext(Entity source, LivingEntity target) {
		Vec3 hitPosition = target.getBoundingBox().getCenter();
		Vec3 sourcePosition = source.position();
		double dx = hitPosition.x - sourcePosition.x;
		double dy = hitPosition.y - sourcePosition.y;
		double dz = hitPosition.z - sourcePosition.z;
		double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
		double yaw = Math.toDegrees(Math.atan2(-dx, dz));
		double angle = Math.abs(Mth.wrapDegrees((float) yaw - source.getYRot()));
		return new HitContext(hitPosition, sourcePosition, (float) distance, (float) angle);
	}

	interface Sink {
		// 以独立去重键提交一次追加伤害
		@Nullable HitReceipt settle(RuleEvent event, RiderDamageSpec spec, Object dedupeKey);
	}
}
