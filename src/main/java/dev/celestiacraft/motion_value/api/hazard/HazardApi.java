package dev.celestiacraft.motion_value.api.hazard;

import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.common.attack.IndirectSource;
import dev.celestiacraft.motion_value.common.attack.WorldSources;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

public class HazardApi {
	private HazardApi() {
	}

	// 在来源发起者中心生成持续范围伤害
	public static long spawn(IndirectSource source, ResourceLocation typeId) {
		if (source == null || typeId == null) {
			return 0L;
		}
		if (!source.isValid()) {
			return 0L;
		}
		LivingEntity actor = source.getActor();
		if (actor == null) {
			return 0L;
		}
		return spawn(source, typeId, actor.getBoundingBox().getCenter());
	}

	// 以指定中心生成持续范围伤害, 跟随定义使用发起者中心
	public static long spawn(IndirectSource source, ResourceLocation typeId, Vec3 center) {
		if (source == null || typeId == null) {
			return 0L;
		}
		HazardDefinition definition = HazardRegistry.get(typeId);
		if (definition == null || !source.isValid()) {
			return 0L;
		}
		if (!HazardDefinition.validRadius(definition.getRadius()) || !segmentValid(definition, source.getMove())) {
			return 0L;
		}
		LivingEntity actor = source.getActor();
		if (actor == null) {
			return 0L;
		}
		Vec3 anchor;
		if (definition.isFollowCaster()) {
			anchor = actor.getBoundingBox().getCenter();
		} else {
			if (!finite(center)) {
				return 0L;
			}
			anchor = center;
		}
		HazardStep step = new HazardStep(source, definition, anchor);
		long id = WorldSources.add(source, false, typeId, anchor, definition.getLifetimeTicks(), step);
		if (id <= 0L) {
			return 0L;
		}
		return id;
	}

	// 校验定义段下标落在招式判定段范围内
	static boolean segmentValid(HazardDefinition definition, @Nullable MoveDefinition move) {
		if (definition == null || move == null) {
			return false;
		}
		return segmentValid(definition.getSegment(), move.getSegments().size());
	}

	// 校验段下标与段数量边界
	static boolean segmentValid(int segment, int segmentCount) {
		return segment >= 0 && segment < segmentCount;
	}

	// 销毁指定世界内的范围伤害实例
	public static boolean remove(ServerLevel level, long instanceId) {
		Objects.requireNonNull(level, "level");
		return WorldSources.remove(level, instanceId, false);
	}

	// 销毁来源所在世界的范围伤害实例
	public static boolean remove(IndirectSource source, long instanceId) {
		Objects.requireNonNull(source, "source");
		return remove(source.getLevel(), instanceId);
	}

	// 查询指定世界内的范围伤害实例是否存活
	public static boolean active(ServerLevel level, long instanceId) {
		Objects.requireNonNull(level, "level");
		return WorldSources.active(level, instanceId, false);
	}

	// 查询来源所在世界的范围伤害实例是否存活
	public static boolean active(IndirectSource source, long instanceId) {
		Objects.requireNonNull(source, "source");
		return active(source.getLevel(), instanceId);
	}

	// 校验三维坐标有限
	private static boolean finite(Vec3 value) {
		return value != null && Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
	}
}