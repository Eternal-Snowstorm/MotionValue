package dev.celestiacraft.motion_value.api.feedback;

import dev.celestiacraft.motion_value.MotionValue;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.api.damage.DamageChannelRegistry;

import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public class WeaknessRuleRegistry {
	public static final ResourceLocation DEFAULT_ID = MotionValue.loadResource("default");
	public static final int DEFAULT_THRESHOLD_PERCENT = 45;
	private static final Map<ResourceLocation, WeaknessRule> RULES = new LinkedHashMap<>();
	private static final Map<ResourceLocation, ResourceLocation> WEAPON_RULES = new LinkedHashMap<>();
	private static final Map<ResourceLocation, ResourceLocation> MOVE_RULES = new LinkedHashMap<>();
	private static final Map<ResourceLocation, ResourceLocation> SKILL_RULES = new LinkedHashMap<>();
	private static final Map<ResourceLocation, ResourceLocation> WEAPON_STYLES = new LinkedHashMap<>();
	private static final Map<ResourceLocation, ResourceLocation> MOVE_STYLES = new LinkedHashMap<>();
	private static final Map<ResourceLocation, ResourceLocation> SKILL_STYLES = new LinkedHashMap<>();
	private static final WeaknessRule DEFAULT_RULE;

	static {
		DEFAULT_RULE = new WeaknessRule(DEFAULT_ID, WeaknessRuleRegistry::isPhysicalChannel, DEFAULT_THRESHOLD_PERCENT);
		RULES.put(DEFAULT_ID, DEFAULT_RULE);
	}

	private WeaknessRuleRegistry() {
	}

	// 默认规则只认斩、打、弹，扩展通道由命名规则绑定
	private static boolean isPhysicalChannel(ResourceLocation channelId) {
		return DamageChannelRegistry.SLASH.equals(channelId) || DamageChannelRegistry.BLUNT.equals(channelId)
				|| DamageChannelRegistry.PROJECTILE.equals(channelId);
	}

	// 注册命名弱点规则, 重复或覆盖默认报错
	public static synchronized void register(WeaknessRule rule) {
		Objects.requireNonNull(rule, "rule");
		if (RULES.putIfAbsent(rule.getId(), rule) != null) {
			throw new IllegalArgumentException("Duplicate weakness rule: " + rule.getId());
		}
	}

	// 按名称查询规则
	@Nullable
	public static synchronized WeaknessRule get(@Nullable ResourceLocation id) {
		return id == null ? null : RULES.get(id);
	}

	// 返回内置默认规则实例
	public static WeaknessRule getDefaultRule() {
		return DEFAULT_RULE;
	}

	// 绑定武器默认的规则与样式
	public static synchronized void bindWeapon(ResourceLocation weaponId, ResourceLocation ruleId,
			@Nullable ResourceLocation styleId) {
		bindPair(WEAPON_RULES, WEAPON_STYLES, weaponId, ruleId, styleId, "weapon");
	}

	// 只绑定武器默认规则
	public static synchronized void bindWeapon(ResourceLocation weaponId, ResourceLocation ruleId) {
		bindWeapon(weaponId, ruleId, null);
	}

	// 只绑定武器默认样式
	public static synchronized void bindWeaponStyle(ResourceLocation weaponId, ResourceLocation styleId) {
		bindStyle(WEAPON_STYLES, weaponId, styleId, "weapon");
	}

	// 绑定招式专用的规则与样式
	public static synchronized void bindMove(ResourceLocation moveId, ResourceLocation ruleId,
			@Nullable ResourceLocation styleId) {
		bindPair(MOVE_RULES, MOVE_STYLES, moveId, ruleId, styleId, "move");
	}

	// 只绑定招式专用规则
	public static synchronized void bindMove(ResourceLocation moveId, ResourceLocation ruleId) {
		bindMove(moveId, ruleId, null);
	}

	// 只绑定招式专用样式
	public static synchronized void bindMoveStyle(ResourceLocation moveId, ResourceLocation styleId) {
		bindStyle(MOVE_STYLES, moveId, styleId, "move");
	}

	// 绑定技能携带的规则与样式
	public static synchronized void bindSkill(ResourceLocation skillId, ResourceLocation ruleId,
			@Nullable ResourceLocation styleId) {
		bindPair(SKILL_RULES, SKILL_STYLES, skillId, ruleId, styleId, "skill");
	}

	// 只绑定技能规则
	public static synchronized void bindSkill(ResourceLocation skillId, ResourceLocation ruleId) {
		bindSkill(skillId, ruleId, null);
	}

	// 只绑定技能样式
	public static synchronized void bindSkillStyle(ResourceLocation skillId, ResourceLocation styleId) {
		bindStyle(SKILL_STYLES, skillId, styleId, "skill");
	}

	// 按招式, 武器, 已学技能顺序解析规则
	public static synchronized WeaknessRule resolveRule(@Nullable ResourceLocation attackerId,
			@Nullable ResourceLocation moveId, @Nullable Collection<ResourceLocation> activeSkills) {
		ResourceLocation ruleId = resolveRuleId(attackerId, moveId, activeSkills);
		if (ruleId == null) {
			return DEFAULT_RULE;
		}
		WeaknessRule rule = RULES.get(ruleId);
		return rule == null ? DEFAULT_RULE : rule;
	}

	// 按招式, 武器, 已学技能顺序解析样式
	@Nullable
	public static synchronized ResourceLocation resolveStyle(@Nullable ResourceLocation attackerId,
			@Nullable ResourceLocation moveId, @Nullable Collection<ResourceLocation> activeSkills) {
		if (moveId != null) {
			ResourceLocation style = MOVE_STYLES.get(moveId);
			if (style != null) {
				return style;
			}
		}
		if (attackerId != null) {
			ResourceLocation style = WEAPON_STYLES.get(attackerId);
			if (style != null) {
				return style;
			}
		}
		if (activeSkills != null) {
			for (ResourceLocation skillId : activeSkills) {
				if (skillId == null) {
					continue;
				}
				ResourceLocation style = SKILL_STYLES.get(skillId);
				if (style != null) {
					return style;
				}
			}
		}
		return null;
	}

	// 查询是否存在技能绑定供运行时跳过技能查询
	public static synchronized boolean hasSkillBindings() {
		return !SKILL_RULES.isEmpty() || !SKILL_STYLES.isEmpty();
	}

	// 解除武器绑定
	public static synchronized void unregisterWeapon(ResourceLocation weaponId) {
		Objects.requireNonNull(weaponId, "weaponId");
		WEAPON_RULES.remove(weaponId);
		WEAPON_STYLES.remove(weaponId);
	}

	// 解除招式绑定
	public static synchronized void unregisterMove(ResourceLocation moveId) {
		Objects.requireNonNull(moveId, "moveId");
		MOVE_RULES.remove(moveId);
		MOVE_STYLES.remove(moveId);
	}

	// 解除技能绑定
	public static synchronized void unregisterSkill(ResourceLocation skillId) {
		Objects.requireNonNull(skillId, "skillId");
		SKILL_RULES.remove(skillId);
		SKILL_STYLES.remove(skillId);
	}

	// 清空全部规则与样式绑定
	public static synchronized void clearBindings() {
		WEAPON_RULES.clear();
		MOVE_RULES.clear();
		SKILL_RULES.clear();
		WEAPON_STYLES.clear();
		MOVE_STYLES.clear();
		SKILL_STYLES.clear();
	}

	// 注销自定义规则并移除引用该规则的绑定
	public static synchronized void unregister(ResourceLocation ruleId) {
		Objects.requireNonNull(ruleId, "ruleId");
		if (DEFAULT_ID.equals(ruleId)) {
			throw new IllegalArgumentException("Cannot unregister default weakness rule");
		}
		RULES.remove(ruleId);
		removeRuleBindings(WEAPON_RULES, ruleId);
		removeRuleBindings(MOVE_RULES, ruleId);
		removeRuleBindings(SKILL_RULES, ruleId);
	}

	// 恢复默认规则并清空所有绑定与自定义规则
	public static synchronized void clear() {
		RULES.clear();
		RULES.put(DEFAULT_ID, DEFAULT_RULE);
		clearBindings();
	}

	// 校验并成对写入规则与可选样式
	private static void bindPair(Map<ResourceLocation, ResourceLocation> rules,
			Map<ResourceLocation, ResourceLocation> styles, ResourceLocation key, ResourceLocation ruleId,
			@Nullable ResourceLocation styleId, String type) {
		Objects.requireNonNull(key, type + "Id");
		Objects.requireNonNull(ruleId, "ruleId");
		if (!RULES.containsKey(ruleId)) {
			throw new IllegalArgumentException("Unknown weakness rule: " + ruleId);
		}
		if (rules.containsKey(key)) {
			throw new IllegalArgumentException("Duplicate feedback rule binding for " + type + ": " + key);
		}
		if (styleId != null && styles.containsKey(key)) {
			throw new IllegalArgumentException("Duplicate feedback style binding for " + type + ": " + key);
		}
		rules.put(key, ruleId);
		if (styleId != null) {
			styles.put(key, styleId);
		}
	}

	// 校验并写入样式绑定
	private static void bindStyle(Map<ResourceLocation, ResourceLocation> styles, ResourceLocation key,
			ResourceLocation styleId, String type) {
		Objects.requireNonNull(key, type + "Id");
		Objects.requireNonNull(styleId, "styleId");
		if (styles.putIfAbsent(key, styleId) != null) {
			throw new IllegalArgumentException("Duplicate feedback style binding for " + type + ": " + key);
		}
	}

	// 按优先级选择首条规则绑定
	@Nullable
	private static ResourceLocation resolveRuleId(@Nullable ResourceLocation attackerId,
			@Nullable ResourceLocation moveId, @Nullable Collection<ResourceLocation> activeSkills) {
		if (moveId != null) {
			ResourceLocation ruleId = MOVE_RULES.get(moveId);
			if (ruleId != null) {
				return ruleId;
			}
		}
		if (attackerId != null) {
			ResourceLocation ruleId = WEAPON_RULES.get(attackerId);
			if (ruleId != null) {
				return ruleId;
			}
		}
		if (activeSkills != null) {
			for (ResourceLocation skillId : activeSkills) {
				if (skillId == null) {
					continue;
				}
				ResourceLocation ruleId = SKILL_RULES.get(skillId);
				if (ruleId != null) {
					return ruleId;
				}
			}
		}
		return null;
	}

	// 移除引用已注销规则的绑定条目
	private static void removeRuleBindings(Map<ResourceLocation, ResourceLocation> map, ResourceLocation ruleId) {
		Iterator<Map.Entry<ResourceLocation, ResourceLocation>> iterator = map.entrySet().iterator();
		while (iterator.hasNext()) {
			if (ruleId.equals(iterator.next().getValue())) {
				iterator.remove();
			}
		}
	}
}