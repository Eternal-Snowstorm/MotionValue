package dev.celestiacraft.motion_value.api.reaction;

import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import dev.celestiacraft.motion_value.common.event.ReactionEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public class ReactionContext {
	private final RuleContext rule;
	private final @Nullable MoveDefinition move;
	private final LivingEntity actor;
	private final ReactionWindow window;
	private final @Nullable Entity source;
	private final @Nullable Vec3 sourcePosition;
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

	public RuleContext getRule() {
		return rule;
	}

	@Nullable
	public MoveDefinition getMove() {
		return move;
	}

	public LivingEntity getActor() {
		return actor;
	}

	public ReactionWindow getWindow() {
		return window;
	}

	@Nullable
	public Entity getSource() {
		return source;
	}

	@Nullable
	public Vec3 getSourcePosition() {
		return sourcePosition;
	}

	@Nullable
	public DamageSource getDamageSource() {
		return damageSource;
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