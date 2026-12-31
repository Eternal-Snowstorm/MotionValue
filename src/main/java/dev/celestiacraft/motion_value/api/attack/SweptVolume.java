package dev.celestiacraft.motion_value.api.attack;

import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

public class SweptVolume {
	private final WorldVolume start;
	private final @Nullable WorldVolume end;

	private SweptVolume(WorldVolume start, @Nullable WorldVolume end) {
		this.start = Objects.requireNonNull(start, "start");
		this.end = end;
	}

	// 构造仅判定当前姿态的静态体积
	public static SweptVolume of(WorldVolume volume) {
		return new SweptVolume(volume, null);
	}

	// 构造上一姿态到当前姿态的扫掠体积, 缺少上一姿态时只判当前
	public static SweptVolume of(WorldVolume start, @Nullable WorldVolume end) {
		Objects.requireNonNull(start, "start");
		if (end == null) {
			return new SweptVolume(start, null);
		}
		return new SweptVolume(start, end);
	}

	public WorldVolume getStart() {
		return start;
	}

	@Nullable
	public WorldVolume getEnd() {
		return end;
	}

	public boolean isSwept() {
		return end != null;
	}

	// 返回包含整个扫掠路径的包围盒
	public AABB boundingBox() {
		if (end == null) {
			return start.boundingBox();
		}
		return HitGeometry.sweptBoundingBox(start, end);
	}

	// 判断扫掠体是否与目标包围盒相交
	public boolean intersects(AABB box) {
		Objects.requireNonNull(box, "box");
		if (end == null) {
			return HitGeometry.intersects(start, box);
		}
		return HitGeometry.sweptIntersects(start, end, box);
	}
}