package dev.celestiacraft.motion_value.api.resource;

import dev.celestiacraft.motion_value.api.hunting.HuntingModeApi;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class WeaponResourceApi {
	private static final Map<UUID, ResourceSession> SERVER = new ConcurrentHashMap<>();
	private static final Map<UUID, ResourceSession> CLIENT = new ConcurrentHashMap<>();
	private static final Consumer<WeaponResourceEvents.WeaponResourceEvent> PUBLISHER =
			new Consumer<WeaponResourceEvents.WeaponResourceEvent>() {
				@Override
				public void accept(WeaponResourceEvents.WeaponResourceEvent event) {
					WeaponResourceEvents.post(event);
				}
			};
	private static final Consumer<WeaponResourceEvents.WeaponResourceEvent> NO_EVENTS =
			new Consumer<WeaponResourceEvents.WeaponResourceEvent>() {
				@Override
				public void accept(WeaponResourceEvents.WeaponResourceEvent event) {
				}
			};
	private static final Runnable NO_SYNC = new Runnable() {
		@Override
		public void run() {
		}
	};

	private WeaponResourceApi() {
	}

	// 以玩家和当前武器推进资源状态
	public static void tick(ServerPlayer player, ItemStack weapon) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(weapon, "weapon");
		UUID playerId = player.getUUID();
		if (!HuntingModeApi.isCurrentWeapon(player, weapon)) {
			return;
		}
		WeaponResourceProfile profile = WeaponResourceRegistry.getProfile(weapon.getItem());
		if (profile == null) {
			removeServer(playerId);
			return;
		}
		ResourceSession session = SERVER.get(playerId);
		if (session == null || session.isDetached()
				|| !session.getProfile().getWeaponId().equals(profile.getWeaponId())) {
			if (session != null) {
				session.detach();
			}
			session = newServerSession(player, weapon, profile);
			SERVER.put(playerId, session);
			HuntingModeApi.sync(player);
		}
		session.setWeapon(weapon);
		session.tick();
	}

	// 仅清理本侧会话, 不触发网络回发
	public static void clear(Player player) {
		Objects.requireNonNull(player, "player");
		UUID playerId = player.getUUID();
		if (player instanceof ServerPlayer) {
			ResourceSession server = SERVER.remove(playerId);
			if (server != null) {
				server.detach();
			}
		} else {
			ResourceSession client = CLIENT.remove(playerId);
			if (client != null) {
				client.detach();
			}
		}
	}

	// 导出当前状态供同步或会话暂存
	public static CompoundTag save(Player player) {
		Objects.requireNonNull(player, "player");
		ResourceSession session = player instanceof ServerPlayer
				? SERVER.get(player.getUUID()) : CLIENT.get(player.getUUID());
		if (session == null || session.isDetached()) {
			return new CompoundTag();
		}
		return session.toTag();
	}

	// 客户端只读装载镜像, 不写回服务端
	public static void load(Player player, CompoundTag tag) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(tag, "tag");
		if (player instanceof ServerPlayer) {
			throw new IllegalStateException("Weapon resource load is client-side only");
		}
		UUID playerId = player.getUUID();
		ItemStack weapon = HuntingModeApi.getWeapon(player);
		WeaponResourceProfile profile = weapon == null || weapon.isEmpty()
				? null : WeaponResourceRegistry.getProfile(weapon.getItem());
		ResourceSession old = CLIENT.remove(playerId);
		if (old != null) {
			old.detach();
		}
		if (profile == null) {
			return;
		}
		if (tag.contains("weapon", Tag.TAG_STRING)) {
			ResourceLocation tagWeapon = ResourceLocation.tryParse(tag.getString("weapon"));
			if (tagWeapon != null && !tagWeapon.equals(profile.getWeaponId())) {
				return;
			}
		}
		CLIENT.put(playerId, ResourceSession.fromTag(profile, player, weapon, tag, NO_EVENTS, NO_SYNC));
	}

	public static boolean isAvailable(Player player, ItemStack weapon, ResourceLocation resourceId) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(weapon, "weapon");
		Objects.requireNonNull(resourceId, "resourceId");
		if (!HuntingModeApi.isCurrentWeapon(player, weapon)) {
			return false;
		}
		WeaponResourceProfile profile = WeaponResourceRegistry.getProfile(weapon.getItem());
		return profile != null && profile.getBinding(resourceId) != null
				&& WeaponResourceRegistry.getDefinition(resourceId) != null;
	}

	public static boolean isAvailable(Player player, ResourceLocation resourceId) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(resourceId, "resourceId");
		ItemStack weapon = HuntingModeApi.getWeapon(player);
		return weapon != null && isAvailable(player, weapon, resourceId);
	}

	public static List<ResourceLocation> getResourceIds(Player player, ItemStack weapon) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(weapon, "weapon");
		if (!HuntingModeApi.isCurrentWeapon(player, weapon)) {
			return List.of();
		}
		WeaponResourceProfile profile = WeaponResourceRegistry.getProfile(weapon.getItem());
		if (profile == null) {
			return List.of();
		}
		List<ResourceLocation> result = new ArrayList<>();
		for (WeaponResourceProfile.Binding binding : profile.getBindings()) {
			result.add(binding.getResourceId());
		}
		return result;
	}

	public static List<ResourceLocation> getResourceIds(Player player) {
		Objects.requireNonNull(player, "player");
		ItemStack weapon = HuntingModeApi.getWeapon(player);
		if (weapon == null || weapon.isEmpty()) {
			return List.of();
		}
		return getResourceIds(player, weapon);
	}

	public static MeterView meter(Player player, ItemStack weapon, ResourceLocation resourceId) {
		ResourceSession session = requireSession(player, weapon);
		ResourceSession.Slot slot = requireBoundSlot(session, resourceId);
		if (slot.definition.getMeter() == null) {
			throw new IllegalArgumentException("Resource has no meter view: " + resourceId);
		}
		return new MeterView(session, slot);
	}

	public static MeterView meter(Player player, ResourceLocation resourceId) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(resourceId, "resourceId");
		return meter(player, HuntingModeApi.getWeapon(player), resourceId);
	}

	public static LoadoutView loadout(Player player, ItemStack weapon, ResourceLocation resourceId) {
		ResourceSession session = requireSession(player, weapon);
		ResourceSession.Slot slot = requireBoundSlot(session, resourceId);
		if (slot.definition.getLoadout() == null) {
			throw new IllegalArgumentException("Resource has no loadout view: " + resourceId);
		}
		return new LoadoutView(session, slot);
	}

	public static LoadoutView loadout(Player player, ResourceLocation resourceId) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(resourceId, "resourceId");
		return loadout(player, HuntingModeApi.getWeapon(player), resourceId);
	}

	public static SequenceView sequence(Player player, ItemStack weapon, ResourceLocation resourceId) {
		ResourceSession session = requireSession(player, weapon);
		ResourceSession.Slot slot = requireBoundSlot(session, resourceId);
		if (slot.definition.getSequence() == null) {
			throw new IllegalArgumentException("Resource has no sequence view: " + resourceId);
		}
		return new SequenceView(session, slot);
	}

	public static SequenceView sequence(Player player, ResourceLocation resourceId) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(resourceId, "resourceId");
		return sequence(player, HuntingModeApi.getWeapon(player), resourceId);
	}

	public static void reset(Player player, ItemStack weapon, ResourceLocation resourceId) {
		ResourceSession session = requireSession(player, weapon);
		ResourceSession.Slot slot = requireBoundSlot(session, resourceId);
		session.resetSlot(slot);
	}

	public static void reset(Player player, ResourceLocation resourceId) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(resourceId, "resourceId");
		reset(player, HuntingModeApi.getWeapon(player), resourceId);
	}

	public static void resetAll(Player player, ItemStack weapon) {
		requireSession(player, weapon).resetAll();
	}

	public static void resetAll(Player player) {
		Objects.requireNonNull(player, "player");
		resetAll(player, HuntingModeApi.getWeapon(player));
	}

	private static ResourceSession requireSession(Player player, ItemStack weapon) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(weapon, "weapon");
		if (!HuntingModeApi.isCurrentWeapon(player, weapon)) {
			throw new IllegalArgumentException("Expected the current hunting weapon stack");
		}
		WeaponResourceProfile profile = WeaponResourceRegistry.getProfile(weapon.getItem());
		if (profile == null) {
			throw new IllegalArgumentException("Weapon has no resource profile");
		}
		UUID playerId = player.getUUID();
		if (player instanceof ServerPlayer) {
			ResourceSession session = SERVER.get(playerId);
			if (session == null || session.isDetached()
					|| !session.getProfile().getWeaponId().equals(profile.getWeaponId())) {
				if (session != null) {
					session.detach();
				}
				session = newServerSession((ServerPlayer) player, weapon, profile);
				SERVER.put(playerId, session);
			}
			session.setWeapon(weapon);
			return session;
		}
		ResourceSession mirror = CLIENT.get(playerId);
		if (mirror == null || mirror.isDetached()
				|| !mirror.getProfile().getWeaponId().equals(profile.getWeaponId())) {
			throw new IllegalStateException("Weapon resource state is not synced");
		}
		mirror.setWeapon(weapon);
		return mirror;
	}

	private static ResourceSession.Slot requireBoundSlot(ResourceSession session, ResourceLocation resourceId) {
		Objects.requireNonNull(resourceId, "resourceId");
		ResourceSession.Slot slot = session.getSlot(resourceId);
		if (slot == null) {
			throw new IllegalArgumentException("Resource is not bound for weapon: " + resourceId);
		}
		return slot;
	}

	private static void removeServer(UUID playerId) {
		ResourceSession session = SERVER.remove(playerId);
		if (session != null) {
			session.detach();
		}
	}

	private static ResourceSession newServerSession(ServerPlayer player, ItemStack weapon,
			WeaponResourceProfile profile) {
		Runnable sync = new Runnable() {
			@Override
			public void run() {
				HuntingModeApi.sync(player);
			}
		};
		return new ResourceSession(profile, player, weapon, true, PUBLISHER, sync);
	}
}