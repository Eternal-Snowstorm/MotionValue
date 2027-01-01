package dev.celestiacraft.motion_value.api.action;

import dev.celestiacraft.motion_value.api.hunting.HuntingModeApi;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.ExperienceBottleItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraftforge.event.ForgeEventFactory;

import java.util.UUID;

public class QuickUse {
	private static final QuickUseEngine<ServerPlayer, ItemStack> ENGINE = new QuickUseEngine<>(new ServerQuickUseHost());

	private QuickUse() {
	}

	// 服务端按快捷栏索引快速使用消耗品或投掷物
	public static boolean use(ServerPlayer player, int slot) {
		return ENGINE.use(player, slot);
	}

	// 判断同步物品使用开始事件是否来自本次快捷使用
	public static boolean isQuickUseStart(Player player, ItemStack stack) {
		if (!(player instanceof ServerPlayer serverPlayer)) {
			return false;
		}
		return ENGINE.starting(serverPlayer, stack);
	}

	// 查询玩家是否仍有快捷持续使用状态
	public static boolean isQuickUsing(ServerPlayer player) {
		return ENGINE.active(player);
	}

	// 服务端每 tick 推进快捷持续使用倒计时
	public static void tick(ServerPlayer player) {
		ENGINE.tick(player);
	}

	// 退出或切维度时停止快捷持续使用
	public static void clear(ServerPlayer player) {
		ENGINE.stop(player);
	}

	private static class ServerQuickUseHost implements QuickUseEngine.Host<ServerPlayer, ItemStack> {
		@Override
		public UUID id(ServerPlayer player) {
			return player.getUUID();
		}

		@Override
		public boolean available(ServerPlayer player) {
			if (!player.isAlive() || player.isRemoved() || player.isSpectator() || !HuntingModeApi.isActive(player)) {
				return false;
			}
			ItemStack weapon = HuntingModeApi.getWeapon(player);
			return weapon != null && !weapon.isEmpty() && HuntingModeApi.isCurrentWeapon(player, weapon);
		}

		@Override
		public boolean usingItem(ServerPlayer player) {
			return player.isUsingItem();
		}

		@Override
		public boolean onCooldown(ServerPlayer player, ItemStack stack) {
			return player.getCooldowns().isOnCooldown(stack.getItem());
		}

		@Override
		public QuickUseEngine.Kind kind(ServerPlayer player, ItemStack stack) {
			if (stack == null || stack.isEmpty()) {
				return QuickUseEngine.Kind.NONE;
			}
			Item item = stack.getItem();
			if (item instanceof ThrowablePotionItem || item instanceof SnowballItem || item instanceof EggItem
					|| item instanceof EnderpearlItem || item instanceof ExperienceBottleItem) {
				return QuickUseEngine.Kind.THROWABLE;
			}
			if (item instanceof PotionItem) {
				return QuickUseEngine.Kind.POTION;
			}
			if (stack.isEdible()) {
				return QuickUseEngine.Kind.FOOD;
			}
			return QuickUseEngine.Kind.NONE;
		}

		@Override
		public boolean canEat(ServerPlayer player, ItemStack stack) {
			FoodProperties food = stack.getFoodProperties(player);
			return food != null && player.canEat(food.canAlwaysEat());
		}

		@Override
		public ItemStack slot(ServerPlayer player, int index) {
			return player.getInventory().getItem(index);
		}

		@Override
		public ItemStack copy(ItemStack stack) {
			return stack == null ? ItemStack.EMPTY : stack.copy();
		}

		@Override
		public int count(ItemStack stack) {
			return stack == null ? 0 : stack.getCount();
		}

		@Override
		public boolean sameStack(ItemStack left, ItemStack right) {
			if (left == null || right == null || left.isEmpty() || right.isEmpty()) {
				return false;
			}
			return ItemStack.isSameItemSameTags(left, right);
		}

		@Override
		public boolean sameIdentity(ItemStack left, ItemStack right) {
			return left == right;
		}

		@Override
		public ItemStack empty() {
			return ItemStack.EMPTY;
		}

		@Override
		public void setSlot(ServerPlayer player, int index, ItemStack stack) {
			player.getInventory().setItem(index, normalize(stack));
		}

		@Override
		public void setOffhand(ServerPlayer player, ItemStack stack) {
			player.setItemInHand(InteractionHand.OFF_HAND, normalize(stack));
		}

		@Override
		public void sync(ServerPlayer player) {
			player.getInventory().setChanged();
			player.inventoryMenu.broadcastChanges();
		}

		@Override
		public void giveBack(ServerPlayer player, ItemStack stack) {
			if (stack == null || stack.isEmpty()) {
				return;
			}
			player.getInventory().add(stack);
			if (!stack.isEmpty()) {
				player.drop(stack, false);
			}
		}

		@Override
		public int beginUse(ServerPlayer player, ItemStack stack) {
			int duration = ForgeEventFactory.onItemUseStart(player, stack, stack.getUseDuration());
			if (duration <= 0) {
				return 0;
			}
			return duration;
		}

		@Override
		public int tickUse(ServerPlayer player, ItemStack stack, int remaining) {
			return ForgeEventFactory.onItemUseTick(player, stack, remaining);
		}

		@Override
		public void useTick(ServerPlayer player, ItemStack stack, int remaining) {
			stack.onUseTick(player.level(), player, remaining);
		}

		@Override
		public ItemStack finishUse(ServerPlayer player, int slot, ItemStack stack, int remaining) {
			ItemStack copy = stack.copy();
			ItemStack finished = stack.finishUsingItem(player.level(), player);
			ItemStack result = ForgeEventFactory.onItemUseFinish(player, copy, remaining, finished);
			return result == null ? ItemStack.EMPTY : result;
		}

		@Override
		public void stopUse(ServerPlayer player, ItemStack stack, int remaining) {
			if (stack == null || stack.isEmpty()) {
				return;
			}
			if (!ForgeEventFactory.onUseItemStop(player, stack, remaining)) {
				stack.releaseUsing(player.level(), player, remaining);
			}
		}

		@Override
		public ItemStack offhand(ServerPlayer player) {
			return player.getOffhandItem();
		}

		@Override
		public QuickUseEngine.UseOutcome<ItemStack> useOffhand(ServerPlayer player) {
			ItemStack held = player.getOffhandItem();
			InteractionResultHolder<ItemStack> result = held.use(player.level(), player, InteractionHand.OFF_HAND);
			ItemStack outcome = result.getObject() == null ? player.getOffhandItem() : result.getObject();
			return new QuickUseEngine.UseOutcome<>(result.getResult().consumesAction(), outcome);
		}

		// 把空栈统一折叠为空物品
		private static ItemStack normalize(ItemStack stack) {
			if (stack == null || stack.isEmpty()) {
				return ItemStack.EMPTY;
			}
			return stack;
		}
	}
}