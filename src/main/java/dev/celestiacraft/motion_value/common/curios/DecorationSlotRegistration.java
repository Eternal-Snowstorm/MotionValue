package dev.celestiacraft.motion_value.common.curios;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.decoration.DecorationSlotApi;
import dev.celestiacraft.motion_value.api.decoration.DecorationSlotRules;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.SlotResult;

import java.util.concurrent.atomic.AtomicBoolean;

@Mod.EventBusSubscriber(modid = MotionValue.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public class DecorationSlotRegistration {
	private static final AtomicBoolean REGISTERED = new AtomicBoolean();

	private DecorationSlotRegistration() {
	}

	@SubscribeEvent
	public static void setup(FMLCommonSetupEvent event) {
		event.enqueueWork(() -> {
			registerPredicates();
		});
	}

	// 注册四个等级谓词，重复调用忽略
	public static void registerPredicates() {
		if (!REGISTERED.compareAndSet(false, true)) {
			return;
		}
		for (int level = DecorationSlotRules.MIN_LEVEL; level <= DecorationSlotRules.MAX_LEVEL; level++) {
			int slotLevel = level;
			CuriosApi.registerCurioPredicate(DecorationSlotApi.slotId(level), (result) -> {
				return accepts(slotLevel, result);
			});
		}
	}

	private static boolean accepts(int slotLevel, SlotResult result) {
		SlotContext context = result.slotContext();
		if (context.cosmetic()) {
			return false;
		}
		if (!DecorationSlotRules.slotName(slotLevel).equals(context.identifier())) {
			return false;
		}
		return DecorationSlotApi.accepts(slotLevel, result.stack());
	}
}