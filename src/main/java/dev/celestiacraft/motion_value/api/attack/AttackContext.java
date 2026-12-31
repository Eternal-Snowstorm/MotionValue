package dev.celestiacraft.motion_value.api.attack;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.api.damage.HitContext;
import top.matcha.somatics.common.parts.BodyPartEntity;

import java.util.Objects;

public class AttackContext {
	private final ResourceLocation moveId;
	private final AttackSegmentHandle segment;
	private final LivingEntity target;
	private final @Nullable BodyPartEntity hitPart;
	private final HitContext hit;
	private @Nullable AttackDamage damage;

	// 绑定当前攻击段与选定的命中部位，直接命中宿主时部位为空
	public AttackContext(ResourceLocation moveId, AttackSegmentHandle segment, LivingEntity target,
			@Nullable BodyPartEntity hitPart, HitContext hit) {
		this.moveId = Objects.requireNonNull(moveId, "moveId");
		this.segment = Objects.requireNonNull(segment, "segment");
		this.target = Objects.requireNonNull(target, "target");
		this.hit = Objects.requireNonNull(hit, "hit");
		if (hitPart != null && hitPart.getParent() != target) {
			throw new IllegalArgumentException("Hit part does not belong to the target");
		}
		this.hitPart = hitPart;
	}

	public ResourceLocation getMoveId() {
		return moveId;
	}

	public AttackSegmentHandle getSegment() {
		return segment;
	}

	public LivingEntity getTarget() {
		return target;
	}

	@Nullable
	public BodyPartEntity getHitPart() {
		return hitPart;
	}

	public HitContext getHit() {
		return hit;
	}

	// 仅在本次命中完成攻击侧计算后可读
	@Nullable
	public AttackDamage getDamage() {
		return damage;
	}

	void setDamage(AttackDamage damage) {
		this.damage = Objects.requireNonNull(damage, "damage");
	}
}