package dev.celestiacraft.motion_value.api.enhancement;

import lombok.Getter;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.Cancelable;
import net.minecraftforge.eventbus.api.Event;

import java.util.Objects;

public class WeaponEnhancementEvents {
	private WeaponEnhancementEvents() {
	}

	// 发布事件到 Forge 总线, 不注册订阅
	public static void post(EnhancementEvent event) {
		MinecraftForge.EVENT_BUS.post(Objects.requireNonNull(event, "event"));
	}

	public static class EnhancementEvent extends Event {
		@Getter
		private final EnhancementContext context;
		@Getter
		private final ResourceLocation enhancementId;
		@Getter
		private final EnhancementDefinition.Type enhancementType;

		// 保存事件共有的玩家上下文与强化态标识
		protected EnhancementEvent(EnhancementContext context, ResourceLocation enhancementId,
				EnhancementDefinition.Type type) {
			this.context = Objects.requireNonNull(context, "context");
			this.enhancementId = Objects.requireNonNull(enhancementId, "enhancementId");
			this.enhancementType = Objects.requireNonNull(type, "type");
		}
	}

	@Cancelable
	public static class Entering extends EnhancementEvent {
		@Getter
		private int level;

		// 进入前的可取消事件, 等级型可改写目标等级
		public Entering(EnhancementContext context, ResourceLocation enhancementId,
				EnhancementDefinition.Type type, int level) {
			super(context, enhancementId, type);
			this.level = level;
		}

		public void setLevel(int level) {
			this.level = level;
		}
	}

	public static class Entered extends EnhancementEvent {
		@Getter
		private final int level;

		// 已经进入强化态的后置只读事件
		public Entered(EnhancementContext context, ResourceLocation enhancementId,
				EnhancementDefinition.Type type, int level) {
			super(context, enhancementId, type);
			this.level = level;
		}
	}

	@Cancelable
	public static class Exiting extends EnhancementEvent {
		@Getter
		private final int currentLevel;

		// 主动退出或等级归零前的可取消事件
		public Exiting(EnhancementContext context, ResourceLocation enhancementId,
				EnhancementDefinition.Type type, int currentLevel) {
			super(context, enhancementId, type);
			this.currentLevel = currentLevel;
		}
	}

	public static class Exited extends EnhancementEvent {
		@Getter
		private final int previousLevel;

		// 强化态已经退出后的只读事件
		public Exited(EnhancementContext context, ResourceLocation enhancementId,
				EnhancementDefinition.Type type, int previousLevel) {
			super(context, enhancementId, type);
			this.previousLevel = previousLevel;
		}
	}

	@Cancelable
	public static class LevelChanging extends EnhancementEvent {
		@Getter
		private final int oldLevel;
		@Getter
		private final int newLevel;

		// 等级即将变化前的可取消事件
		public LevelChanging(EnhancementContext context, ResourceLocation enhancementId,
				EnhancementDefinition.Type type, int oldLevel, int newLevel) {
			super(context, enhancementId, type);
			this.oldLevel = oldLevel;
			this.newLevel = newLevel;
		}
	}

	public static class LevelChanged extends EnhancementEvent {
		@Getter
		private final int oldLevel;
		@Getter
		private final int newLevel;

		// 等级已经变化后的只读事件
		public LevelChanged(EnhancementContext context, ResourceLocation enhancementId,
				EnhancementDefinition.Type type, int oldLevel, int newLevel) {
			super(context, enhancementId, type);
			this.oldLevel = oldLevel;
			this.newLevel = newLevel;
		}
	}

	public static class FlagLit extends EnhancementEvent {
		@Getter
		private final int remainingTicks;

		// 布尔标记点亮后的只读事件
		public FlagLit(EnhancementContext context, ResourceLocation enhancementId,
				EnhancementDefinition.Type type, int remainingTicks) {
			super(context, enhancementId, type);
			this.remainingTicks = remainingTicks;
		}
	}

	@Cancelable
	public static class FlagRefreshing extends EnhancementEvent {
		@Getter
		private final int remainingTicks;

		// 布尔标记再次点亮前的可取消事件
		public FlagRefreshing(EnhancementContext context, ResourceLocation enhancementId,
				EnhancementDefinition.Type type, int remainingTicks) {
			super(context, enhancementId, type);
			this.remainingTicks = remainingTicks;
		}
	}

	public static class FlagRefreshed extends EnhancementEvent {
		@Getter
		private final int oldRemainingTicks;
		@Getter
		private final int newRemainingTicks;

		// 布尔标记刷新后的只读事件
		public FlagRefreshed(EnhancementContext context, ResourceLocation enhancementId,
				EnhancementDefinition.Type type, int oldRemainingTicks, int newRemainingTicks) {
			super(context, enhancementId, type);
			this.oldRemainingTicks = oldRemainingTicks;
			this.newRemainingTicks = newRemainingTicks;
		}
	}

	public static class FlagExtinguished extends EnhancementEvent {
		public enum Reason {
			MANUAL,
			EXPIRED,
			WEAPON_CLEARED
		}

		@Getter
		private final Reason reason;

		// 布尔标记熄灭后的只读事件
		public FlagExtinguished(EnhancementContext context, ResourceLocation enhancementId,
				EnhancementDefinition.Type type, Reason reason) {
			super(context, enhancementId, type);
			this.reason = Objects.requireNonNull(reason, "reason");
		}
	}

	public static class FlagExpired extends EnhancementEvent {
		// 布尔标记倒计时归零后的只读事件
		public FlagExpired(EnhancementContext context, ResourceLocation enhancementId,
				EnhancementDefinition.Type type) {
			super(context, enhancementId, type);
		}
	}
}