package dev.celestiacraft.motion_value.api.skill;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.rule.TriggerRegistry;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

public class SkillTriggers {
	public static final ResourceLocation SKILL_LEVEL_CHANGED = MotionValue.loadResource("skill_level_changed");
	public static final ResourceLocation WEAPON_RESOURCE_CHANGED = MotionValue.loadResource("weapon_resource_changed");
	public static final ResourceLocation WEAPON_RESOURCE_STAGE_CHANGED = MotionValue.loadResource("weapon_resource_stage_changed");
	public static final ResourceLocation ENHANCEMENT_ENTERED = MotionValue.loadResource("enhancement_entered");
	public static final ResourceLocation ENHANCEMENT_EXITED = MotionValue.loadResource("enhancement_exited");
	public static final ResourceLocation ENHANCEMENT_LEVEL_CHANGED = MotionValue.loadResource("enhancement_level_changed");
	public static final ResourceLocation ENHANCEMENT_FLAG_LIT = MotionValue.loadResource("enhancement_flag_lit");
	public static final ResourceLocation ENHANCEMENT_FLAG_REFRESHED = MotionValue.loadResource("enhancement_flag_refreshed");
	public static final ResourceLocation ENHANCEMENT_FLAG_EXTINGUISHED = MotionValue.loadResource("enhancement_flag_extinguished");
	public static final ResourceLocation ENHANCEMENT_FLAG_EXPIRED = MotionValue.loadResource("enhancement_flag_expired");
	public static final ResourceLocation ENTITY_STATE_ENTERED = MotionValue.loadResource("entity_state_entered");
	public static final ResourceLocation ENTITY_STATE_EXITED = MotionValue.loadResource("entity_state_exited");
	public static final ResourceLocation PLAYER_STATE_CHANGED = MotionValue.loadResource("player_state_changed");
	public static final ResourceLocation PLAYER_HURT = MotionValue.loadResource("player_hurt");

	private static final List<ResourceLocation> ALL = List.of(SKILL_LEVEL_CHANGED, WEAPON_RESOURCE_CHANGED,
			WEAPON_RESOURCE_STAGE_CHANGED, ENHANCEMENT_ENTERED, ENHANCEMENT_EXITED, ENHANCEMENT_LEVEL_CHANGED,
			ENHANCEMENT_FLAG_LIT, ENHANCEMENT_FLAG_REFRESHED, ENHANCEMENT_FLAG_EXTINGUISHED,
			ENHANCEMENT_FLAG_EXPIRED, ENTITY_STATE_ENTERED, ENTITY_STATE_EXITED, PLAYER_STATE_CHANGED, PLAYER_HURT);
	private static boolean registered;

	private SkillTriggers() {
	}

	// 首次加载技能模块时注册全部技能触发点
	public static synchronized void ensureRegistered() {
		if (registered) {
			return;
		}
		for (ResourceLocation id : ALL) {
			TriggerRegistry.register(id);
		}
		registered = true;
	}
}