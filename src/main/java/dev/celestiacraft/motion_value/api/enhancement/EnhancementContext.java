package dev.celestiacraft.motion_value.api.enhancement;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public class EnhancementContext {
	private final @Nullable Player player;
	private final @Nullable ItemStack weapon;

	// 绑定玩家与当前武器上下文
	public EnhancementContext(@Nullable Player player, @Nullable ItemStack weapon) {
		this.player = player;
		this.weapon = weapon;
	}

	@Nullable
	public Player getPlayer() {
		return player;
	}

	@Nullable
	public ItemStack getWeapon() {
		return weapon;
	}
}