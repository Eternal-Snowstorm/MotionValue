package dev.celestiacraft.motion_value.api.attack;

import dev.celestiacraft.motion_value.api.move.HitSegment;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import lombok.Getter;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.common.parts.BodyPartEntity;

import java.util.Objects;

public class AttackHitInfo {
	@Getter
	private final LivingEntity actor;
	@Getter
	private final LivingEntity target;
	@Getter
	private final MoveDefinition move;
	@Getter
	private final int segmentIndex;
	@Getter
	private final HitSegment segment;
	@Getter
	private final int tick;
	@Getter
	private final RuleValues values;
	@Getter
	private final @Nullable BodyPartEntity hitPart;
	@Getter
	private final Vec3 origin;

	// 绑定一次命中的攻击者、目标、招式段与动作参数
	public AttackHitInfo(LivingEntity actor, LivingEntity target, MoveDefinition move, int segmentIndex,
			HitSegment segment, int tick, RuleValues values, @Nullable BodyPartEntity hitPart) {
		this(actor, target, move, segmentIndex, segment, tick, values, hitPart, actor.position());
	}

	// 间接来源使用弹道起点或本批次的区域中心
	public AttackHitInfo(LivingEntity actor, LivingEntity target, MoveDefinition move, int segmentIndex,
			HitSegment segment, int tick, RuleValues values, @Nullable BodyPartEntity hitPart, Vec3 origin) {
		this.origin = Objects.requireNonNull(origin, "origin");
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
}