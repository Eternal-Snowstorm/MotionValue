package dev.celestiacraft.motion_value.api.enhancement;

import dev.celestiacraft.motion_value.api.rule.Condition;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

public abstract class EnhancementDefinition {
	public enum Type {
		LEVEL,
		FLAG
	}

	private final ResourceLocation id;
	private final Condition enterCondition;
	private final boolean focusModeCapable;

	// 保存强化态共有的标识、进入条件与集中模式能力
	protected EnhancementDefinition(ResourceLocation id, Condition enterCondition, boolean focusModeCapable) {
		this.id = Objects.requireNonNull(id, "id");
		this.enterCondition = Objects.requireNonNull(enterCondition, "enterCondition");
		this.focusModeCapable = focusModeCapable;
	}

	public final ResourceLocation getId() {
		return id;
	}

	public final Condition getEnterCondition() {
		return enterCondition;
	}

	public final boolean supportsFocusMode() {
		return focusModeCapable;
	}

	public abstract Type getType();
}