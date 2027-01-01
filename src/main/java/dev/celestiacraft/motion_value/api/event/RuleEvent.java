package dev.celestiacraft.motion_value.api.event;

import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.Cancelable;
import net.minecraftforge.eventbus.api.Event;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.api.damage.DamagePacket;
import top.matcha.somatics.api.damage.HitReceipt;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;

public class RuleEvent extends Event {
	private final ResourceLocation trigger;
	private RuleContext context;
	private final @Nullable DamagePacket packet;
	private final @Nullable HitReceipt receipt;

	public RuleEvent(ResourceLocation trigger, RuleContext context) {
		this(trigger, context, null, null);
	}

	private RuleEvent(ResourceLocation trigger, RuleContext context, @Nullable DamagePacket packet,
			@Nullable HitReceipt receipt) {
		this.trigger = Objects.requireNonNull(trigger, "trigger");
		this.context = Objects.requireNonNull(context, "context");
		this.packet = packet;
		this.receipt = receipt;
	}

	public static RuleEvent afterDamage(RuleContext context, DamagePacket packet) {
		return new RuleEvent(CombatStage.DAMAGE_POST.getId(), context, Objects.requireNonNull(packet), null);
	}

	// 后置阶段保留同一份伤害包和正式回执
	public static RuleEvent afterHit(RuleContext context, DamagePacket packet, HitReceipt receipt) {
		return settled(CombatStage.HIT_POST, context, packet, receipt);
	}

	public static RuleEvent settled(CombatStage stage, RuleContext context, DamagePacket packet, HitReceipt receipt) {
		if (stage != CombatStage.HIT_POST && stage != CombatStage.CRITICAL && stage != CombatStage.WEAKNESS) {
			throw new IllegalArgumentException("Expected a settled hit stage");
		}
		return new RuleEvent(stage.getId(), context, Objects.requireNonNull(packet), Objects.requireNonNull(receipt));
	}

	public ResourceLocation getTrigger() {
		return trigger;
	}

	public RuleContext getContext() {
		return context;
	}

	// 同步执行技能规则，保留本次事件的取消、回执和修正列表
	public boolean withSkillLevel(int level, BooleanSupplier action) {
		RuleContext previous = context;
		context = new RuleContext(previous.getCaster(), previous.getSource(), previous.getTarget(),
				previous.getAttack(), level, previous.getValues());
		try {
			return action.getAsBoolean();
		} finally {
			context = previous;
		}
	}

	@Nullable
	public DamagePacket getPacket() {
		return packet;
	}

	@Nullable
	public HitReceipt getReceipt() {
		return receipt;
	}

	@Cancelable
	public static class SpecialSuccess extends RuleEvent {
		private final @Nullable ResourceLocation reactionType;
		private boolean consumed;

		// 特殊判定成功后可改写本次来袭攻击是否被承接
		public SpecialSuccess(RuleContext context, boolean consumed) {
			this(context, consumed, null);
		}

		public SpecialSuccess(RuleContext context, boolean consumed, @Nullable ResourceLocation reactionType) {
			super(CombatStage.SPECIAL_SUCCESS.getId(), context);
			this.reactionType = reactionType;
			this.consumed = consumed;
		}

		@Nullable
		public ResourceLocation getReactionType() {
			return reactionType;
		}

		public boolean isConsumed() {
			return consumed;
		}

		public void setConsumed(boolean consumed) {
			this.consumed = consumed;
		}
	}

	@Cancelable
	public static class Pre extends RuleEvent {
		private final List<ModifierEntry> modifiers;

		// 只允许命中前和计算前改写本次攻击的修正列表
		public Pre(CombatStage stage, RuleContext context, List<ModifierEntry> modifiers) {
			super(stage.getId(), context);
			if (stage != CombatStage.HIT_PRE && stage != CombatStage.DAMAGE_PRE) {
				throw new IllegalArgumentException("Not a pre stage: " + stage);
			}
			this.modifiers = new ArrayList<>(modifiers);
		}

		public void addModifier(ModifierEntry modifier) {
			modifiers.add(Objects.requireNonNull(modifier, "modifier"));
		}

		public boolean removeModifier(ModifierEntry modifier) {
			return modifiers.remove(modifier);
		}

		public List<ModifierEntry> getModifiers() {
			return List.copyOf(modifiers);
		}
	}
}