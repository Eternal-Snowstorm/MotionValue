package dev.celestiacraft.motion_value.api.enhancement;

import dev.celestiacraft.motion_value.api.hunting.HuntingModeApi;
import dev.celestiacraft.motion_value.api.modifier.ModifierApi;
import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.modifier.ModifierSnapshot;
import dev.celestiacraft.motion_value.api.rule.Condition;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class WeaponEnhancementApi {
	private static final Map<UUID, EnhancementSession> SERVER = new ConcurrentHashMap<>();
	private static final Map<UUID, EnhancementSession> CLIENT = new ConcurrentHashMap<>();

	private WeaponEnhancementApi() {
	}

	// 以玩家和当前武器推进布尔标记倒计时
	public static void tick(ServerPlayer player, ItemStack weapon) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(weapon, "weapon");
		if (weapon.isEmpty()) {
			return;
		}
		EnhancementSession session = serverSession(player, weapon, true);
		if (session != null) {
			session.tick();
		}
	}

	// 单人游戏两侧共用进程，只释放发起侧的会话
	public static void clear(Player player) {
		Objects.requireNonNull(player, "player");
		UUID id = player.getUUID();
		if (player instanceof ServerPlayer) {
			EnhancementSession session = SERVER.remove(id);
			if (session != null) {
				session.clear();
			}
		} else {
			CLIENT.remove(id);
		}
	}

	// 导出当前侧强化态标签供同步或会话暂存
	public static CompoundTag save(Player player) {
		Objects.requireNonNull(player, "player");
		EnhancementSession session = player instanceof ServerPlayer
				? SERVER.get(player.getUUID())
				: CLIENT.get(player.getUUID());
		if (session == null) {
			return new CompoundTag();
		}
		return session.toTag();
	}

	// 客户端建立只读镜像, 不触发事件与同步
	public static void load(Player player, CompoundTag tag) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(tag, "tag");
		if (player instanceof ServerPlayer) {
			throw new IllegalStateException("Enhancement load is client-only");
		}
		UUID id = player.getUUID();
		ItemStack weapon = HuntingModeApi.getWeapon(player);
		if (weapon == null || weapon.isEmpty()
				|| WeaponEnhancementRegistry.getBoundEnhancements(weapon.getItem()).isEmpty()) {
			CLIENT.remove(id);
			return;
		}
		EnhancementSession mirror = new EnhancementSession(weapon, player, true, null, null, null);
		mirror.applyTag(tag);
		CLIENT.put(id, mirror);
	}

	// 查询当前武器绑定的全部强化态标识
	public static List<ResourceLocation> getBoundEnhancements(Player player, ItemStack weapon) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(weapon, "weapon");
		if (weapon.isEmpty()) {
			return List.of();
		}
		EnhancementSession session = sessionFor(player, weapon);
		if (session != null) {
			return List.copyOf(WeaponEnhancementRegistry.getBoundEnhancements(weapon.getItem()));
		}
		return List.of();
	}

	public static List<ResourceLocation> getBoundEnhancements(Player player) {
		return getBoundEnhancements(player, currentWeapon(player));
	}

	// 查询当前武器已经激活的强化态
	public static List<ResourceLocation> getActiveEnhancements(Player player, ItemStack weapon) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(weapon, "weapon");
		EnhancementSession session = sessionFor(player, weapon);
		if (session == null) {
			return List.of();
		}
		return session.getActiveEnhancements();
	}

	public static List<ResourceLocation> getActiveEnhancements(Player player) {
		return getActiveEnhancements(player, currentWeapon(player));
	}

	// 判断强化态是否绑定到当前武器
	public static boolean isAvailable(Player player, ItemStack weapon, ResourceLocation id) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(weapon, "weapon");
		EnhancementSession session = sessionFor(player, weapon);
		return session != null && session.isAvailable(id);
	}

	public static boolean isAvailable(Player player, ResourceLocation id) {
		return isAvailable(player, currentWeapon(player), id);
	}

	// 判断等级或布尔强化态是否处于激活状态
	public static boolean isActive(Player player, ItemStack weapon, ResourceLocation id) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(weapon, "weapon");
		EnhancementSession session = sessionFor(player, weapon);
		return session != null && session.isActive(id);
	}

	public static boolean isActive(Player player, ResourceLocation id) {
		return isActive(player, currentWeapon(player), id);
	}

	// 读取等级强化态当前等级, 非激活为 0
	public static int getLevel(Player player, ItemStack weapon, ResourceLocation id) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(weapon, "weapon");
		EnhancementSession session = sessionFor(player, weapon);
		if (session == null) {
			return 0;
		}
		return session.getLevel(id);
	}

	public static int getLevel(Player player, ResourceLocation id) {
		return getLevel(player, currentWeapon(player), id);
	}

	// 读取布尔标记剩余倒计时, 不自动计时为 0
	public static int getRemainingTicks(Player player, ItemStack weapon, ResourceLocation id) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(weapon, "weapon");
		EnhancementSession session = sessionFor(player, weapon);
		if (session == null) {
			return 0;
		}
		return session.getRemainingTicks(id);
	}

	public static int getRemainingTicks(Player player, ResourceLocation id) {
		return getRemainingTicks(player, currentWeapon(player), id);
	}

	// 查询强化态定义是否声明支持集中模式
	public static boolean supportsFocusMode(ResourceLocation id) {
		EnhancementDefinition definition = WeaponEnhancementRegistry.getDefinition(id);
		return definition != null && definition.supportsFocusMode();
	}

	// 查询集中模式开关是否开启
	public static boolean isFocusModeEnabled(Player player, ItemStack weapon, ResourceLocation id) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(weapon, "weapon");
		EnhancementSession session = sessionFor(player, weapon);
		return session != null && session.isFocusModeEnabled(id);
	}

	public static boolean isFocusModeEnabled(Player player, ResourceLocation id) {
		return isFocusModeEnabled(player, currentWeapon(player), id);
	}

	// 开关支持集中模式的激活强化态
	public static boolean setFocusModeEnabled(ServerPlayer player, ItemStack weapon, ResourceLocation id,
			boolean enabled) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(weapon, "weapon");
		EnhancementSession session = mutableSession(player, weapon);
		return session.setFocusModeEnabled(id, enabled);
	}

	public static boolean setFocusModeEnabled(ServerPlayer player, ResourceLocation id, boolean enabled) {
		return setFocusModeEnabled(player, currentWeapon(player), id, enabled);
	}

	// 进入等级强化态或在已激活时修改等级
	public static boolean enterLevel(ServerPlayer player, ItemStack weapon, ResourceLocation id, int level,
			RuleValues values) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(weapon, "weapon");
		Objects.requireNonNull(values, "values");
		EnhancementSession session = mutableSession(player, weapon);
		return session.enterLevel(id, level, values);
	}

	public static boolean enterLevel(ServerPlayer player, ItemStack weapon, ResourceLocation id, int level) {
		return enterLevel(player, weapon, id, level, RuleValues.EMPTY);
	}

	public static boolean enterLevel(ServerPlayer player, ResourceLocation id, int level, RuleValues values) {
		return enterLevel(player, currentWeapon(player), id, level, values);
	}

	public static boolean enterLevel(ServerPlayer player, ResourceLocation id, int level) {
		return enterLevel(player, currentWeapon(player), id, level, RuleValues.EMPTY);
	}

	// 限幅设置等级并在等级归零时退出
	public static boolean setLevel(ServerPlayer player, ItemStack weapon, ResourceLocation id, int level) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(weapon, "weapon");
		EnhancementSession session = mutableSession(player, weapon);
		return session.setLevel(id, level);
	}

	public static boolean setLevel(ServerPlayer player, ResourceLocation id, int level) {
		return setLevel(player, currentWeapon(player), id, level);
	}

	// 按增量调整等级并在上下限截断
	public static boolean addLevel(ServerPlayer player, ItemStack weapon, ResourceLocation id, int delta) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(weapon, "weapon");
		EnhancementSession session = mutableSession(player, weapon);
		return session.addLevel(id, delta);
	}

	public static boolean addLevel(ServerPlayer player, ResourceLocation id, int delta) {
		return addLevel(player, currentWeapon(player), id, delta);
	}

	// 满足进入条件后点亮或刷新布尔标记
	public static boolean enterFlag(ServerPlayer player, ItemStack weapon, ResourceLocation id, RuleValues values) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(weapon, "weapon");
		Objects.requireNonNull(values, "values");
		EnhancementSession session = mutableSession(player, weapon);
		return session.enterFlag(id, values);
	}

	public static boolean enterFlag(ServerPlayer player, ItemStack weapon, ResourceLocation id) {
		return enterFlag(player, weapon, id, RuleValues.EMPTY);
	}

	public static boolean enterFlag(ServerPlayer player, ResourceLocation id, RuleValues values) {
		return enterFlag(player, currentWeapon(player), id, values);
	}

	public static boolean enterFlag(ServerPlayer player, ResourceLocation id) {
		return enterFlag(player, currentWeapon(player), id, RuleValues.EMPTY);
	}

	// 仅刷新已经点亮的布尔标记
	public static boolean refreshFlag(ServerPlayer player, ItemStack weapon, ResourceLocation id) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(weapon, "weapon");
		EnhancementSession session = mutableSession(player, weapon);
		return session.refreshFlag(id);
	}

	public static boolean refreshFlag(ServerPlayer player, ResourceLocation id) {
		return refreshFlag(player, currentWeapon(player), id);
	}

	// 主动熄灭已点亮的布尔标记
	public static boolean extinguishFlag(ServerPlayer player, ItemStack weapon, ResourceLocation id) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(weapon, "weapon");
		EnhancementSession session = mutableSession(player, weapon);
		return session.extinguishFlag(id);
	}

	public static boolean extinguishFlag(ServerPlayer player, ResourceLocation id) {
		return extinguishFlag(player, currentWeapon(player), id);
	}

	// 按定义类型退出强化态
	public static boolean exit(ServerPlayer player, ItemStack weapon, ResourceLocation id) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(weapon, "weapon");
		EnhancementSession session = mutableSession(player, weapon);
		return session.exit(id);
	}

	public static boolean exit(ServerPlayer player, ResourceLocation id) {
		return exit(player, currentWeapon(player), id);
	}

	// 供命中前事件和其他来源在同一阶段合并
	public static List<ModifierEntry> entries(Player player) {
		EnhancementSession session = sessionFor(player, currentWeapon(player));
		return session == null ? List.of() : session.entries();
	}

	// 汇总激活强化态当前的稳定修正快照
	public static ModifierSnapshot modifiers(Player player, ItemStack weapon) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(weapon, "weapon");
		EnhancementSession session = sessionFor(player, weapon);
		if (session == null) {
			return ModifierApi.snapshot(List.of());
		}
		return session.modifiers();
	}

	public static ModifierSnapshot modifiers(Player player) {
		return modifiers(player, currentWeapon(player));
	}

	private static EnhancementSession sessionFor(Player player, ItemStack weapon) {
		if (player instanceof ServerPlayer serverPlayer) {
			return serverSession(serverPlayer, weapon, true);
		}
		return clientSession(player, weapon);
	}

	private static EnhancementSession serverSession(ServerPlayer player, ItemStack weapon, boolean create) {
		UUID id = player.getUUID();
		EnhancementSession existing = SERVER.get(id);
		if (!HuntingModeApi.isCurrentWeapon(player, weapon)) {
			return null;
		}
		Item item = weapon.getItem();
		if (existing != null && existing.getItemStack() != weapon) {
			SERVER.remove(id, existing);
			existing.clear();
			existing = null;
		}
		if (WeaponEnhancementRegistry.getBoundEnhancements(item).isEmpty()) {
			return null;
		}
		if (existing != null) {
			existing.setWeapon(weapon);
			return existing;
		}
		if (!create) {
			return null;
		}
		EnhancementSession created = createServerSession(player, weapon);
		EnhancementSession raced = SERVER.putIfAbsent(id, created);
		if (raced != null) {
			raced.setWeapon(weapon);
			return raced;
		}
		return created;
	}

	private static EnhancementSession clientSession(Player player, ItemStack weapon) {
		EnhancementSession existing = CLIENT.get(player.getUUID());
		if (existing == null || !HuntingModeApi.isCurrentWeapon(player, weapon)) {
			return null;
		}
		if (existing.getItemStack() == null || existing.getItemStack().getItem() != weapon.getItem()) {
			return null;
		}
		existing.setWeapon(weapon);
		return existing;
	}

	private static EnhancementSession createServerSession(ServerPlayer player, ItemStack weapon) {
		EnhancementSession.ConditionTester tester = new EnhancementSession.ConditionTester() {
			@Override
			public boolean test(Condition condition, RuleContext context) {
				return condition.test(context);
			}
		};
		Runnable sync = new Runnable() {
			@Override
			public void run() {
				HuntingModeApi.sync(player);
			}
		};
		return new EnhancementSession(weapon, player, false, WeaponEnhancementEvents::post, sync, tester);
	}

	private static EnhancementSession mutableSession(ServerPlayer player, ItemStack weapon) {
		EnhancementSession session = serverSession(player, weapon, true);
		if (session == null) {
			throw new IllegalArgumentException("Enhancement is not available for this weapon");
		}
		return session;
	}

	private static ItemStack currentWeapon(Player player) {
		Objects.requireNonNull(player, "player");
		return Objects.requireNonNull(HuntingModeApi.getWeapon(player), "weapon");
	}
}