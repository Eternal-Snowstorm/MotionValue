package dev.celestiacraft.motion_value.api.skill;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

public class SkillSnapshot {
	public static final SkillSnapshot EMPTY = new SkillSnapshot(List.of());

	private final List<Entry> entries;

	// 保存客户端可读的技能只读快照条目
	public SkillSnapshot(List<Entry> entries) {
		this.entries = List.copyOf(Objects.requireNonNull(entries, "entries"));
	}

	public List<Entry> getEntries() {
		return entries;
	}

	public boolean isEmpty() {
		return entries.isEmpty();
	}

	// 按技能 id 查找快照条目
	@Nullable
	public Entry get(@Nullable ResourceLocation skillId) {
		if (skillId == null) {
			return null;
		}
		for (Entry entry : entries) {
			if (entry.getSkillId().equals(skillId)) {
				return entry;
			}
		}
		return null;
	}

	public static class Entry {
		private final ResourceLocation skillId;
		private final int points;
		private final int level;
		private final int cooldown;
		private final int internalCooldown;
		private final int stacks;
		private final int duration;
		private final int temporaryModifiers;

		// 记录单个技能的点数、等级与运行时状态
		public Entry(ResourceLocation skillId, int points, int level, int cooldown, int internalCooldown,
				int stacks, int duration, int temporaryModifiers) {
			this.skillId = Objects.requireNonNull(skillId, "skillId");
			if (points < 0 || level < 0 || cooldown < 0 || internalCooldown < 0 || stacks < 0
					|| duration < 0 || temporaryModifiers < 0) {
				throw new IllegalArgumentException("Skill snapshot values must be non-negative");
			}
			this.points = points;
			this.level = level;
			this.cooldown = cooldown;
			this.internalCooldown = internalCooldown;
			this.stacks = stacks;
			this.duration = duration;
			this.temporaryModifiers = temporaryModifiers;
		}

		public ResourceLocation getSkillId() {
			return skillId;
		}

		public int getPoints() {
			return points;
		}

		public int getLevel() {
			return level;
		}

		public int getCooldown() {
			return cooldown;
		}

		public int getInternalCooldown() {
			return internalCooldown;
		}

		public int getStacks() {
			return stacks;
		}

		public int getDuration() {
			return duration;
		}

		public int getTemporaryModifiers() {
			return temporaryModifiers;
		}
	}
}