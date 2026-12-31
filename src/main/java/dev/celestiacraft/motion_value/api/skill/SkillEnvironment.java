package dev.celestiacraft.motion_value.api.skill;

interface SkillEnvironment<T> {
	// 为玩家施加原版属性修饰器
	void addAttribute(T player, SkillAttributeModifier modifier);

	// 移除玩家身上的原版属性修饰器
	void removeAttribute(T player, SkillAttributeModifier modifier);

	// 为玩家施加 SC 状态上限修正
	void addStateLimit(T player, SkillStateLimitModifier modifier);

	// 移除玩家身上的 SC 状态上限修正
	void removeStateLimit(T player, SkillStateLimitModifier modifier);
}