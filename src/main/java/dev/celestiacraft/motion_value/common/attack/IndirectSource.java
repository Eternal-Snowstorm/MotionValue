package dev.celestiacraft.motion_value.common.attack;

import dev.celestiacraft.motion_value.api.attack.AttackContext;
import dev.celestiacraft.motion_value.api.event.RuleEvent;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeApi;
import dev.celestiacraft.motion_value.api.move.AttackerDefinition;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.move.MoveRegistry;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import lombok.Getter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.UUID;

@Getter
public class IndirectSource {
	private final LivingEntity actor;
	private final ServerLevel level;
	private final MoveDefinition move;
	private final RuleValues values;
	private final @Nullable UUID ownerId;

	private IndirectSource(LivingEntity actor, ServerLevel level, MoveDefinition move, RuleValues values,
			@Nullable UUID ownerId) {
		this.actor = actor;
		this.level = level;
		this.move = move;
		this.values = values;
		this.ownerId = ownerId;
	}

	// 按生成时的施放者、武器与条件选择招式变体
	@Nullable
	public static IndirectSource create(LivingEntity actor, ResourceLocation moveId, RuleValues values) {
		return resolve(new RuleContext(actor, actor, null, null, 0, values), moveId, null);
	}

	// 为由使用方管理的召唤物显式指定负责人
	@Nullable
	public static IndirectSource owned(LivingEntity actor, ResourceLocation moveId, RuleValues values,
			ServerPlayer owner) {
		return resolve(new RuleContext(actor, actor, null, null, 0, values), moveId,
				Objects.requireNonNull(owner, "owner"));
	}

	// 派生来源沿用原攻击已经锁定的归属
	@Nullable
	public static IndirectSource from(RuleEvent event, ResourceLocation moveId) {
		return resolve(event.getContext(), moveId, null);
	}

	@Nullable
	private static IndirectSource resolve(RuleContext context, ResourceLocation moveId, @Nullable ServerPlayer owner) {
		LivingEntity actor = context.getCaster();
		if (actor == null || !(actor.level() instanceof ServerLevel level) || !level.getServer().isSameThread()
				|| !actor.isAlive() || actor.isRemoved() || actor.isSpectator()) {
			return null;
		}
		MoveRegistry.Snapshot registry = MoveRegistry.INSTANCE.snapshot();
		MoveDefinition definition = registry.move(moveId).orElse(null);
		if (definition == null || definition.getSegments().isEmpty()) {
			return null;
		}
		AttackerDefinition attacker;
		if (actor instanceof ServerPlayer player) {
			ItemStack weapon = HuntingModeApi.getActiveWeapon(player);
			if (weapon.isEmpty() || owner != null && owner != player) {
				return null;
			}
			attacker = registry.weapon(weapon.getItem()).orElse(null);
		} else {
			attacker = registry.monster(actor.getType()).orElse(null);
		}
		if (attacker == null || !definition.getAttacker().getId().equals(attacker.getId())) {
			return null;
		}
		UUID id = responsible(context);
		if (owner != null) {
			if (owner.level() != level || owner.hasDisconnected() || owner.isRemoved()
					|| id != null && !owner.getUUID().equals(id)) {
				return null;
			}
			id = owner.getUUID();
		}
		return new IndirectSource(actor, level, definition.select(context), context.getValues(), id);
	}

	// 只沿明确的拥有关系查找玩家，不根据受击方或附近玩家推断
	@Nullable
	public static UUID responsible(RuleContext context) {
		AttackContext attack = context.getAttack();
		if (attack != null && attack.isOwnerLocked()) {
			return attack.getOwnerId();
		}
		Entity entity = context.getCaster() == null ? context.getSource() : context.getCaster();
		for (int depth = 0; depth < 16 && entity != null; depth++) {
			if (entity instanceof ServerPlayer player) {
				return player.getUUID();
			}
			if (entity instanceof OwnableEntity owned) {
				entity = owned.getOwner();
			} else if (entity instanceof TraceableEntity traced) {
				entity = traced.getOwner();
			} else {
				return null;
			}
		}
		return null;
	}

	// 生命周期与发射动作解耦，世界切换后不继续结算
	public boolean isValid() {
		return level.getServer().isSameThread() && actor.level() == level && actor.isAlive()
				&& !actor.isRemoved() && level.getEntity(actor.getUUID()) == actor
				&& (!(actor instanceof ServerPlayer player) || !player.hasDisconnected());
	}
}