package dev.celestiacraft.motion_value.api.hunting;

import dev.celestiacraft.motion_value.api.enhancement.WeaponEnhancementApi;
import dev.celestiacraft.motion_value.api.resource.WeaponResourceApi;
import dev.celestiacraft.motion_value.common.curios.HuntingWeaponSlot;
import dev.celestiacraft.motion_value.common.network.HuntingNetwork;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;

public class HuntingModeApi {
	private static final String ACTIVE = "motion_value:hunting";
	private static final String STATE = "motion_value:weapon_state";
	private static final Map<ServerPlayer, HuntingSession<ItemStack>> SESSIONS = new IdentityHashMap<>();

	private HuntingModeApi() {
	}

	public static ItemStack getWeapon(Player player) {
		return HuntingWeaponSlot.get(player);
	}

	// 带栈的资源入口也必须来自当前武器槽，拒绝旧视图与复制栈
	public static boolean isCurrentWeapon(Player player, ItemStack stack) {
		if (player instanceof ServerPlayer serverPlayer) {
			requireServer(serverPlayer);
			HuntingSession<ItemStack> session = SESSIONS.get(serverPlayer);
			if (session == null || session.weapon() != stack || !player.isAlive() || player.isRemoved()) {
				return false;
			}
		}
		return stack != null && !stack.isEmpty() && getWeapon(player) == stack;
	}

	public static boolean isActive(Player player) {
		if (player instanceof ServerPlayer serverPlayer) {
			HuntingSession<ItemStack> session = SESSIONS.get(serverPlayer);
			return session != null && session.isActive();
		}
		return player.getPersistentData().getBoolean(ACTIVE);
	}

	public static ItemStack getActiveWeapon(Player player) {
		if (!isActive(player)) {
			return ItemStack.EMPTY;
		}
		ItemStack weapon = getWeapon(player);
		if (player instanceof ServerPlayer serverPlayer && SESSIONS.get(serverPlayer).weapon() != weapon) {
			return ItemStack.EMPTY;
		}
		return weapon;
	}

	public static boolean tryActivate(ServerPlayer player) {
		requireServer(player);
		HuntingSession<ItemStack> session = refresh(player);
		HuntingModeEvent.Failure failure = session.activate(() -> {
			return player.isAlive() && !player.isRemoved() && SESSIONS.get(player) == session;
		}, () -> {
			return MinecraftForge.EVENT_BUS.post(new HuntingModeEvent.Request(player));
		}, () -> {
			return getWeapon(player);
		});
		if (failure != null) {
			MinecraftForge.EVENT_BUS.post(new HuntingModeEvent.Failed(player, failure));
			return false;
		}
		player.stopUsingItem();
		HuntingNetwork.mode(player, true);
		MinecraftForge.EVENT_BUS.post(new HuntingModeEvent.Activated(player));
		return true;
	}

	// 手动退出保留当前武器上下文，其他退出原因结束其生命周期
	public static void deactivate(ServerPlayer player, HuntingModeEvent.Exit reason) {
		requireServer(player);
		Objects.requireNonNull(reason, "reason");
		HuntingSession<ItemStack> session = SESSIONS.get(player);
		if (session == null) {
			return;
		}
		boolean active = session.deactivate();
		if (reason != HuntingModeEvent.Exit.MANUAL) {
			SESSIONS.remove(player);
			clear(player);
			if (reason != HuntingModeEvent.Exit.LOGOUT) {
				HuntingNetwork.state(player, new CompoundTag());
			}
		}
		if (active) {
			exited(player, reason);
		}
	}

	private static void exited(ServerPlayer player, HuntingModeEvent.Exit reason) {
		if (reason != HuntingModeEvent.Exit.LOGOUT) {
			HuntingNetwork.mode(player, false);
		}
		MinecraftForge.EVENT_BUS.post(new HuntingModeEvent.Deactivated(player, reason));
	}

	// 登录、重生和跨维度可能复用玩家对象或复制旧数据
	public static void reset(ServerPlayer player, HuntingModeEvent.Exit reason) {
		requireServer(player);
		boolean active = isActive(player);
		if (SESSIONS.containsKey(player)) {
			deactivate(player, reason);
		} else {
			clear(player);
		}
		if (!active && reason != HuntingModeEvent.Exit.LOGOUT) {
			HuntingNetwork.mode(player, false);
		}
	}

	public static void validateWeapon(ServerPlayer player) {
		requireServer(player);
		if (player.isAlive() && !player.isRemoved()) {
			refresh(player);
		}
	}

	private static void clear(Player player) {
		WeaponResourceApi.clear(player);
		WeaponEnhancementApi.clear(player);
		player.getPersistentData().remove(STATE);
		player.getPersistentData().remove(ACTIVE);
	}

	private static HuntingSession<ItemStack> refresh(ServerPlayer player) {
		HuntingSession<ItemStack> session = SESSIONS.computeIfAbsent(player, (key) -> {
			return new HuntingSession<>();
		});
		ItemStack current = getWeapon(player);
		boolean active = session.isActive();
		boolean hadWeapon = session.weapon() != null;
		if (session.replace(current.isEmpty() ? null : current) && hadWeapon) {
			clear(player);
			if (active) {
				exited(player, current.isEmpty() ? HuntingModeEvent.Exit.INVALID_WEAPON : HuntingModeEvent.Exit.WEAPON_CHANGED);
			}
		}
		return session;
	}

	public static void tick(ServerPlayer player) {
		requireServer(player);
		if (!player.isAlive() || player.isRemoved()) {
			deactivate(player, HuntingModeEvent.Exit.DEATH);
			return;
		}
		HuntingSession<ItemStack> session = refresh(player);
		ItemStack stack = session.weapon();
		if (stack != null) {
			WeaponResourceApi.tick(player, stack);
			WeaponEnhancementApi.tick(player, stack);
		}
		if (session.weapon() != stack) {
			return;
		}
		if (session.takeDirty() && SESSIONS.get(player) == session) {
			CompoundTag data = new CompoundTag();
			if (stack != null) {
				data.putString("item", ForgeRegistries.ITEMS.getKey(stack.getItem()).toString());
				data.put("resources", WeaponResourceApi.save(player));
				data.put("enhancements", WeaponEnhancementApi.save(player));
				player.getPersistentData().put(STATE, data);
			}
			HuntingNetwork.state(player, data);
		}
	}

	// 同一 tick 内多次修改合并发送，只有所有者接收武器数据
	public static void sync(ServerPlayer player) {
		requireServer(player);
		HuntingSession<ItemStack> session = SESSIONS.get(player);
		if (session != null) {
			session.markDirty();
		}
	}

	public static void clientMode(Player player, boolean active) {
		if (player.level().isClientSide) {
			player.getPersistentData().putBoolean(ACTIVE, active);
		}
	}

	public static boolean clientState(Player player, CompoundTag data) {
		if (!player.level().isClientSide) {
			return false;
		}
		if (data.isEmpty()) {
			clear(player);
			return true;
		}
		ItemStack weapon = getWeapon(player);
		if (weapon.isEmpty() || !data.getString("item").equals(ForgeRegistries.ITEMS.getKey(weapon.getItem()).toString())) {
			WeaponResourceApi.clear(player);
			WeaponEnhancementApi.clear(player);
			return false;
		}
		WeaponResourceApi.load(player, data.getCompound("resources"));
		WeaponEnhancementApi.load(player, data.getCompound("enhancements"));
		return true;
	}

	private static void requireServer(ServerPlayer player) {
		if (!player.serverLevel().getServer().isSameThread()) {
			throw new IllegalStateException("Hunting mode requires the server thread");
		}
	}
}