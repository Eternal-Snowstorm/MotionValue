package dev.celestiacraft.motion_value.common.somatics;

import dev.celestiacraft.motion_value.api.attack.AttackContext;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import top.matcha.somatics.api.damage.DamagePacket;
import top.matcha.somatics.api.damage.DamageResolver;
import top.matcha.somatics.api.damage.HitReceipt;
import top.matcha.somatics.api.parts.HitzoneApi;
import top.matcha.somatics.api.parts.HitzoneProfile;
import top.matcha.somatics.api.playerstate.PlayerStateValueApi;
import top.matcha.somatics.common.parts.BodyPartEntity;

import java.util.Objects;

public class SomaticsAdapter {
	private SomaticsAdapter() {
	}

	// 会心判定前按伤害类型读取有效肉质，反馈另取正式回执
	public static int getEffectiveHitzone(AttackContext context, ResourceLocation damageTypeTag) {
		Objects.requireNonNull(damageTypeTag, "damageTypeTag");
		BodyPartEntity part = context.getHitPart();
		if (part == null) {
			return HitzoneProfile.DEFAULT_HITZONE;
		}
		return HitzoneApi.getEffective(context.getTarget(), part.getPartId(), damageTypeTag);
	}

	// 调度方完成段去重后提交原始伤害包，直接返回 SC 回执
	public static HitReceipt resolve(AttackContext context, DamagePacket packet) {
		if (!(context.getTarget().level() instanceof ServerLevel level)) {
			throw new IllegalStateException("Damage resolution requires a server target");
		}
		if (!context.getHit().equals(packet.hitContext())) {
			throw new IllegalArgumentException("Damage packet does not match the hit context");
		}
		BodyPartEntity part = context.getHitPart();
		int boxIndex = part == null ? -1 : part.getBoxIndex();
		return DamageResolver.resolve(level, packet, context.getTarget(), part, boxIndex);
	}

	// 派生条件读取服务端当前状态值
	public static int getValue(ServerPlayer player, ResourceLocation valueId) {
		return PlayerStateValueApi.get(player, valueId);
	}

	// 消耗已按动作修正的数值，余额不足时由 SC 拒绝
	public static boolean consume(ServerPlayer player, ResourceLocation valueId, int amount, ResourceLocation sourceId) {
		return PlayerStateValueApi.consume(player, valueId, amount, sourceId);
	}

	// 返回实际恢复量，变更事件、同步与持久化由 SC 处理
	public static int recover(ServerPlayer player, ResourceLocation valueId, int amount, ResourceLocation sourceId) {
		return PlayerStateValueApi.recover(player, valueId, amount, sourceId);
	}
}