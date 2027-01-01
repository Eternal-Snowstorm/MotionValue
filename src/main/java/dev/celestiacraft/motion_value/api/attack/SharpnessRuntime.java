package dev.celestiacraft.motion_value.api.attack;

import dev.celestiacraft.motion_value.api.hunting.HuntingModeApi;
import dev.celestiacraft.motion_value.api.move.AttackerDefinition;
import dev.celestiacraft.motion_value.api.move.MoveRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public class SharpnessRuntime {
	private static final Map<UUID, State> STATES = new HashMap<>();

	private SharpnessRuntime() {
	}

	// 返回攻击者当前斩味点数, 首次读取按攻击者定义初始化
	public static int getRemaining(LivingEntity actor) {
		Objects.requireNonNull(actor, "actor");
		AttackerDefinition definition = definition(actor);
		if (definition == null) {
			return 0;
		}
		synchronized (STATES) {
			return state(actor.getUUID(), definition).current;
		}
	}

	// 返回当前攻击者定义的最大斩味点数
	public static int getMax(LivingEntity actor) {
		Objects.requireNonNull(actor, "actor");
		AttackerDefinition definition = definition(actor);
		if (definition == null) {
			return 0;
		}
		synchronized (STATES) {
			return state(actor.getUUID(), definition).max;
		}
	}

	// 扣减斩味点数并返回实际消耗量
	public static int consume(LivingEntity actor, int amount) {
		Objects.requireNonNull(actor, "actor");
		if (amount <= 0) {
			return 0;
		}
		AttackerDefinition definition = definition(actor);
		if (definition == null) {
			return 0;
		}
		synchronized (STATES) {
			State state = state(actor.getUUID(), definition);
			int consumed = Math.min(amount, state.current);
			state.current -= consumed;
			return consumed;
		}
	}

	// 直接设置当前斩味点数并限幅到上下限
	public static void set(LivingEntity actor, int value) {
		Objects.requireNonNull(actor, "actor");
		AttackerDefinition definition = definition(actor);
		if (definition == null) {
			return;
		}
		synchronized (STATES) {
			State state = state(actor.getUUID(), definition);
			state.current = Math.max(0, Math.min(state.max, value));
		}
	}

	// 将当前斩味点数恢复为定义初值
	public static void reset(LivingEntity actor) {
		Objects.requireNonNull(actor, "actor");
		AttackerDefinition definition = definition(actor);
		if (definition == null) {
			return;
		}
		synchronized (STATES) {
			STATES.put(actor.getUUID(), new State(definition));
		}
	}

	public static void clear(LivingEntity actor) {
		Objects.requireNonNull(actor, "actor");
		clear(actor.getUUID());
	}

	// 清除指定实体的斩味运行状态
	public static void clear(UUID actorId) {
		Objects.requireNonNull(actorId, "actorId");
		synchronized (STATES) {
			STATES.remove(actorId);
		}
	}

	// 清空全部斩味运行状态
	public static void clearAll() {
		synchronized (STATES) {
			STATES.clear();
		}
	}

	// 注入指定 UUID 的斩味状态供纯逻辑测试
	static void initialize(UUID actorId, ResourceLocation attackerId, int max, int current) {
		Objects.requireNonNull(actorId, "actorId");
		Objects.requireNonNull(attackerId, "attackerId");
		synchronized (STATES) {
			int clampedMax = Math.max(0, max);
			STATES.put(actorId, new State(attackerId, clampedMax, Math.max(0, Math.min(clampedMax, current))));
		}
	}

	// 读取测试注入状态的当前斩味点数
	static int remaining(UUID actorId) {
		synchronized (STATES) {
			State state = STATES.get(actorId);
			if (state == null) {
				return 0;
			}
			return state.current;
		}
	}

	// 对测试注入状态扣减斩味并返回实际消耗量
	static int consume(UUID actorId, int amount) {
		if (amount <= 0) {
			return 0;
		}
		synchronized (STATES) {
			State state = STATES.get(actorId);
			if (state == null) {
				return 0;
			}
			int consumed = Math.min(amount, state.current);
			state.current -= consumed;
			return consumed;
		}
	}

	// 返回与该 UUID 绑定的当前攻击者定义
	@Nullable
	private static AttackerDefinition definition(LivingEntity actor) {
		MoveRegistry.Snapshot snapshot = MoveRegistry.INSTANCE.snapshot();
		if (actor instanceof ServerPlayer player) {
			ItemStack weapon = HuntingModeApi.getWeapon(player);
			if (weapon == null || weapon.isEmpty()) {
				return null;
			}
			return snapshot.weapon(weapon.getItem()).orElse(null);
		}
		if (actor instanceof Player) {
			return null;
		}
		return snapshot.monster(actor.getType()).orElse(null);
	}

	// 取得状态, 首次使用或定义变更时重新初始化
	private static State state(UUID actorId, AttackerDefinition definition) {
		State existing = STATES.get(actorId);
		if (existing != null && existing.attackerId.equals(definition.getId())
				&& existing.max == definition.getMaxSharpness()) {
			return existing;
		}
		State created = new State(definition);
		STATES.put(actorId, created);
		return created;
	}

	private static class State {
		private final ResourceLocation attackerId;
		private final int max;
		private int current;

		// 依据攻击者定义的初值与上限建立状态
		private State(AttackerDefinition definition) {
			this(definition.getId(), Math.max(0, definition.getMaxSharpness()), definition.getInitialSharpness());
		}

		// 保存已限幅的当前值与上限
		private State(ResourceLocation attackerId, int max, int current) {
			this.attackerId = attackerId;
			this.max = max;
			this.current = Math.max(0, Math.min(max, current));
		}
	}
}