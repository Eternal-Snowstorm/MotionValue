package dev.celestiacraft.motion_value.common.event;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.enhancement.WeaponEnhancementEvents;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeApi;
import dev.celestiacraft.motion_value.api.resource.WeaponResourceEvents;
import dev.celestiacraft.motion_value.api.skill.SkillApi;
import dev.celestiacraft.motion_value.api.skill.SkillTriggers;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.api.playerstate.PlayerStateValueChangedEvent;
import top.matcha.somatics.api.state.EntityStateEnteredEvent;
import top.matcha.somatics.api.state.EntityStateExitedEvent;

@Mod.EventBusSubscriber(modid = MotionValue.MODID)
public class SkillTriggerEvents {
	private SkillTriggerEvents() {
	}

	// 转发玩家或生物上的服务端触发, 非玩家实体忽略
	private static void fire(@Nullable LivingEntity entity, ResourceLocation trigger) {
		if (entity instanceof ServerPlayer player) {
			SkillApi.fireTrigger(player, trigger);
		}
	}

	@SubscribeEvent
	public static void meterChanged(WeaponResourceEvents.MeterChanged event) {
		fire(event.getContext().getPlayer(), SkillTriggers.WEAPON_RESOURCE_CHANGED);
	}

	@SubscribeEvent
	public static void meterStageChanged(WeaponResourceEvents.MeterStageChanged event) {
		fire(event.getContext().getPlayer(), SkillTriggers.WEAPON_RESOURCE_STAGE_CHANGED);
	}

	@SubscribeEvent
	public static void loadoutChanged(WeaponResourceEvents.LoadoutChanged event) {
		fire(event.getContext().getPlayer(), SkillTriggers.WEAPON_RESOURCE_CHANGED);
	}

	@SubscribeEvent
	public static void notePlayed(WeaponResourceEvents.NotePlayed event) {
		fire(event.getContext().getPlayer(), SkillTriggers.WEAPON_RESOURCE_CHANGED);
	}

	@SubscribeEvent
	public static void melodyMatched(WeaponResourceEvents.MelodyMatched event) {
		fire(event.getContext().getPlayer(), SkillTriggers.WEAPON_RESOURCE_CHANGED);
	}

	@SubscribeEvent
	public static void melodyActivated(WeaponResourceEvents.MelodyActivated event) {
		fire(event.getContext().getPlayer(), SkillTriggers.WEAPON_RESOURCE_CHANGED);
	}

	@SubscribeEvent
	public static void melodyRefreshed(WeaponResourceEvents.MelodyRefreshed event) {
		fire(event.getContext().getPlayer(), SkillTriggers.WEAPON_RESOURCE_CHANGED);
	}

	@SubscribeEvent
	public static void melodyEnded(WeaponResourceEvents.MelodyEnded event) {
		fire(event.getContext().getPlayer(), SkillTriggers.WEAPON_RESOURCE_CHANGED);
	}

	@SubscribeEvent
	public static void enhancementEntered(WeaponEnhancementEvents.Entered event) {
		fire(event.getContext().getPlayer(), SkillTriggers.ENHANCEMENT_ENTERED);
	}

	@SubscribeEvent
	public static void enhancementExited(WeaponEnhancementEvents.Exited event) {
		fire(event.getContext().getPlayer(), SkillTriggers.ENHANCEMENT_EXITED);
	}

	@SubscribeEvent
	public static void enhancementLevelChanged(WeaponEnhancementEvents.LevelChanged event) {
		fire(event.getContext().getPlayer(), SkillTriggers.ENHANCEMENT_LEVEL_CHANGED);
	}

	@SubscribeEvent
	public static void enhancementFlagLit(WeaponEnhancementEvents.FlagLit event) {
		fire(event.getContext().getPlayer(), SkillTriggers.ENHANCEMENT_FLAG_LIT);
	}

	@SubscribeEvent
	public static void enhancementFlagRefreshed(WeaponEnhancementEvents.FlagRefreshed event) {
		fire(event.getContext().getPlayer(), SkillTriggers.ENHANCEMENT_FLAG_REFRESHED);
	}

	@SubscribeEvent
	public static void enhancementFlagExtinguished(WeaponEnhancementEvents.FlagExtinguished event) {
		fire(event.getContext().getPlayer(), SkillTriggers.ENHANCEMENT_FLAG_EXTINGUISHED);
	}

	@SubscribeEvent
	public static void enhancementFlagExpired(WeaponEnhancementEvents.FlagExpired event) {
		fire(event.getContext().getPlayer(), SkillTriggers.ENHANCEMENT_FLAG_EXPIRED);
	}

	@SubscribeEvent
	public static void entityStateEntered(EntityStateEnteredEvent event) {
		if (event.isCanceled()) {
			return;
		}
		fire(event.getEntity(), SkillTriggers.ENTITY_STATE_ENTERED);
	}

	@SubscribeEvent
	public static void entityStateExited(EntityStateExitedEvent event) {
		fire(event.getEntity(), SkillTriggers.ENTITY_STATE_EXITED);
	}

	@SubscribeEvent
	public static void playerStateChanged(PlayerStateValueChangedEvent event) {
		fire(event.getPlayer(), SkillTriggers.PLAYER_STATE_CHANGED);
	}

	// 玩家受击时以攻击来源触发受击类技能
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void playerHurt(LivingAttackEvent event) {
		if (event.isCanceled()) {
			return;
		}
		if (!(event.getEntity() instanceof ServerPlayer player) || !HuntingModeApi.isActive(player)) {
			return;
		}
		Entity source = event.getSource().getEntity();
		if (source == null) {
			source = event.getSource().getDirectEntity();
		}
		SkillApi.fireTrigger(player, SkillTriggers.PLAYER_HURT, source);
	}
}