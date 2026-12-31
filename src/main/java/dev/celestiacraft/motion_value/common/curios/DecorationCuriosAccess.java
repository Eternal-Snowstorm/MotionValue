package dev.celestiacraft.motion_value.common.curios;

import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

interface DecorationCuriosAccess {
	Map<UUID, AttributeModifier> getModifiers(int level);

	Set<AttributeModifier> getCachedModifiers(int level);

	void addModifier(int level, AttributeModifier modifier);

	void removeModifier(int level, UUID uuid);

	void realize(int level);
}