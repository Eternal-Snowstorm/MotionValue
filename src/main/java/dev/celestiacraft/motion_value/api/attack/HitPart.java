package dev.celestiacraft.motion_value.api.attack;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.common.parts.BodyPartEntity;

import java.util.Objects;

public class HitPart {
	private final ResourceLocation partId;
	private final int boxIndex;
	private final int order;
	private final AABB box;
	private final boolean head;
	private final double hitzoneScore;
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

	public ResourceLocation getPartId() {
		return partId;
	}

	public int getBoxIndex() {
		return boxIndex;
	}

	public int getOrder() {
		return order;
	}

	public AABB getBox() {
		return box;
	}

	public Vec3 getCenter() {
		return box.getCenter();
	}

	public boolean isHead() {
		return head;
	}

	public double getHitzoneScore() {
		return hitzoneScore;
	}

	@Nullable
	public BodyPartEntity getPartEntity() {
		return partEntity;
	}
}