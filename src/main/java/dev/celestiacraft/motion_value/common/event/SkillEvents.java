package dev.celestiacraft.motion_value.common.event;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeEvent;
import dev.celestiacraft.motion_value.api.skill.SkillApi;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = MotionValue.MODID)
public class SkillEvents {
	private SkillEvents() {
	}

	// 狩猎模式激活后按当前实际装备施加技能被动
	@SubscribeEvent
	public static void activated(HuntingModeEvent.Activated event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			SkillApi.refresh(player);
		}
	}

	// 狩猎模式退出时撤销全部技能被动与上限修正
	@SubscribeEvent
	public static void deactivated(HuntingModeEvent.Deactivated event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			SkillApi.clear(player);
		}
	}

	// 死亡时清除全部技能运行时状态与修正
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void death(LivingDeathEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			SkillApi.clear(player);
		}
	}

	// 登录时清理可能残留的技能状态
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void login(PlayerEvent.PlayerLoggedInEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			SkillApi.clear(player);
		}
	}

	// 退出登录时移除修正并丢弃会话
	@SubscribeEvent
	public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			SkillApi.clear(player);
		}
	}

	// 玩家数据复制时清理旧玩家实例的会话
	@SubscribeEvent
	public static void clone(PlayerEvent.Clone event) {
		if (event.getOriginal() instanceof ServerPlayer player) {
			SkillApi.clear(player);
		}
	}

	// 重生后保持未生效并清理旧状态
	@SubscribeEvent
	public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			SkillApi.clear(player);
		}
	}

	// 切维度后清理技能状态，需重新激活狩猎模式
	@SubscribeEvent
	public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			SkillApi.clear(player);
		}
	}
}