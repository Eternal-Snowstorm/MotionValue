package dev.celestiacraft.motion_value.api.reaction;

import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import dev.celestiacraft.motion_value.common.event.ReactionEvents;
import lombok.Getter;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public class ReactionContext {
	@Getter
	private final RuleContext rule;
	@Getter
	private final @Nullable MoveDefinition move;
	@Getter
	private final LivingEntity actor;
	@Getter
	private final ReactionWindow window;
	@Getter
	private final @Nullable Entity source;
	@Getter
	private final @Nullable Vec3 sourcePosition;
	@Getter
	private final @Nullable DamageSource damageSource;

	// 固定本次反应求值的规则与来源快照
	public ReactionContext(RuleContext rule, @Nullable MoveDefinition move, LivingEntity actor, ReactionWindow window,
			@Nullable Entity source, @Nullable Vec3 sourcePosition, @Nullable DamageSource damageSource) {
		this.rule = rule;
		this.move = move;
		this.actor = actor;
		this.window = window;
		this.source = source;
		this.sourcePosition = sourcePosition;
		this.damageSource = damageSource;
	}

	public JsonObject getArguments() {
		return window.getArguments();
	}

	// 原版来源优先服从盾牌伤害源判定
	public boolean isVanillaShieldBlocked() {
		if (damageSource != null && actor.isDamageSourceBlocked(damageSource)) {
			return true;
		}
		return ReactionEvents.wasShieldBlocked(actor, source);
	}

	// 判断当前窗口的盾牌要求是否满足
	public boolean isShieldAvailable() {
		if (isVanillaShieldBlocked()) {
			return true;
		}
		if (damageSource != null) {
			return false;
		}
		return actor.isBlocking();
	}

	// 查询同 tick 内原版受击数值
	public float getVanillaAmount() {
		return ReactionEvents.getRecentAmount(actor);
	}
}