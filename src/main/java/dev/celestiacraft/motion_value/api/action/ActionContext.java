package dev.celestiacraft.motion_value.api.action;

import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.modifier.ModifierApi;
import dev.celestiacraft.motion_value.api.modifier.ModifierSnapshot;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

public class ActionContext {
	private final @Nullable LivingEntity actor;
	private final @Nullable ItemStack weapon;
	private final ResourceLocation moveId;
	private final MoveDefinition definition;
	private final RuleValues values;
	private final long instanceId;
	private final ModifierSnapshot modifiers;
	private final @Nullable ResourceLocation inputId;

	// 固化本次动作的发起者, 武器与变体结果
	public ActionContext(@Nullable LivingEntity actor, @Nullable ItemStack weapon, ResourceLocation moveId,
			MoveDefinition definition, RuleValues values, long instanceId) {
		this(actor, weapon, moveId, definition, values, instanceId, ModifierApi.snapshot(List.of()), null);
	}

	// 固化本次动作的发起者, 武器, 修正快照与变体结果
	public ActionContext(@Nullable LivingEntity actor, @Nullable ItemStack weapon, ResourceLocation moveId,
			MoveDefinition definition, RuleValues values, long instanceId, ModifierSnapshot modifiers) {
		this(actor, weapon, moveId, definition, values, instanceId, modifiers, null);
	}

	// 固化启动输入与本次动作的修正快照
	public ActionContext(@Nullable LivingEntity actor, @Nullable ItemStack weapon, ResourceLocation moveId,
			MoveDefinition definition, RuleValues values, long instanceId, ModifierSnapshot modifiers,
			@Nullable ResourceLocation inputId) {
		this.actor = actor;
		this.weapon = weapon;
		this.moveId = Objects.requireNonNull(moveId, "moveId");
		this.definition = Objects.requireNonNull(definition, "definition");
		this.values = Objects.requireNonNull(values, "values");
		this.instanceId = instanceId;
		this.modifiers = Objects.requireNonNull(modifiers, "modifiers");
		this.inputId = inputId;
	}

	@Nullable
	public LivingEntity getActor() {
		return actor;
	}

	@Nullable
	public ItemStack getWeapon() {
		return weapon;
	}

	public ResourceLocation getMoveId() {
		return moveId;
	}

	public MoveDefinition getDefinition() {
		return definition;
	}

	public RuleValues getValues() {
		return values;
	}

	public long getInstanceId() {
		return instanceId;
	}

	public ModifierSnapshot getModifiers() {
		return modifiers;
	}

	@Nullable
	public ResourceLocation getInputId() {
		return inputId;
	}
}