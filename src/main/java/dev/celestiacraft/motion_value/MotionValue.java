package dev.celestiacraft.motion_value;

import dev.celestiacraft.motion_value.api.rule.HazardEffect;
import dev.celestiacraft.motion_value.api.rule.ProjectileEffect;
import dev.celestiacraft.motion_value.api.rule.RiderDamageEffect;
import dev.celestiacraft.motion_value.api.skill.SkillTriggers;
import dev.celestiacraft.motion_value.client.FeedbackConfig;
import dev.celestiacraft.motion_value.common.attack.DeflectionPhaseHandler;
import dev.celestiacraft.motion_value.common.curios.HuntingWeaponSlot;
import dev.celestiacraft.motion_value.common.network.CameraNetwork;
import dev.celestiacraft.motion_value.common.network.FeedbackNetwork;
import dev.celestiacraft.motion_value.common.network.HuntingNetwork;
import dev.celestiacraft.motion_value.common.network.WorldSourceNetwork;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;


@Mod(MotionValue.MODID)
public class MotionValue {
	public static final String MODID = "motion_value";
	public static final String NAME = "Motion Value";
	public static final Logger LOGGER = LogManager.getLogger(NAME);


	public MotionValue(FMLJavaModLoadingContext context) {
		context.registerConfig(ModConfig.Type.CLIENT, FeedbackConfig.SPEC);
		IEventBus bus = context.getModEventBus();
		bus.addListener(this::setup);
	}

	private void setup(FMLCommonSetupEvent event) {
		event.enqueueWork(() -> {
			SkillTriggers.ensureRegistered();
			RiderDamageEffect.register();
			ProjectileEffect.register();
			HazardEffect.register();
			DeflectionPhaseHandler.register();
			HuntingWeaponSlot.register();
			HuntingNetwork.register();
			WorldSourceNetwork.register();
			FeedbackNetwork.register();
			CameraNetwork.register();
		});
	}

	public static ResourceLocation loadResource(String path) {
		return ResourceLocation.fromNamespaceAndPath(MODID, path);
	}
}