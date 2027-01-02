package dev.celestiacraft.motion_value.api.attack;

import lombok.Getter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.common.parts.BodyPartEntity;

import java.util.Objects;

public class HitPart {
	@Getter
	private final ResourceLocation partId;
	@Getter
	private final int boxIndex;
	@Getter
	private final int order;
	@Getter
	private final AABB box;
	@Getter
	private final boolean head;
	@Getter
	private final double hitzoneScore;
	@Getter
	private final @Nullable BodyPartEntity partEntity;

	// 保存单个候选部位碰撞箱的全部选择信息
	public HitPart(ResourceLocation partId, int boxIndex, int order, AABB box, boolean head,
			double hitzoneScore, @Nullable BodyPartEntity partEntity) {
		this.partId = Objects.requireNonNull(partId, "partId");
		this.box = Objects.requireNonNull(box, "box");
		if (boxIndex < 0 || order < 0) {
			throw new IllegalArgumentException("boxIndex and order must be non-negative");
		}
		if (!Double.isFinite(hitzoneScore)) {
			throw new IllegalArgumentException("hitzoneScore must be finite");
		}
		this.boxIndex = boxIndex;
		this.order = order;
		this.head = head;
		this.hitzoneScore = hitzoneScore;
		this.partEntity = partEntity;
	}

	public Vec3 getCenter() {
		return box.getCenter();
	}
}