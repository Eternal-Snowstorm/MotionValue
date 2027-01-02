package dev.celestiacraft.motion_value.api.resource;

import lombok.Getter;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public class WeaponResourceContext {
	@Getter
	private final @Nullable Player player;
	@Getter
	private final @Nullable ItemStack weapon;

	public WeaponResourceContext(@Nullable Player player, @Nullable ItemStack weapon) {
		this.player = player;
		this.weapon = weapon;
	}

	public boolean isServerPlayer() {
		return player instanceof net.minecraft.server.level.ServerPlayer;
	}
}