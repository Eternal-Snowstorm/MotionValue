package dev.celestiacraft.motion_value.client;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.action.ActionSnapshot;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Mod.EventBusSubscriber(modid = MotionValue.MODID, value = Dist.CLIENT)
public class ActionClient {
	private static final Map<Integer, ActionSnapshot> SNAPSHOTS = new ConcurrentHashMap<>();

	private ActionClient() {
	}

	// 保存服务端下发的只读动作镜像
	public static void accept(ActionSnapshot snapshot) {
		if (!snapshot.isActive() && !snapshot.isAiming() && snapshot.getMode() == null) {
			SNAPSHOTS.remove(snapshot.getEntityId());
			return;
		}
		SNAPSHOTS.put(snapshot.getEntityId(), snapshot);
	}

	// 读取实体最近的动作快照
	public static ActionSnapshot getSnapshot(int entityId) {
		ActionSnapshot snapshot = SNAPSHOTS.get(entityId);
		return snapshot == null ? ActionSnapshot.NONE : snapshot;
	}

	// 退出游戏时清空客户端镜像
	@SubscribeEvent
	public static void leave(EntityLeaveLevelEvent event) {
		if (event.getLevel().isClientSide()) {
			SNAPSHOTS.remove(event.getEntity().getId());
		}
	}

	@SubscribeEvent
	public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
		SNAPSHOTS.clear();
	}
}