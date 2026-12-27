package dev.celestiacraft.motion_value;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;


@Mod(MotionValue.MODID)
public class MotionValue {
	public static final String MODID = "motion_value";
	public static final String NAME = "Motion Value";
	public static final Logger LOGGER = LogManager.getLogger(NAME);


	public MotionValue(FMLJavaModLoadingContext context) {
		IEventBus bus = context.getModEventBus();
	}

	public static ResourceLocation loadResource(String path) {
		return ResourceLocation.fromNamespaceAndPath(MODID, path);
	}
}
