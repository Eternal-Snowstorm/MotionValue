package dev.celestiacraft.motion_value.api.attack;

import lombok.Getter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.api.damage.HitContext;
import top.matcha.somatics.common.parts.BodyPartEntity;

import java.util.Objects;
import java.util.UUID;

public class AttackContext {
	@Getter
	private final ResourceLocation moveId;
	@Getter
	private final AttackSegmentHandle segment;
	@Getter
	private final LivingEntity target;
	@Getter
	private final @Nullable BodyPartEntity hitPart;
	@Getter
	private final HitContext hit;
	@Getter
	private final boolean ownerLocked;
	@Getter
	private final @Nullable UUID ownerId;
	@Getter
	private @Nullable AttackDamage damage;

	// 绑定当前攻击段与选定的命中部位，直接命中宿主时部位为空
	public AttackContext(ResourceLocation moveId, AttackSegmentHandle segment, LivingEntity target,
			@Nullable BodyPartEntity hitPart, HitContext hit) {
		this(moveId, segment, target, hitPart, hit, false, null);
	}

	// 间接命中的空负责人表示明确无主，不能在命中时重新归属
	public AttackContext(ResourceLocation moveId, AttackSegmentHandle segment, LivingEntity target,
			@Nullable BodyPartEntity hitPart, HitContext hit, @Nullable UUID ownerId) {
		this(moveId, segment, target, hitPart, hit, true, ownerId);
	}

	private AttackContext(ResourceLocation moveId, AttackSegmentHandle segment, LivingEntity target,
			@Nullable BodyPartEntity hitPart, HitContext hit, boolean ownerLocked, @Nullable UUID ownerId) {
		this.ownerLocked = ownerLocked;
		this.ownerId = ownerId;
		this.moveId = Objects.requireNonNull(moveId, "moveId");
		this.segment = Objects.requireNonNull(segment, "segment");
		this.target = Objects.requireNonNull(target, "target");
		this.hit = Objects.requireNonNull(hit, "hit");
		if (hitPart != null && hitPart.getParent() != target) {
			throw new IllegalArgumentException("Hit part does not belong to the target");
		}
		this.hitPart = hitPart;
	}

	void setDamage(AttackDamage damage) {
		this.damage = Objects.requireNonNull(damage, "damage");
	}
}
