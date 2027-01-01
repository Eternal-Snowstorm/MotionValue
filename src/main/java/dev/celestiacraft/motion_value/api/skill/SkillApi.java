package dev.celestiacraft.motion_value.api.skill;

import dev.celestiacraft.motion_value.api.enhancement.WeaponEnhancementApi;
import dev.celestiacraft.motion_value.api.enhancement.WeaponEnhancementRegistry;
import dev.celestiacraft.motion_value.api.event.RuleEvent;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeApi;
import dev.celestiacraft.motion_value.api.modifier.ModifierApi;
import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.modifier.ModifierSnapshot;
import dev.celestiacraft.motion_value.api.resource.WeaponResourceApi;
import dev.celestiacraft.motion_value.api.resource.WeaponResourceDefinition;
import dev.celestiacraft.motion_value.api.resource.WeaponResourceRegistry;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import dev.celestiacraft.motion_value.api.rule.TriggerRegistry;
import dev.celestiacraft.motion_value.common.network.SkillNetwork;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntConsumer;

public class SkillApi {
	private static final SkillRuntime<ServerPlayer> RUNTIME = new SkillRuntime<>();
	private static final RealSkillEnvironment ENVIRONMENT = new RealSkillEnvironment();
	private static final TriggerRegistry EXTERNAL_TRIGGER = new TriggerRegistry(List.of());
	private static final int PERIODIC_SYNC_TICKS = 20;
	private static int periodicTicks;

	private SkillApi() {
	}

	// 按实际装备来源刷新玩家技能点数、等级与被动修正
	public static void refresh(ServerPlayer player) {
		Objects.requireNonNull(player, "player");
		requireServer(player);
		if (!player.isAlive() || player.isRemoved()) {
			RUNTIME.clear(player, player.getUUID(), ENVIRONMENT);
			RealSkillEnvironment.removeStaleStateLimits(player);
			return;
		}
		if (!HuntingModeApi.isActive(player)) {
			Map<ResourceLocation, Integer> inactivePoints = SkillEquipmentCollector.collectPoints(player);
			RUNTIME.refreshInactive(player.getUUID(), inactivePoints, SkillRegistry.getDefinitions());
			return;
		}
		Map<ResourceLocation, Integer> points = SkillEquipmentCollector.collectPoints(player);
		List<ResourceLocation> changed = RUNTIME.refreshWithChanges(player, player.getUUID(), points,
				SkillRegistry.getDefinitions(), ENVIRONMENT);
		if (!changed.isEmpty()) {
			fireTrigger(player, SkillTriggers.SKILL_LEVEL_CHANGED);
		}
	}

	// 撤销玩家全部技能被动修正并清理派生缓存
	public static void clear(ServerPlayer player) {
		Objects.requireNonNull(player, "player");
		requireServer(player);
		RUNTIME.clear(player, player.getUUID(), ENVIRONMENT);
		RealSkillEnvironment.removeStaleStateLimits(player);
	}

	// 手动退出狩猎模式, 保留冷却继续倒计时并撤销临时效果
	public static void deactivate(ServerPlayer player) {
		Objects.requireNonNull(player, "player");
		requireServer(player);
		RUNTIME.deactivate(player, player.getUUID(), ENVIRONMENT);
		RealSkillEnvironment.removeStaleStateLimits(player);
	}

	// 重载后对在线玩家重算, 不在狩猎模式时只需清理缓存
	public static void refreshAll() {
		MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
		if (server == null) {
			return;
		}
		if (!server.isSameThread()) {
			throw new IllegalStateException("Skills require the server thread");
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			refresh(player);
		}
	}

	// 推进冷却与持续时间并同步发生变化的快照
	public static void tick() {
		MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
		if (server == null) {
			return;
		}
		if (!server.isSameThread()) {
			throw new IllegalStateException("Skills require the server thread");
		}
		RUNTIME.tick();
		flushDirty(server);
		periodicTicks++;
		if (periodicTicks >= PERIODIC_SYNC_TICKS) {
			periodicTicks = 0;
			for (UUID playerId : RUNTIME.snapshotPlayers()) {
				ServerPlayer player = server.getPlayerList().getPlayer(playerId);
				if (player != null && !player.hasDisconnected()) {
					SkillNetwork.snapshot(player, RUNTIME.snapshot(playerId));
				}
			}
		}
	}

	// 停服后丢弃全部技能运行时缓存
	public static void resetAll() {
		RUNTIME.reset();
		periodicTicks = 0;
	}

	// 向指定玩家发送当前只读技能快照
	public static void sync(ServerPlayer player) {
		Objects.requireNonNull(player, "player");
		requireServer(player);
		SkillNetwork.snapshot(player, RUNTIME.snapshot(player.getUUID()));
	}

	// 供触发器分派调用, 对事件施放者当前生效的技能规则求值
	public static void trigger(RuleEvent event) {
		trigger(event, (priority) -> {
		});
	}

	// 在各档技能前插入当前作用域同级及更高优先级规则
	public static void trigger(RuleEvent event, IntConsumer beforePriority) {
		Objects.requireNonNull(event, "event");
		LivingEntity caster = event.getContext().getCaster();
		if (!(caster instanceof ServerPlayer player)) {
			return;
		}
		if (event.isCanceled() || !HuntingModeApi.isActive(player)) {
			return;
		}
		RUNTIME.trigger(player.getUUID(), event, beforePriority);
	}

	// 从外部事件触发技能规则, 来源默认为施放者本人
	public static void fireTrigger(ServerPlayer player, ResourceLocation trigger) {
		fireTrigger(player, trigger, player);
	}

	// 以指定来源实体触发技能规则
	public static void fireTrigger(ServerPlayer player, ResourceLocation trigger, @Nullable Entity source) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(trigger, "trigger");
		if (!HuntingModeApi.isActive(player)) {
			return;
		}
		SkillTriggers.ensureRegistered();
		RuleContext context = new RuleContext(player, source, player, null, 0, valuesFor(player));
		EXTERNAL_TRIGGER.fire(trigger, context);
	}

	// 读取当前线程正在执行规则的技能 id, 供自定义效果控制运行时
	@Nullable
	public static ResourceLocation currentSkillId() {
		return SkillRuntime.currentSkillId();
	}

	public static int getPoints(ServerPlayer player, ResourceLocation skillId) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(skillId, "skillId");
		if (!HuntingModeApi.isActive(player)) {
			return 0;
		}
		return RUNTIME.points(player.getUUID(), skillId);
	}

	public static int getLevel(ServerPlayer player, ResourceLocation skillId) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(skillId, "skillId");
		if (!HuntingModeApi.isActive(player)) {
			return 0;
		}
		return RUNTIME.level(player.getUUID(), skillId);
	}

	// 汇总当前生效技能的命名统计键修正条目
	public static List<ModifierEntry> entries(ServerPlayer player) {
		Objects.requireNonNull(player, "player");
		if (!HuntingModeApi.isActive(player)) {
			return List.of();
		}
		return RUNTIME.entries(player.getUUID());
	}

	// 生成当前生效技能可复用的稳定修正快照
	public static ModifierSnapshot modifiers(ServerPlayer player) {
		Objects.requireNonNull(player, "player");
		return ModifierApi.snapshot(entries(player));
	}

	public static int getCooldown(ServerPlayer player, ResourceLocation skillId) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(skillId, "skillId");
		return RUNTIME.cooldown(player.getUUID(), skillId);
	}

	public static int getInternalCooldown(ServerPlayer player, ResourceLocation skillId) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(skillId, "skillId");
		return RUNTIME.internalCooldown(player.getUUID(), skillId);
	}

	public static int getStacks(ServerPlayer player, ResourceLocation skillId) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(skillId, "skillId");
		return RUNTIME.stacks(player.getUUID(), skillId);
	}

	public static int getDurationRemaining(ServerPlayer player, ResourceLocation skillId) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(skillId, "skillId");
		return RUNTIME.duration(player.getUUID(), skillId);
	}

	public static int getTemporaryModifiers(ServerPlayer player, ResourceLocation skillId) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(skillId, "skillId");
		return RUNTIME.temporaryModifiers(player.getUUID(), skillId);
	}

	// 读取服务端权威技能快照
	public static SkillSnapshot getSnapshot(ServerPlayer player) {
		Objects.requireNonNull(player, "player");
		requireServer(player);
		return RUNTIME.snapshot(player.getUUID());
	}

	// 增减生效技能层数, 限幅到定义的最大层数
	public static int addStacks(ServerPlayer player, ResourceLocation skillId, int amount) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(skillId, "skillId");
		requireServer(player);
		return RUNTIME.addStacks(player.getUUID(), skillId, amount);
	}

	public static int setStacks(ServerPlayer player, ResourceLocation skillId, int stacks) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(skillId, "skillId");
		requireServer(player);
		return RUNTIME.setStacks(player.getUUID(), skillId, stacks);
	}

	// 设置技能持续剩余 tick, 负值按零处理
	public static int setDuration(ServerPlayer player, ResourceLocation skillId, int ticks) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(skillId, "skillId");
		requireServer(player);
		return RUNTIME.setDuration(player.getUUID(), skillId, ticks);
	}

	public static int startCooldown(ServerPlayer player, ResourceLocation skillId, int ticks) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(skillId, "skillId");
		requireServer(player);
		return RUNTIME.startCooldown(player.getUUID(), skillId, ticks);
	}

	public static int startInternalCooldown(ServerPlayer player, ResourceLocation skillId, int ticks) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(skillId, "skillId");
		requireServer(player);
		return RUNTIME.startInternalCooldown(player.getUUID(), skillId, ticks);
	}

	// 清除普通冷却, 返回是否确实清除了剩余冷却
	public static boolean clearCooldown(ServerPlayer player, ResourceLocation skillId) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(skillId, "skillId");
		requireServer(player);
		return RUNTIME.clearCooldown(player.getUUID(), skillId);
	}

	// 向生效技能追加临时修正, 相同条目不会重复叠加
	public static boolean addTemporaryModifier(ServerPlayer player, ResourceLocation skillId,
			ModifierEntry modifier) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(skillId, "skillId");
		Objects.requireNonNull(modifier, "modifier");
		requireServer(player);
		return RUNTIME.addTemporaryModifier(player.getUUID(), skillId, modifier);
	}

	public static boolean removeTemporaryModifier(ServerPlayer player, ResourceLocation skillId,
			ModifierEntry modifier) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(skillId, "skillId");
		Objects.requireNonNull(modifier, "modifier");
		requireServer(player);
		return RUNTIME.removeTemporaryModifier(player.getUUID(), skillId, modifier);
	}

	public static boolean clearTemporaryModifiers(ServerPlayer player, ResourceLocation skillId) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(skillId, "skillId");
		requireServer(player);
		return RUNTIME.clearTemporaryModifiers(player.getUUID(), skillId);
	}

	// 构建当前技能条件求值使用的数值与冷却快照
	private static RuleValues valuesFor(ServerPlayer player) {
		ItemStack weapon = HuntingModeApi.getActiveWeapon(player);
		Map<ResourceLocation, Integer> cooldowns = RUNTIME.cooldowns(player.getUUID());
		if (weapon == null || weapon.isEmpty()) {
			return new RuleValues(null, 0, Map.of(), Map.of(), cooldowns);
		}
		Map<ResourceLocation, Double> resources = new LinkedHashMap<>();
		for (ResourceLocation id : WeaponResourceApi.getResourceIds(player, weapon)) {
			WeaponResourceDefinition definition = WeaponResourceRegistry.getDefinition(id);
			if (definition == null || definition.getMeter() == null) {
				continue;
			}
			resources.put(id, (double) WeaponResourceApi.meter(player, weapon, id).get());
		}
		Map<ResourceLocation, Integer> enhancements = new LinkedHashMap<>();
		for (ResourceLocation id : WeaponEnhancementRegistry.getBoundEnhancements(weapon.getItem())) {
			enhancements.put(id, WeaponEnhancementApi.getLevel(player, weapon, id));
		}
		return new RuleValues(null, 0, resources, enhancements, cooldowns);
	}

	private static void flushDirty(MinecraftServer server) {
		Set<UUID> pending = RUNTIME.takeDirty();
		for (UUID playerId : pending) {
			ServerPlayer player = server.getPlayerList().getPlayer(playerId);
			if (player == null || player.hasDisconnected()) {
				continue;
			}
			SkillNetwork.snapshot(player, RUNTIME.snapshot(playerId));
		}
	}

	private static void requireServer(ServerPlayer player) {
		if (!player.serverLevel().getServer().isSameThread()) {
			throw new IllegalStateException("Skills require the server thread");
		}
	}
}