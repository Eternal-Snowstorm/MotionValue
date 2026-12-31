package dev.celestiacraft.motion_value.api.attack;

import dev.celestiacraft.motion_value.api.move.HitSegment;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.common.parts.BodyPartEntity;

import java.util.Objects;

public class AttackHitInfo {
	private final LivingEntity actor;
	private final LivingEntity target;
	private final MoveDefinition move;
	private final int segmentIndex;
	private final HitSegment segment;
	private final int tick;
	private final RuleValues values;
	private final @Nullable BodyPartEntity hitPart;

	// 绑定一次命中的攻击者、目标、招式段与动作参数
	public AttackHitInfo(LivingEntity actor, LivingEntity target, MoveDefinition move, int segmentIndex,
			HitSegment segment, int tick, RuleValues values, @Nullable BodyPartEntity hitPart) {
		this.actor = Objects.requireNonNull(actor, "actor");
		this.target = Objects.requireNonNull(target, "target");
		this.move = Objects.requireNonNull(move, "move");
		this.segment = Objects.requireNonNull(segment, "segment");
		this.values = Objects.requireNonNull(values, "values");
		if (segmentIndex < 0 || segmentIndex >= move.getSegments().size()) {
			throw new IllegalArgumentException("Segment index out of range: " + segmentIndex);
		}
		this.segmentIndex = segmentIndex;
		this.tick = tick;
		this.hitPart = hitPart;
	}

	public LivingEntity getActor() {
		return actor;
	}

	public LivingEntity getTarget() {
		return target;
	}

	public MoveDefinition getMove() {
		return move;
	}

	public int getSegmentIndex() {
		return segmentIndex;
	}

	public HitSegment getSegment() {
		return segment;
	}

	public int getTick() {
		return tick;
	}

	public RuleValues getValues() {
		return values;
	}

	@Nullable
	public BodyPartEntity getHitPart() {
		return hitPart;
	}
}