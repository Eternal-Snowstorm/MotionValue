package dev.celestiacraft.motion_value.api.projectile;

import lombok.Getter;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

interface ProjectileWorld {
	boolean sourceValid();

	boolean isChunkLoaded(int chunkX, int chunkZ);

	boolean insideBlock(Vec3 position);

	@Nullable
	Vec3 clipBlock(Vec3 start, Vec3 end);

	@Nullable
	EntityContact traceEntity(Vec3 start, Vec3 end, double radius);

	void impact(int segmentIndex, EntityContact contact);

	void area(int segmentIndex, Vec3 center, double radius);

	class EntityContact {
		@Getter
		private final Vec3 position;
		@Getter
		private final Object payload;

		// 保存碰撞位置与底层碰撞凭据
		EntityContact(Vec3 position, Object payload) {
			this.position = Objects.requireNonNull(position, "position");
			this.payload = Objects.requireNonNull(payload, "payload");
		}
	}
}