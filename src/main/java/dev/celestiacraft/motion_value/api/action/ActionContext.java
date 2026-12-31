package dev.celestiacraft.motion_value.api.action;

import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

public class ActionContext {
	private final @Nullable LivingEntity actor;
	private final @Nullable ItemStack weapon;
	private final ResourceLocation moveId;
	private final MoveDefinition definition;
	private final RuleValues values;
	private final long instanceId;

	// 固化本次动作的发起者, 武器与变体结果
	public ActionContext(@Nullable LivingEntity actor, @Nullable ItemStack weapon, ResourceLocation moveId,
			MoveDefinition definition, RuleValues values, long instanceId) {
		this.actor = actor;
		this.weapon = weapon;
		this.moveId = Objects.requireNonNull(moveId, "moveId");
		this.definition = Objects.requireNonNull(definition, "definition");
		this.values = Objects.requireNonNull(values, "values");
		this.instanceId = instanceId;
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
}