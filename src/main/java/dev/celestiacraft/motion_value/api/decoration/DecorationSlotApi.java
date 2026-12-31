package dev.celestiacraft.motion_value.api.decoration;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeApi;
import dev.celestiacraft.motion_value.common.curios.DecorationSlotManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class DecorationSlotApi {
	private static final Map<Item, EquipmentDecorationProvider> PROVIDERS = new ConcurrentHashMap<>();
	private static final Map<Item, DecorationLevelResolver> LEVEL_RESOLVERS = new ConcurrentHashMap<>();
	private static final EquipmentSlot[] ARMOR_SLOTS = new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
	private static final DecorationEquipment[] ARMOR_EQUIPMENT = new DecorationEquipment[]{DecorationEquipment.HEAD, DecorationEquipment.CHEST, DecorationEquipment.LEGS, DecorationEquipment.FEET};
	private static final String UUID_NAMESPACE = "motion_value:decoration_";

	private DecorationSlotApi() {
	}

	// 为武器或护甲物品注册槽位提供器，重复注册拒绝
	public static void registerProvider(Item item, EquipmentDecorationProvider provider) {
		Objects.requireNonNull(item, "item");
		Objects.requireNonNull(provider, "provider");
		if (PROVIDERS.putIfAbsent(item, provider) != null) {
			throw new IllegalArgumentException("Duplicate equipment decoration provider: " + item);
		}
	}

	// 注册固定等级的装饰品，等级范围 1-4
	public static void registerDecorationLevel(Item item, int level) {
		DecorationSlotRules.requireLevel(level);
		registerDecorationLevel(item, (stack) -> {
			return level;
		});
	}

	// 注册按物品实例解析等级的装饰品，重复注册拒绝
	public static void registerDecorationLevel(Item item, DecorationLevelResolver resolver) {
		Objects.requireNonNull(item, "item");
		Objects.requireNonNull(resolver, "resolver");
		if (LEVEL_RESOLVERS.putIfAbsent(item, resolver) != null) {
			throw new IllegalArgumentException("Duplicate decoration level resolver: " + item);
		}
	}

	// 未注册或非法等级返回 0，由谓词拒绝
	public static int getDecorationLevel(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return 0;
		}
		DecorationLevelResolver resolver = LEVEL_RESOLVERS.get(stack.getItem());
		if (resolver == null) {
			return 0;
		}
		int level = resolver.getLevel(stack);
		if (!DecorationSlotRules.validLevel(level)) {
			return 0;
		}
		return level;
	}

	// N 级槽位仅接受不高于 N 级的已注册装饰品
	public static boolean accepts(int slotLevel, ItemStack stack) {
		return DecorationSlotRules.accepts(slotLevel, getDecorationLevel(stack));
	}

	// 汇总当前武器与四件护甲各等级提供的槽位数
	public static DecorationSlotCounts getCounts(ServerPlayer player) {
		Objects.requireNonNull(player, "player");
		List<DecorationSlotCounts> contributions = new ArrayList<>();
		addContribution(contributions, player, HuntingModeApi.getWeapon(player), DecorationEquipment.WEAPON);
		for (int index = 0; index < ARMOR_SLOTS.length; index++) {
			ItemStack stack = player.getItemBySlot(ARMOR_SLOTS[index]);
			addContribution(contributions, player, stack, ARMOR_EQUIPMENT[index]);
		}
		return DecorationSlotCounts.sum(contributions);
	}

	private static void addContribution(List<DecorationSlotCounts> contributions, ServerPlayer player, ItemStack stack, DecorationEquipment equipment) {
		if (stack == null || stack.isEmpty()) {
			return;
		}
		EquipmentDecorationProvider provider = PROVIDERS.get(stack.getItem());
		if (provider == null) {
			return;
		}
		DecorationSlotCounts counts = provider.getSlots(player, stack, equipment);
		if (counts != null) {
			contributions.add(counts);
		}
	}

	public static int getSlots(ServerPlayer player, int level) {
		DecorationSlotRules.requireLevel(level);
		return getCounts(player).get(level);
	}

	// 使用方显式刷新，重算修饰器并通知技能重算
	public static void refresh(ServerPlayer player) {
		Objects.requireNonNull(player, "player");
		DecorationSlotManager.refresh(player);
	}

	public static ResourceLocation slotId(int level) {
		return MotionValue.loadResource(DecorationSlotRules.slotName(level));
	}

	public static String slotName(int level) {
		return DecorationSlotRules.slotName(level);
	}

	// 每等级固定 UUID，仅本库使用
	public static UUID uuid(int level) {
		DecorationSlotRules.requireLevel(level);
		return UUID.nameUUIDFromBytes((UUID_NAMESPACE + level).getBytes(StandardCharsets.UTF_8));
	}

	public static String modifierName(int level) {
		DecorationSlotRules.requireLevel(level);
		return UUID_NAMESPACE + level;
	}
}