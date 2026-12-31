package dev.celestiacraft.motion_value.api.skill;

import dev.celestiacraft.motion_value.api.modifier.ModifierApi;
import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.modifier.ModifierSnapshot;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

class SkillRuntime<T> {
	private final Map<UUID, Session> sessions = new LinkedHashMap<>();

	// 按点数与定义差分刷新，未变化的技能不撤销也不重挂
	synchronized void refresh(T player, UUID playerId, Map<ResourceLocation, Integer> rawPoints,
			List<SkillDefinition> definitions, SkillEnvironment<T> environment) {
		Objects.requireNonNull(playerId, "playerId");
		Objects.requireNonNull(rawPoints, "rawPoints");
		Objects.requireNonNull(definitions, "definitions");
		Objects.requireNonNull(environment, "environment");
		Map<ResourceLocation, Integer> points = new LinkedHashMap<>();
		for (SkillDefinition definition : definitions) {
			Integer amount = rawPoints.get(definition.getId());
			if (amount != null && amount > 0) {
				points.put(definition.getId(), amount);
			}
		}
		Session previous = sessions.get(playerId);
		Map<ResourceLocation, AppliedSkill> oldActive = previous == null ? Map.of() : previous.active;
		Map<ResourceLocation, AppliedSkill> active = new LinkedHashMap<>();
		Set<ResourceLocation> visitedOld = new HashSet<>();
		for (SkillDefinition definition : definitions) {
			ResourceLocation skillId = definition.getId();
			AppliedSkill oldSkill = oldActive.get(skillId);
			Integer amount = points.get(skillId);
			int level = amount == null ? 0 : definition.levelFor(amount);
			if (oldSkill != null) {
				visitedOld.add(skillId);
			}
			if (level <= 0) {
				if (oldSkill != null) {
					remove(environment, player, oldSkill);
				}
				continue;
			}
			AppliedSkill nextSkill = new AppliedSkill(level, definition.getModifiers(level),
					definition.getAttributeModifiers(level), definition.getStateLimitModifiers(level));
			if (oldSkill == null) {
				apply(environment, player, nextSkill);
			} else {
				reconcile(environment, player, oldSkill, nextSkill);
			}
			active.put(skillId, nextSkill);
		}
		for (Map.Entry<ResourceLocation, AppliedSkill> entry : oldActive.entrySet()) {
			if (!visitedOld.contains(entry.getKey())) {
				remove(environment, player, entry.getValue());
			}
		}
		if (points.isEmpty() && active.isEmpty()) {
			sessions.remove(playerId);
		} else {
			sessions.put(playerId, new Session(points, active));
		}
	}

	// 撤销玩家全部被动修正并丢弃派生缓存
	synchronized void clear(T player, UUID playerId, SkillEnvironment<T> environment) {
		Objects.requireNonNull(playerId, "playerId");
		Objects.requireNonNull(environment, "environment");
		Session session = sessions.remove(playerId);
		if (session == null) {
			return;
		}
		for (AppliedSkill skill : session.active.values()) {
			remove(environment, player, skill);
		}
	}

	synchronized int points(UUID playerId, ResourceLocation skillId) {
		Session session = sessions.get(playerId);
		if (session == null) {
			return 0;
		}
		return session.points.getOrDefault(skillId, 0);
	}

	synchronized int level(UUID playerId, ResourceLocation skillId) {
		Session session = sessions.get(playerId);
		if (session == null) {
			return 0;
		}
		AppliedSkill skill = session.active.get(skillId);
		if (skill == null) {
			return 0;
		}
		return skill.level;
	}

	synchronized List<ModifierEntry> entries(UUID playerId) {
		Session session = sessions.get(playerId);
		if (session == null) {
			return List.of();
		}
		List<ModifierEntry> entries = new ArrayList<>();
		for (AppliedSkill skill : session.active.values()) {
			entries.addAll(skill.entries);
		}
		return List.copyOf(entries);
	}

	synchronized ModifierSnapshot modifiers(UUID playerId) {
		return ModifierApi.snapshot(entries(playerId));
	}

	private static <T> void reconcile(SkillEnvironment<T> environment, T player, AppliedSkill oldSkill,
			AppliedSkill nextSkill) {
		Map<UUID, SkillAttributeModifier> oldAttributes = new LinkedHashMap<>();
		for (SkillAttributeModifier attribute : oldSkill.attributes) {
			oldAttributes.put(attribute.getUuid(), attribute);
		}
		Map<UUID, SkillAttributeModifier> nextAttributes = new LinkedHashMap<>();
		for (SkillAttributeModifier attribute : nextSkill.attributes) {
			nextAttributes.put(attribute.getUuid(), attribute);
		}
		for (SkillAttributeModifier attribute : oldSkill.attributes) {
			SkillAttributeModifier replacement = nextAttributes.get(attribute.getUuid());
			if (replacement == null || !sameAttribute(attribute, replacement)) {
				environment.removeAttribute(player, attribute);
			}
		}
		for (SkillAttributeModifier attribute : nextSkill.attributes) {
			SkillAttributeModifier previous = oldAttributes.get(attribute.getUuid());
			if (previous == null || !sameAttribute(previous, attribute)) {
				environment.addAttribute(player, attribute);
			}
		}
		Map<StateLimitKey, SkillStateLimitModifier> oldLimits = new LinkedHashMap<>();
		for (SkillStateLimitModifier limit : oldSkill.stateLimits) {
			oldLimits.put(new StateLimitKey(limit.getSourceId(), limit.getValueId()), limit);
		}
		Map<StateLimitKey, SkillStateLimitModifier> nextLimits = new LinkedHashMap<>();
		for (SkillStateLimitModifier limit : nextSkill.stateLimits) {
			nextLimits.put(new StateLimitKey(limit.getSourceId(), limit.getValueId()), limit);
		}
		for (SkillStateLimitModifier limit : oldSkill.stateLimits) {
			StateLimitKey key = new StateLimitKey(limit.getSourceId(), limit.getValueId());
			if (!nextLimits.containsKey(key)) {
				environment.removeStateLimit(player, limit);
			}
		}
		for (SkillStateLimitModifier limit : nextSkill.stateLimits) {
			StateLimitKey key = new StateLimitKey(limit.getSourceId(), limit.getValueId());
			SkillStateLimitModifier previous = oldLimits.get(key);
			if (previous == null || !sameStateLimit(previous, limit)) {
				environment.addStateLimit(player, limit);
			}
		}
	}

	private static boolean sameAttribute(SkillAttributeModifier left, SkillAttributeModifier right) {
		return left.getUuid().equals(right.getUuid()) && left.getName().equals(right.getName())
				&& left.getAttribute().equals(right.getAttribute()) && left.getOperation() == right.getOperation()
				&& Double.compare(left.getAmount(), right.getAmount()) == 0;
	}

	private static boolean sameStateLimit(SkillStateLimitModifier left, SkillStateLimitModifier right) {
		return left.getSourceId().equals(right.getSourceId()) && left.getValueId().equals(right.getValueId())
				&& left.getOperation() == right.getOperation()
				&& Double.compare(left.getValue(), right.getValue()) == 0 && left.getPriority() == right.getPriority();
	}

	private static <T> void apply(SkillEnvironment<T> environment, T player, AppliedSkill skill) {
		for (SkillAttributeModifier attribute : skill.attributes) {
			environment.addAttribute(player, attribute);
		}
		for (SkillStateLimitModifier stateLimit : skill.stateLimits) {
			environment.addStateLimit(player, stateLimit);
		}
	}

	private static <T> void remove(SkillEnvironment<T> environment, T player, AppliedSkill skill) {
		for (SkillStateLimitModifier stateLimit : skill.stateLimits) {
			environment.removeStateLimit(player, stateLimit);
		}
		for (SkillAttributeModifier attribute : skill.attributes) {
			environment.removeAttribute(player, attribute);
		}
	}

	private static class StateLimitKey {
		private final ResourceLocation sourceId;
		private final ResourceLocation valueId;

		private StateLimitKey(ResourceLocation sourceId, ResourceLocation valueId) {
			this.sourceId = sourceId;
			this.valueId = valueId;
		}

		@Override
		public boolean equals(Object other) {
			if (this == other) {
				return true;
			}
			if (!(other instanceof StateLimitKey key)) {
				return false;
			}
			return sourceId.equals(key.sourceId) && valueId.equals(key.valueId);
		}

		@Override
		public int hashCode() {
			return Objects.hash(sourceId, valueId);
		}
	}

	private static class Session {
		private final Map<ResourceLocation, Integer> points;
		private final Map<ResourceLocation, AppliedSkill> active;

		private Session(Map<ResourceLocation, Integer> points, Map<ResourceLocation, AppliedSkill> active) {
			this.points = Map.copyOf(points);
			this.active = active;
		}
	}

	private static class AppliedSkill {
		private final int level;
		private final List<ModifierEntry> entries;
		private final List<SkillAttributeModifier> attributes;
		private final List<SkillStateLimitModifier> stateLimits;

		private AppliedSkill(int level, List<ModifierEntry> entries, List<SkillAttributeModifier> attributes,
				List<SkillStateLimitModifier> stateLimits) {
			this.level = level;
			this.entries = List.copyOf(entries);
			this.attributes = List.copyOf(attributes);
			this.stateLimits = List.copyOf(stateLimits);
		}
	}
}