package dev.celestiacraft.motion_value.common.event;

import dev.celestiacraft.motion_value.api.reaction.ReactionOutcome;
import dev.celestiacraft.motion_value.api.reaction.ReactionWindow;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.eventbus.api.Cancelable;
import net.minecraftforge.eventbus.api.Event;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

@Cancelable
public class ReactionEvent extends Event {
	private final LivingEntity actor;
	private final @Nullable Entity source;
	private final DamageSource damageSource;
	private final float amount;
	private final ReactionWindow window;
	private ReactionOutcome outcome;

	// 供事件总线计算监听列表使用
	public ReactionEvent() {
		this.actor = null;
		this.source = null;
		this.damageSource = null;
		this.amount = 0.0F;
		this.window = null;
		this.outcome = ReactionOutcome.BLOCKED;
	}

	// 固定原版受击触发时的窗口与结果
	public ReactionEvent(LivingEntity actor, @Nullable Entity source, DamageSource damageSource, float amount,
			ReactionWindow window, ReactionOutcome outcome) {
		this.actor = Objects.requireNonNull(actor, "actor");
		this.source = source;
		this.damageSource = Objects.requireNonNull(damageSource, "damageSource");
		this.amount = amount;
		this.window = Objects.requireNonNull(window, "window");
		this.outcome = Objects.requireNonNull(outcome, "outcome");
	}

	public LivingEntity getActor() {
		return actor;
	}

	@Nullable
	public Entity getSource() {
		return source;
	}

	public DamageSource getDamageSource() {
		return damageSource;
	}

	public float getAmount() {
		return amount;
	}

	public ReactionWindow getWindow() {
		return window;
	}

	public ReactionOutcome getOutcome() {
		return outcome;
	}

	// 允许监听方改写本次反应分类
	public void setOutcome(ReactionOutcome outcome) {
		this.outcome = Objects.requireNonNull(outcome, "outcome");
	}
}