package dev.celestiacraft.motion_value.client;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.skill.SkillSnapshot;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

@Mod.EventBusSubscriber(modid = MotionValue.MODID, value = Dist.CLIENT)
public class SkillClient {
	private static volatile SkillSnapshot snapshot = SkillSnapshot.EMPTY;

	private SkillClient() {
	}

	// 保存服务端下发的只读技能快照
	public static void accept(@Nullable SkillSnapshot value) {
		snapshot = value == null ? SkillSnapshot.EMPTY : value;
	}

	public static SkillSnapshot getSnapshot() {
		return snapshot;
	}

	// 按技能 id 读取本地快照条目
	@Nullable
	public static SkillSnapshot.Entry getEntry(@Nullable ResourceLocation skillId) {
		if (skillId == null) {
			return null;
		}
		return snapshot.get(skillId);
	}

	// 断线退出时清空本地只读镜像
	@SubscribeEvent
	public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
		snapshot = SkillSnapshot.EMPTY;
	}

	// 登录新服务器前清空旧快照
	@SubscribeEvent
	public static void login(ClientPlayerNetworkEvent.LoggingIn event) {
		snapshot = SkillSnapshot.EMPTY;
	}
}