package dev.celestiacraft.motion_value.common.attack;

import lombok.Getter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

@Getter
public class WorldSourceSnapshot {
	public static final double MAX_COORDINATE = 30000000.0D;
	private final long id;
	private final ResourceLocation type;
	private final Vec3 position;
	private final int age;
	private final int lifetime;
	private final boolean projectile;
	private final int actorEntityId;
	private final UUID actorId;
	private final @Nullable UUID ownerId;

	// 校验并保存不可变的来源快照
	public WorldSourceSnapshot(long id, ResourceLocation type, Vec3 position, int age, int lifetime,
			boolean projectile, int actorEntityId, UUID actorId, @Nullable UUID ownerId) {
		if (id <= 0L) {
			throw new IllegalArgumentException("World source id must be positive");
		}
		if (type == null || position == null) {
			throw new IllegalArgumentException("World source snapshot is incomplete");
		}
		if (!isValidCoordinate(position.x) || !isValidCoordinate(position.y) || !isValidCoordinate(position.z)) {
			throw new IllegalArgumentException("World source position is invalid");
		}
		if (lifetime <= 0 || age < 0 || age >= lifetime) {
			throw new IllegalArgumentException("World source age or lifetime is invalid");
		}
		if (actorEntityId <= 0) {
			throw new IllegalArgumentException("World source actor entity id is invalid");
		}
		if (actorId == null) {
			throw new IllegalArgumentException("World source actor id is missing");
		}
		this.id = id;
		this.type = type;
		this.position = position;
		this.age = age;
		this.lifetime = lifetime;
		this.projectile = projectile;
		this.actorEntityId = actorEntityId;
		this.actorId = actorId;
		this.ownerId = ownerId;
	}

	// 判断坐标是否为有限且合理范围内的值
	static boolean isValidCoordinate(double value) {
		return Double.isFinite(value) && Math.abs(value) <= MAX_COORDINATE;
	}
}