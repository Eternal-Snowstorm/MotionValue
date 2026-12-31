package dev.celestiacraft.motion_value.api.skill;

import net.minecraft.resources.ResourceLocation;

import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;

public class SkillUuids {
	private static final String NAMESPACE = "motion_value";
	private static final String STATE_PREFIX = "skill/";
	private static final String STATE_MARKER = "/state/";

	private SkillUuids() {
	}

	// 由技能 id 与条目序号生成稳定属性 UUID
	public static UUID attribute(ResourceLocation skillId, int index) {
		Objects.requireNonNull(skillId, "skillId");
		requireIndex(index);
		String source = NAMESPACE + ":skill/attribute/" + skillId.getNamespace() + "/" + skillId.getPath() + "/" + index;
		return UUID.nameUUIDFromBytes(source.getBytes(StandardCharsets.UTF_8));
	}

	// 生成与原版修饰器 UUID 配套的稳定名称
	public static String attributeName(ResourceLocation skillId, int index) {
		Objects.requireNonNull(skillId, "skillId");
		requireIndex(index);
		return NAMESPACE + ":skill/" + skillId.getNamespace() + "/" + skillId.getPath() + "/" + index;
	}

	// 生成 SC 玩家状态上限修正的稳定来源标识
	public static ResourceLocation stateLimitSource(ResourceLocation skillId, int index) {
		Objects.requireNonNull(skillId, "skillId");
		requireIndex(index);
		return ResourceLocation.fromNamespaceAndPath(NAMESPACE,
				STATE_PREFIX + skillId.getNamespace() + "/" + skillId.getPath() + STATE_MARKER + index);
	}

	// 判断来源标识是否由技能上限修正生成
	public static boolean isStateLimitSource(ResourceLocation sourceId) {
		if (sourceId == null) {
			return false;
		}
		return NAMESPACE.equals(sourceId.getNamespace()) && sourceId.getPath().startsWith(STATE_PREFIX)
				&& sourceId.getPath().contains(STATE_MARKER);
	}

	private static void requireIndex(int index) {
		if (index < 0) {
			throw new IllegalArgumentException("Modifier index must be non-negative");
		}
	}
}