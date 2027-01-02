package dev.celestiacraft.motion_value.client;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.common.attack.WorldSourceSnapshot;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Mod.EventBusSubscriber(modid = MotionValue.MODID, value = Dist.CLIENT)
public class WorldSourceClient {
	public static final int MAX_SOURCES = 4096;
	private static final Map<Long, WorldSourceSnapshot> SOURCES = new ConcurrentHashMap<>();

	private WorldSourceClient() {
	}

	// 拒绝异常增量并更新本地只读镜像
	public static void applyUpdate(@Nullable List<Long> removedIds, @Nullable List<WorldSourceSnapshot> snapshots) {
		if (removedIds == null || snapshots == null) {
			return;
		}
		for (Long id : removedIds) {
			if (id == null || id <= 0L) {
				return;
			}
		}
		for (WorldSourceSnapshot snapshot : snapshots) {
			if (snapshot == null) {
				return;
			}
		}
		if (SOURCES.size() + snapshots.size() > MAX_SOURCES) {
			return;
		}
		for (Long id : removedIds) {
			SOURCES.remove(id);
		}
		for (WorldSourceSnapshot snapshot : snapshots) {
			SOURCES.put(snapshot.getId(), snapshot);
		}
	}

	// 清空本地只读来源镜像
	public static void clear() {
		SOURCES.clear();
	}

	// 按实例 id 读取当前本地来源快照
	@Nullable
	public static WorldSourceSnapshot getSource(long id) {
		if (id <= 0L) {
			return null;
		}
		return SOURCES.get(id);
	}

	// 读取按 id 排序的全部只读来源快照
	public static List<WorldSourceSnapshot> getSources() {
		List<WorldSourceSnapshot> list = new ArrayList<>(SOURCES.values());
		list.sort(Comparator.comparingLong(WorldSourceSnapshot::getId));
		return List.copyOf(list);
	}

	// 返回当前本地来源数量
	public static int size() {
		return SOURCES.size();
	}

	// 断线退出时清空本地只读镜像
	@SubscribeEvent
	public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
		SOURCES.clear();
	}

	// 登录新服务器前清空旧来源镜像
	@SubscribeEvent
	public static void login(ClientPlayerNetworkEvent.LoggingIn event) {
		SOURCES.clear();
	}
}