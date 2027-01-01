package dev.celestiacraft.motion_value.api.action;

import dev.celestiacraft.motion_value.api.hunting.HuntingModeApi;
import dev.celestiacraft.motion_value.api.resource.SequenceDefinition;
import dev.celestiacraft.motion_value.api.resource.SequenceView;
import dev.celestiacraft.motion_value.api.resource.WeaponResourceApi;
import dev.celestiacraft.motion_value.api.resource.WeaponResourceDefinition;
import dev.celestiacraft.motion_value.api.resource.WeaponResourceProfile;
import dev.celestiacraft.motion_value.api.resource.WeaponResourceRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

public class PerformanceControl {
	private static final PerformanceEngine<ServerPlayer> ENGINE = new PerformanceEngine<>(new ServerPerformanceHost());

	private PerformanceControl() {
	}

	// 处理演奏键, 已绑定演奏的武器始终返回 true 接管特殊键
	public static boolean perform(ServerPlayer player) {
		return ENGINE.perform(player);
	}

	// 演奏期间接管左键攻击并阻止普通攻击
	public static boolean attack(ServerPlayer player) {
		return attack(player, false);
	}

	// 按左键或右键判断是否接管并尝试打出对应音符
	public static boolean attack(ServerPlayer player, boolean secondary) {
		return ENGINE.attack(player, secondary);
	}

	// 左右键同按的组合键只接管并打出一次组合音符
	public static boolean attackCombined(ServerPlayer player) {
		return ENGINE.attackCombined(player);
	}

	// 查询玩家是否处于已开始的演奏动作中
	public static boolean isPerforming(ServerPlayer player) {
		return ENGINE.performing(player);
	}

	// 动作启动事件入口, 记录世界模式普通攻击音符
	public static void onActionStarted(ServerPlayer player, ResourceLocation moveId, long instanceId) {
		ENGINE.actionStarted(player, moveId, instanceId, null);
	}

	// 携带动作输入 id 的动作启动事件入口
	public static void onActionStarted(ServerPlayer player, ResourceLocation moveId, long instanceId,
			@Nullable ResourceLocation inputId) {
		ENGINE.actionStarted(player, moveId, instanceId, inputId);
	}

	// 动作正常结束事件入口, 清除对应演奏会话
	public static void onActionEnded(ServerPlayer player, ResourceLocation moveId, long instanceId) {
		ENGINE.actionEnded(player, moveId, instanceId);
	}

	// 动作打断事件入口, 清除对应演奏会话
	public static void onActionInterrupted(ServerPlayer player, ResourceLocation moveId, long instanceId) {
		ENGINE.actionInterrupted(player, moveId, instanceId);
	}

	// 清理玩家演奏会话
	public static void clear(ServerPlayer player) {
		ENGINE.clear(player);
	}

	private static class ServerPerformanceHost implements PerformanceEngine.Host<ServerPlayer> {
		@Override
		public UUID id(ServerPlayer player) {
			return player.getUUID();
		}

		@Override
		public boolean available(ServerPlayer player) {
			if (!player.isAlive() || player.isRemoved() || player.isSpectator() || !HuntingModeApi.isActive(player)) {
				return false;
			}
			ItemStack weapon = HuntingModeApi.getWeapon(player);
			return weapon != null && !weapon.isEmpty() && HuntingModeApi.isCurrentWeapon(player, weapon);
		}

		@Override
		@Nullable
		public ResourceLocation weaponId(ServerPlayer player) {
			ItemStack weapon = HuntingModeApi.getWeapon(player);
			if (weapon == null || weapon.isEmpty()) {
				return null;
			}
			return ForgeRegistries.ITEMS.getKey(weapon.getItem());
		}

		@Override
		@Nullable
		public PerformanceEngine.PerformanceSequence sequence(ServerPlayer player, ResourceLocation resourceId) {
			if (resourceId == null) {
				return null;
			}
			ItemStack weapon = HuntingModeApi.getWeapon(player);
			if (weapon == null || weapon.isEmpty() || !HuntingModeApi.isCurrentWeapon(player, weapon)) {
				return null;
			}
			WeaponResourceProfile profile = WeaponResourceRegistry.getProfile(weapon.getItem());
			if (profile == null || profile.getBinding(resourceId) == null) {
				return null;
			}
			WeaponResourceDefinition definition = WeaponResourceRegistry.getDefinition(resourceId);
			if (definition == null || definition.getSequence() == null) {
				return null;
			}
			if (!WeaponResourceApi.isAvailable(player, weapon, resourceId)) {
				return null;
			}
			try {
				SequenceView view = WeaponResourceApi.sequence(player, weapon, resourceId);
				return new ServerPerformanceSequence(view);
			} catch (IllegalArgumentException | IllegalStateException exception) {
				return null;
			}
		}

		@Override
		public ActionStartResult start(ServerPlayer player, ResourceLocation moveId) {
			return ActionRuntimeApi.start(player, moveId);
		}

		@Override
		public long currentInstanceId(ServerPlayer player) {
			ActionSnapshot snapshot = ActionRuntimeApi.getSnapshot(player);
			if (!snapshot.isActive()) {
				return 0L;
			}
			return snapshot.getInstanceId();
		}

		@Override
		public boolean currentAction(ServerPlayer player, ResourceLocation moveId, long instanceId) {
			ActionSnapshot snapshot = ActionRuntimeApi.getSnapshot(player);
			return snapshot.isActive() && moveId.equals(snapshot.getMoveId())
					&& instanceId > 0L && snapshot.getInstanceId() == instanceId;
		}

		@Override
		public boolean cancel(ServerPlayer player) {
			return ActionRuntimeApi.cancel(player);
		}

		@Override
		@Nullable
		public ResourceLocation attackMove(ServerPlayer player, ResourceLocation weaponId) {
			return ActionRuntimeApi.getInputMove(weaponId, ActionRuntimeApi.ATTACK_INPUT);
		}
	}

	private static class ServerPerformanceSequence implements PerformanceEngine.PerformanceSequence {
		private final SequenceView view;

		// 包装序列视图供演奏输入调用
		private ServerPerformanceSequence(SequenceView view) {
			this.view = view;
		}

		@Override
		public SequenceDefinition.PerformanceMode getMode() {
			return view.getMode();
		}

		@Override
		public List<ResourceLocation> getMatchedMelodies() {
			return view.getMatchedMelodies();
		}

		@Override
		public boolean hasNote(ResourceLocation noteId) {
			return view.getAvailableNotes().contains(noteId);
		}

		@Override
		public boolean playNote(ResourceLocation noteId) {
			return view.playNote(noteId);
		}

		@Override
		public boolean insertNote(ResourceLocation noteId) {
			return view.insertNote(noteId);
		}

		@Override
		public List<ResourceLocation> activateMatched() {
			return view.activateMatched();
		}
	}
}