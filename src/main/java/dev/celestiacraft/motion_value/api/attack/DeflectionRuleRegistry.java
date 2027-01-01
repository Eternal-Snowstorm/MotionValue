package dev.celestiacraft.motion_value.api.attack;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

public class DeflectionRuleRegistry {
	private static final Map<ResourceLocation, DeflectionRule> MOVES = new ConcurrentHashMap<>();
	private static final Map<ResourceLocation, DeflectionRule> ATTACKERS = new ConcurrentHashMap<>();

	private DeflectionRuleRegistry() {
	}

	// 按招式 id 注册弹刀规则, 同 id 重复注册报错
	public static void registerMove(ResourceLocation moveId, DeflectionRule rule) {
		Objects.requireNonNull(moveId, "moveId");
		Objects.requireNonNull(rule, "rule");
		if (MOVES.putIfAbsent(moveId, rule) != null) {
			throw new IllegalArgumentException("Duplicate deflection rule for move: " + moveId);
		}
	}

	// 按攻击者 id 注册弹刀规则, 同 id 重复注册报错
	public static void registerAttacker(ResourceLocation attackerId, DeflectionRule rule) {
		Objects.requireNonNull(attackerId, "attackerId");
		Objects.requireNonNull(rule, "rule");
		if (ATTACKERS.putIfAbsent(attackerId, rule) != null) {
			throw new IllegalArgumentException("Duplicate deflection rule for attacker: " + attackerId);
		}
	}

	// 优先返回招式规则, 否则回退攻击者规则
	@Nullable
	public static DeflectionRule find(@Nullable ResourceLocation moveId, @Nullable ResourceLocation attackerId) {
		if (moveId != null) {
			DeflectionRule rule = MOVES.get(moveId);
			if (rule != null) {
				return rule;
			}
		}
		if (attackerId != null) {
			return ATTACKERS.get(attackerId);
		}
		return null;
	}

	public static void unregisterMove(ResourceLocation moveId) {
		Objects.requireNonNull(moveId, "moveId");
		MOVES.remove(moveId);
	}

	public static void unregisterAttacker(ResourceLocation attackerId) {
		Objects.requireNonNull(attackerId, "attackerId");
		ATTACKERS.remove(attackerId);
	}

	// 清空全部规则, 供重载与测试使用
	public static void clear() {
		MOVES.clear();
		ATTACKERS.clear();
	}
}