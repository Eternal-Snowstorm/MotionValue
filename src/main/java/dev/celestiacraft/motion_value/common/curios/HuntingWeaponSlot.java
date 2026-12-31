package dev.celestiacraft.motion_value.common.curios;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeApi;
import dev.celestiacraft.motion_value.api.move.MoveRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.event.CurioEquipEvent;
import top.theillusivec4.curios.api.event.CurioUnequipEvent;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;

import java.util.Set;

@Mod.EventBusSubscriber(modid = MotionValue.MODID)
public class HuntingWeaponSlot {
	public static final String SLOT = "hunting_weapon";
	private static volatile Set<ResourceLocation> clientWeapons = Set.of();

	private HuntingWeaponSlot() {
	}

	public static void register() {
		CuriosApi.registerCurioPredicate(MotionValue.loadResource(SLOT), (result) -> {
			return accepts(result.slotContext(), result.stack());
		});
	}

	public static void updateClient(Set<ResourceLocation> weapons) {
		clientWeapons = Set.copyOf(weapons);
	}

	// Curios 以文件相对路径为槽名，只使用首个非外观槽
	public static ItemStack get(Player player) {
		ICurioStacksHandler handler = CuriosApi.getCuriosInventory(player).resolve()
				.flatMap((inventory) -> {
					return inventory.getStacksHandler(SLOT);
				}).orElse(null);
		if (handler == null || handler.getStacks().getSlots() == 0) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = handler.getStacks().getStackInSlot(0);
		return registered(player, stack) ? stack : ItemStack.EMPTY;
	}

	private static boolean registered(LivingEntity entity, ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		if (entity == null || entity.level().isClientSide) {
			return clientWeapons.contains(ForgeRegistries.ITEMS.getKey(stack.getItem()));
		}
		return MoveRegistry.INSTANCE.snapshot().weapon(stack.getItem()).isPresent();
	}

	private static boolean accepts(SlotContext slot, ItemStack stack) {
		return SLOT.equals(slot.identifier()) && slot.index() == 0 && !slot.cosmetic() && registered(slot.entity(), stack);
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void equip(CurioEquipEvent event) {
		SlotContext slot = event.getSlotContext();
		if (SLOT.equals(slot.identifier()) && (!(event.getEntity() instanceof Player player)
				|| HuntingModeApi.isActive(player) || !accepts(slot, event.getStack()))) {
			event.setResult(Event.Result.DENY);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void unequip(CurioUnequipEvent event) {
		if (SLOT.equals(event.getSlotContext().identifier()) && event.getEntity() instanceof Player player
				&& HuntingModeApi.isActive(player)) {
			event.setResult(Event.Result.DENY);
		}
	}
}
