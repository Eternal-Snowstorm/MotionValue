package dev.celestiacraft.motion_value.api.hazard;

import dev.celestiacraft.motion_value.common.attack.IndirectDispatcher;
import dev.celestiacraft.motion_value.common.attack.IndirectSource;
import dev.celestiacraft.motion_value.common.attack.WorldSources;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

class HazardStep implements WorldSources.Step {
	private final IndirectSource source;
	private final HazardDefinition definition;
	private final HazardSchedule schedule;
	private final Vec3 fixedCenter;

	// 绑定来源、定义与固定中心
	HazardStep(IndirectSource source, HazardDefinition definition, Vec3 fixedCenter) {
		this.source = Objects.requireNonNull(source, "source");
		this.definition = Objects.requireNonNull(definition, "definition");
		this.schedule = new HazardSchedule(definition);
		this.fixedCenter = Objects.requireNonNull(fixedCenter, "fixedCenter");
	}

	// 每世界 tick 推进批次并返回下一 tick 中心
	@Override
	@Nullable
	public Vec3 advance(int age, Vec3 position) {
		if (!source.isValid()) {
			return null;
		}
		Vec3 center = center();
		if (center == null) {
			return null;
		}
		if (schedule.triggersAt(age)) {
			IndirectDispatcher.area(source, definition.getSegment(), center, definition.getRadius());
			if (!source.isValid()) {
				return null;
			}
		}
		return center;
	}

	// 跟随定义取发起者当前中心, 否则保持固定中心
	@Nullable
	private Vec3 center() {
		if (!definition.isFollowCaster()) {
			return fixedCenter;
		}
		LivingEntity actor = source.getActor();
		if (actor == null) {
			return null;
		}
		return actor.getBoundingBox().getCenter();
	}
}