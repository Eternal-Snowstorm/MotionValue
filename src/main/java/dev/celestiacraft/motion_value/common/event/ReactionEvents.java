package dev.celestiacraft.motion_value.common.event;

import dev.celestiacraft.motion_value.api.action.ActionWindows;
import dev.celestiacraft.motion_value.api.reaction.ReactionApi;
import dev.celestiacraft.motion_value.api.reaction.ReactionOutcome;
import dev.celestiacraft.motion_value.api.rule.TriggerRegistry;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.WeakHashMap;

public class ReactionEvents {
	private static final Map<LivingEntity, Observation> OBSERVATIONS = new WeakHashMap<>();
	private static IEventBus bus = MinecraftForge.EVENT_BUS;
	private static boolean listening;

	public static void post(ReactionEvent event) {
		bus.post(event);
	}

	private ReactionEvents() {
	}

	// 仅在存在活动窗口时注册或注销监听器
	public static void syncListener(boolean needed) {
		synchronized (ReactionEvents.class) {
			if (needed && !listening) {
				bus.register(ReactionEvents.class);
				listening = true;
			} else if (!needed && listening) {
				bus.unregister(ReactionEvents.class);
				listening = false;
				synchronized (OBSERVATIONS) {
					OBSERVATIONS.clear();
				}
			}
		}
	}

	// 查询监听器当前是否已注册
	public static boolean isListening() {
		synchronized (ReactionEvents.class) {
			return listening;
		}
	}

	// 清除实体对应的原版受击观测缓存
	public static void forget(LivingEntity actor) {
		if (actor == null) {
			return;
		}
		synchronized (OBSERVATIONS) {
			OBSERVATIONS.remove(actor);
		}
	}

	// 查询同 tick 或上一 tick 的原版盾牌格挡记录
	public static boolean wasShieldBlocked(LivingEntity actor, @Nullable Entity source) {
		Observation observation = observation(actor, source);
		return observation != null && observation.shieldBlocked;
	}

	// 返回近期原版受击来源实体
	@Nullable
	public static Entity recentSource(LivingEntity actor) {
		Observation observation = observation(actor, null);
		if (observation == null) {
			return null;
		}
		return observation.source;
	}

	// 返回近期原版受击数值
	public static float getRecentAmount(LivingEntity actor) {
		Observation observation = observation(actor, null);
		if (observation == null) {
			return 0.0F;
		}
		return observation.amount;
	}

	// 原版受击入口触发活动窗口并应用默认承接
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void attack(LivingAttackEvent event) {
		if (event.isCanceled() || TriggerRegistry.isResolvingHit()) {
			return;
		}
		LivingEntity entity = event.getEntity();
		if (!ActionWindows.hasActive(entity)) {
			forget(entity);
			return;
		}
		DamageSource damage = event.getSource();
		Entity source = sourceOf(damage);
		Observation observation = new Observation();
		observation.source = source;
		observation.damage = damage;
		observation.amount = event.getAmount();
		observation.tick = entity.tickCount;
		synchronized (OBSERVATIONS) {
			OBSERVATIONS.put(entity, observation);
		}
		ReactionOutcome outcome;
		try {
			outcome = ReactionApi.reactVanilla(entity, source, damage, event.getAmount());
		} finally {
			synchronized (OBSERVATIONS) {
				if (OBSERVATIONS.get(entity) == observation) {
					observation.evaluated = true;
				}
			}
		}
		if (outcome == ReactionOutcome.CONSUMED || outcome == ReactionOutcome.EVADED) {
			event.setCanceled(true);
		}
	}

	// 原版盾牌入口触发未判定的窗口并服从盾牌结果
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void shield(ShieldBlockEvent event) {
		if (event.isCanceled() || TriggerRegistry.isResolvingHit()) {
			return;
		}
		LivingEntity entity = event.getEntity();
		if (!ActionWindows.hasActive(entity)) {
			forget(entity);
			return;
		}
		DamageSource damage = event.getDamageSource();
		Entity source = sourceOf(damage);
		boolean evaluate = false;
		synchronized (OBSERVATIONS) {
			Observation observation = OBSERVATIONS.get(entity);
			if (observation == null || !sameHit(observation, entity, damage, source)) {
				observation = new Observation();
				observation.source = source;
				observation.damage = damage;
				observation.amount = event.getOriginalBlockedDamage();
				observation.tick = entity.tickCount;
				OBSERVATIONS.put(entity, observation);
				evaluate = true;
			} else if (!observation.evaluated) {
				evaluate = true;
			}
			observation.source = source;
			observation.damage = damage;
			observation.amount = event.getOriginalBlockedDamage();
			observation.shieldBlocked = true;
			observation.tick = entity.tickCount;
			observation.evaluated = observation.evaluated || evaluate;
		}
		if (!evaluate) {
			return;
		}
		ReactionOutcome outcome = ReactionApi.reactVanilla(entity, source, damage, event.getOriginalBlockedDamage());
		if (outcome == ReactionOutcome.CONSUMED || outcome == ReactionOutcome.EVADED) {
			if (!event.isCanceled()) {
				event.setBlockedDamage(event.getOriginalBlockedDamage());
			}
		}
	}

	// 服务端 tick 末尾主动清理过期外部窗口
	@SubscribeEvent
	public static void tick(TickEvent.ServerTickEvent event) {
		if (event.phase == TickEvent.Phase.END) {
			ActionWindows.expire();
		}
	}

	// 清理死亡实体的反应窗口与观测
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void death(LivingDeathEvent event) {
		ActionWindows.clear(event.getEntity());
	}

	// 清理退出玩家的反应窗口与观测
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
		ActionWindows.clear(event.getEntity());
	}

	// 从伤害源提取直接来源或触发来源
	@Nullable
	private static Entity sourceOf(DamageSource damage) {
		Entity source = damage.getDirectEntity();
		if (source == null) {
			source = damage.getEntity();
		}
		return source;
	}

	// 判断盾牌事件是否属于同一来袭命中
	private static boolean sameHit(Observation observation, LivingEntity actor, DamageSource damage,
			@Nullable Entity source) {
		if (Math.abs(actor.tickCount - observation.tick) > 1) {
			return false;
		}
		if (observation.damage == damage) {
			return true;
		}
		if (observation.source != source) {
			return false;
		}
		return source != null;
	}

	// 返回近期且来源匹配的受击观测
	@Nullable
	private static Observation observation(LivingEntity actor, @Nullable Entity source) {
		synchronized (OBSERVATIONS) {
			Observation observation = OBSERVATIONS.get(actor);
			if (observation == null) {
				return null;
			}
			int difference = Math.abs(actor.tickCount - observation.tick);
			if (difference > 1) {
				return null;
			}
			if (source != null && observation.source != null && source != observation.source) {
				return null;
			}
			return observation;
		}
	}

	private static class Observation {
		private @Nullable Entity source;
		private @Nullable DamageSource damage;
		private float amount;
		private boolean shieldBlocked;
		private boolean evaluated;
		private int tick;
	}
}