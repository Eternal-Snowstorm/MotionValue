package dev.celestiacraft.motion_value.api.resource;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public class WeaponResourceContext {
	private final @Nullable Player player;
	private final @Nullable ItemStack weapon;

	public WeaponResourceContext(@Nullable Player player, @Nullable ItemStack weapon) {
		this.player = player;
		this.weapon = weapon;
	}

	public @Nullable Player getPlayer() {
		return player;
	}

	public @Nullable ItemStack getWeapon() {
		return weapon;
	}

	public boolean isServerPlayer() {
		return player instanceof net.minecraft.server.level.ServerPlayer;
	}
}