package dev.celestiacraft.motion_value.api.skill;

import dev.celestiacraft.motion_value.api.hunting.HuntingModeApi;
import dev.celestiacraft.motion_value.api.modifier.ModifierApi;
import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.modifier.ModifierSnapshot;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.List;
import java.util.Map;
import java.util.Objects;

public class SkillApi {
	private static final SkillRuntime<ServerPlayer> RUNTIME = new SkillRuntime<>();
	private static final RealSkillEnvironment ENVIRONMENT = new RealSkillEnvironment();

	private SkillApi() {
	}

	// 按实际装备来源刷新玩家技能点数、等级与被动修正
	public static void refresh(ServerPlayer player) {
		Objects.requireNonNull(player, "player");
		requireServer(player);
		if (!player.isAlive() || player.isRemoved() || !HuntingModeApi.isActive(player)) {
			RUNTIME.clear(player, player.getUUID(), ENVIRONMENT);
			return;
		}
		Map<ResourceLocation, Integer> points = SkillEquipmentCollector.collectPoints(player);
		RUNTIME.refresh(player, player.getUUID(), points, SkillRegistry.getDefinitions(), ENVIRONMENT);
	}

	// 撤销玩家全部技能被动修正并清理派生缓存
	public static void clear(ServerPlayer player) {
		Objects.requireNonNull(player, "player");
		requireServer(player);
		RUNTIME.clear(player, player.getUUID(), ENVIRONMENT);
		RealSkillEnvironment.removeStaleStateLimits(player);
	}

	// 重载后对在线玩家重算，不在狩猎模式时只需清理缓存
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

	private static void requireServer(ServerPlayer player) {
		if (!player.serverLevel().getServer().isSameThread()) {
			throw new IllegalStateException("Skills require the server thread");
		}
	}
}