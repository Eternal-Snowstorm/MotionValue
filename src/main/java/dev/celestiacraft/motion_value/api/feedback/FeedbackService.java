package dev.celestiacraft.motion_value.api.feedback;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.skill.SkillApi;
import dev.celestiacraft.motion_value.api.skill.SkillSnapshot;
import dev.celestiacraft.motion_value.common.network.FeedbackNetwork;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.api.damage.DamagePacket;
import top.matcha.somatics.api.damage.HitReceipt;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public class FeedbackService {
	private static final FeedbackEngine<ServerPlayer, LivingEntity> ENGINE =
			new FeedbackEngine<>(new ServerFeedbackHost());

	private FeedbackService() {
	}

	// 发布一条正式回执的命中反馈, 无效或异常不影响结算
	public static void publish(@Nullable ServerPlayer recipient, @Nullable ResourceLocation attackerId,
			@Nullable ResourceLocation moveId, LivingEntity target, DamagePacket packet, HitReceipt receipt,
			ResourceLocation criticalKind) {
		try {
			ENGINE.publish(recipient, attackerId, moveId, target, packet, receipt, criticalKind);
		} catch (RuntimeException exception) {
			MotionValue.LOGGER.warn("Ignored hit feedback publish failure", exception);
		}
	}

	// 玩家登录或重连时开启新的正数 epoch
	public static void onLogin(ServerPlayer player) {
		ENGINE.login(player);
	}

	// 玩家退出时清理状态且不补发旧反馈
	public static void onLogout(ServerPlayer player) {
		ENGINE.logout(player);
	}

	// 停服或测试时清理全部玩家状态
	public static void clearAll() {
		ENGINE.clearAll();
	}

	private static class ServerFeedbackHost implements FeedbackEngine.Host<ServerPlayer, LivingEntity> {
		// 读取玩家唯一标识
		@Override
		public UUID id(ServerPlayer recipient) {
			return recipient.getUUID();
		}

		// 校验玩家仍然在线未被移除
		@Override
		public boolean recipientValid(ServerPlayer recipient) {
			return recipient != null && !recipient.isRemoved();
		}

		// 仅存在技能绑定时查询已学技能
		@Override
		public Collection<ResourceLocation> activeSkills(ServerPlayer recipient) {
			if (!WeaknessRuleRegistry.hasSkillBindings()) {
				return List.of();
			}
			try {
				SkillSnapshot snapshot = SkillApi.getSnapshot(recipient);
				if (snapshot == null) {
					return List.of();
				}
				List<ResourceLocation> skills = new ArrayList<>();
				for (SkillSnapshot.Entry entry : snapshot.getEntries()) {
					if (entry.getLevel() > 0 && entry.getSkillId() != null) {
						skills.add(entry.getSkillId());
					}
				}
				return List.copyOf(skills);
			} catch (RuntimeException exception) {
				return List.of();
			}
		}

		// 读取目标网络实体编号
		@Override
		public int entityId(LivingEntity target) {
			return target.getId();
		}

		// 读取目标位置作为命中回退
		@Override
		public Vec3 targetPosition(LivingEntity target) {
			return target.position();
		}

		// 发送定向命中反馈数据包
		@Override
		public void send(ServerPlayer recipient, HitFeedback feedback) {
			FeedbackNetwork.send(recipient, feedback);
		}
	}
}