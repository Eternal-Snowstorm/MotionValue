package dev.celestiacraft.motion_value.api.skill;

import dev.celestiacraft.motion_value.api.event.RuleEvent;
import dev.celestiacraft.motion_value.api.modifier.ModifierApi;
import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.modifier.ModifierSnapshot;
import dev.celestiacraft.motion_value.api.rule.Rule;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntConsumer;

class SkillRuntime<T> {
	private static final int MAX_TRIGGER_DEPTH = 32;
	private static final ThreadLocal<Set<String>> ACTIVE_TRIGGERS = ThreadLocal.withInitial(HashSet::new);
	private static final ThreadLocal<List<ResourceLocation>> CURRENT_SKILLS = ThreadLocal.withInitial(ArrayList::new);

	private final Map<UUID, Session> sessions = new LinkedHashMap<>();
	private final Set<UUID> timerPlayers = new LinkedHashSet<>();
	private final Set<UUID> dirty = new LinkedHashSet<>();

	// 按点数与定义差分刷新, 未变化的技能不撤销也不重挂
	synchronized void refresh(T player, UUID playerId, Map<ResourceLocation, Integer> rawPoints,
			List<SkillDefinition> definitions, SkillEnvironment<T> environment) {
		refreshWithChanges(player, playerId, rawPoints, definitions, environment);
	}

	// 刷新并返回有效等级发生变化的技能 id
	synchronized List<ResourceLocation> refreshWithChanges(T player, UUID playerId,
			Map<ResourceLocation, Integer> rawPoints, List<SkillDefinition> definitions,
			SkillEnvironment<T> environment) {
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
		Map<ResourceLocation, Integer> oldPoints = previous == null ? Map.of() : previous.points;
		Map<ResourceLocation, SkillState> oldStates = previous == null ? Map.of() : previous.states;
		Map<ResourceLocation, AppliedSkill> active = new LinkedHashMap<>();
		Map<ResourceLocation, SkillState> states = new LinkedHashMap<>();
		List<ResourceLocation> changed = new ArrayList<>();
		Set<ResourceLocation> visitedOld = new HashSet<>();
		for (SkillDefinition definition : definitions) {
			ResourceLocation skillId = definition.getId();
			AppliedSkill oldSkill = oldActive.get(skillId);
			Integer amount = points.get(skillId);
			int level = amount == null ? 0 : definition.levelFor(amount);
			if (oldSkill != null) {
				visitedOld.add(skillId);
			}
			int oldLevel = oldSkill == null ? 0 : oldSkill.level;
			SkillState oldState = oldStates.get(skillId);
			if (level <= 0) {
				if (oldSkill != null) {
					remove(environment, player, oldSkill);
				}
				if (oldLevel != 0) {
					changed.add(skillId);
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
			SkillState state;
			if (oldState == null) {
				state = new SkillState(definition, level);
			} else {
				state = oldState;
				state.definition = definition;
				state.level = level;
			}
			states.put(skillId, state);
			if (oldLevel != level) {
				changed.add(skillId);
			}
		}
		for (Map.Entry<ResourceLocation, AppliedSkill> entry : oldActive.entrySet()) {
			if (!visitedOld.contains(entry.getKey())) {
				remove(environment, player, entry.getValue());
				changed.add(entry.getKey());
			}
		}
		if (points.isEmpty() && active.isEmpty() && states.isEmpty()) {
			sessions.remove(playerId);
			timerPlayers.remove(playerId);
			if (previous != null) {
				markDirty(playerId);
			}
		} else {
			Session updated = new Session(points, active, states);
			updated.hunting = true;
			updated.epoch = previous == null ? 1L : previous.epoch + 1L;
			sessions.put(playerId, updated);
			refreshTimers(playerId, updated);
			if (previous == null || previous.hunting != updated.hunting || !points.equals(oldPoints)
					|| !states.keySet().equals(oldStates.keySet())) {
				markDirty(playerId);
			}
		}
		return List.copyOf(changed);
	}

	// 非狩猎状态按当前装备点数清理失效技能并保留有效技能冷却
	synchronized void refreshInactive(UUID playerId, Map<ResourceLocation, Integer> rawPoints,
			List<SkillDefinition> definitions) {
		Objects.requireNonNull(playerId, "playerId");
		Objects.requireNonNull(rawPoints, "rawPoints");
		Objects.requireNonNull(definitions, "definitions");
		Session session = sessions.get(playerId);
		if (session == null || session.hunting) {
			return;
		}
		Set<ResourceLocation> valid = new HashSet<>();
		for (SkillDefinition definition : definitions) {
			Integer amount = rawPoints.get(definition.getId());
			if (amount != null && amount > 0 && definition.levelFor(amount) > 0) {
				valid.add(definition.getId());
			}
		}
		boolean removed = session.states.keySet().retainAll(valid);
		if (session.states.isEmpty() && session.active.isEmpty() && session.points.isEmpty()) {
			sessions.remove(playerId);
			timerPlayers.remove(playerId);
			if (removed) {
				markDirty(playerId);
			}
			return;
		}
		if (removed) {
			session.epoch++;
			refreshTimers(playerId, session);
			markDirty(playerId);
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
		timerPlayers.remove(playerId);
		for (AppliedSkill skill : session.active.values()) {
			remove(environment, player, skill);
		}
		markDirty(playerId);
	}

	// 手动退出只撤销被动与临时效果, 冷却继续倒计时
	synchronized void deactivate(T player, UUID playerId, SkillEnvironment<T> environment) {
		Objects.requireNonNull(playerId, "playerId");
		Objects.requireNonNull(environment, "environment");
		Session session = sessions.get(playerId);
		if (session == null) {
			return;
		}
		for (AppliedSkill skill : session.active.values()) {
			remove(environment, player, skill);
		}
		session.active = Map.of();
		session.points = Map.of();
		session.hunting = false;
		session.epoch++;
		List<ResourceLocation> expired = new ArrayList<>();
		for (Map.Entry<ResourceLocation, SkillState> entry : session.states.entrySet()) {
			SkillState state = entry.getValue();
			state.level = 0;
			state.stacks = 0;
			state.duration = 0;
			state.tempModifiers.clear();
			if (state.cooldown <= 0 && state.internalCooldown <= 0) {
				expired.add(entry.getKey());
			}
		}
		for (ResourceLocation id : expired) {
			session.states.remove(id);
		}
		if (session.states.isEmpty()) {
			sessions.remove(playerId);
			timerPlayers.remove(playerId);
		} else {
			refreshTimers(playerId, session);
		}
		markDirty(playerId);
	}

	// 按优先级与注册顺序触发玩家当前生效技能的规则
	synchronized boolean trigger(UUID playerId, RuleEvent event) {
		return trigger(playerId, event, (priority) -> {
		});
	}

	// 插入外部规则后重新检查取消、换装与冷却
	synchronized boolean trigger(UUID playerId, RuleEvent event, IntConsumer beforePriority) {
		Objects.requireNonNull(playerId, "playerId");
		Objects.requireNonNull(event, "event");
		Session session = sessions.get(playerId);
		if (session == null || !session.hunting || session.active.isEmpty() || event.isCanceled()) {
			return false;
		}
		ResourceLocation triggerId = event.getTrigger();
		long epoch = session.epoch;
		Set<String> activeTokens = ACTIVE_TRIGGERS.get();
		String token = playerId + "|" + triggerId;
		if (activeTokens.size() >= MAX_TRIGGER_DEPTH || !activeTokens.add(token)) {
			return false;
		}
		try {
			List<Candidate> candidates = new ArrayList<>();
			int skillOrder = 0;
			for (Map.Entry<ResourceLocation, AppliedSkill> entry : session.active.entrySet()) {
				ResourceLocation skillId = entry.getKey();
				SkillState state = session.states.get(skillId);
				if (state == null || state.definition == null) {
					continue;
				}
				if (state.cooldown <= 0 && state.internalCooldown <= 0) {
					List<Rule> rules = state.definition.getRules(state.level);
					for (int index = 0; index < rules.size(); index++) {
						Rule rule = rules.get(index);
						if (rule.getTrigger().equals(triggerId)) {
							candidates.add(new Candidate(rule, state, skillId, state.level, skillOrder, index));
						}
					}
				}
				skillOrder++;
			}
			if (candidates.isEmpty()) {
				return false;
			}
			candidates.sort(new Comparator<Candidate>() {
				@Override
				public int compare(Candidate left, Candidate right) {
					int priority = Integer.compare(right.rule.getPriority(), left.rule.getPriority());
					if (priority != 0) {
						return priority;
					}
					int skill = Integer.compare(left.skillOrder, right.skillOrder);
					if (skill != 0) {
						return skill;
					}
					return Integer.compare(left.ruleIndex, right.ruleIndex);
				}
			});
			Set<SkillState> executedStates = new LinkedHashSet<>();
			boolean anyExecuted = false;
			boolean aborted = false;
			for (Candidate candidate : candidates) {
				if (!event.isCanceled()) {
					beforePriority.accept(candidate.rule.getPriority());
				}
				if (event.isCanceled()) {
					break;
				}
				if (!isCurrent(playerId, session, epoch)) {
					aborted = true;
					break;
				}
				SkillState state = candidate.state;
				if (session.states.get(candidate.skillId) != state || state.level != candidate.level) {
					aborted = true;
					break;
				}
				if (state.cooldown > 0 || state.internalCooldown > 0) {
					continue;
				}
				List<ResourceLocation> stack = CURRENT_SKILLS.get();
				stack.add(candidate.skillId);
				boolean executed;
				try {
					executed = candidate.rule.execute(event, state.level);
				} finally {
					stack.remove(stack.size() - 1);
					if (stack.isEmpty()) {
						CURRENT_SKILLS.remove();
					}
				}
				if (executed) {
					anyExecuted = true;
				}
				if (!isCurrent(playerId, session, epoch)) {
					if (executed) {
						executedStates.add(state);
					}
					aborted = true;
					break;
				}
				if (executed) {
					executedStates.add(state);
				}
			}
			if (!anyExecuted) {
				return false;
			}
			if (aborted) {
				return true;
			}
			for (SkillState state : executedStates) {
				applyTrigger(state);
			}
			markDirty(playerId);
			refreshTimers(playerId, session);
			return true;
		} finally {
			activeTokens.remove(token);
			if (activeTokens.isEmpty()) {
				ACTIVE_TRIGGERS.remove();
			}
		}
	}

	// 推进全部含倒计时技能的冷却与持续时间
	synchronized void tick() {
		if (timerPlayers.isEmpty()) {
			return;
		}
		List<UUID> players = new ArrayList<>(timerPlayers);
		for (UUID playerId : players) {
			Session session = sessions.get(playerId);
			if (session == null) {
				timerPlayers.remove(playerId);
				continue;
			}
			boolean boundary = false;
			List<ResourceLocation> expired = new ArrayList<>();
			for (Map.Entry<ResourceLocation, SkillState> entry : session.states.entrySet()) {
				SkillState state = entry.getValue();
				if (state.cooldown > 0) {
					state.cooldown--;
					if (state.cooldown == 0) {
						boundary = true;
					}
				}
				if (state.internalCooldown > 0) {
					state.internalCooldown--;
					if (state.internalCooldown == 0) {
						boundary = true;
					}
				}
				if (state.duration > 0) {
					state.duration--;
					if (state.duration == 0) {
						state.stacks = 0;
						state.tempModifiers.clear();
						boundary = true;
					}
				}
				if (state.level == 0 && state.cooldown <= 0 && state.internalCooldown <= 0
						&& state.duration <= 0 && state.tempModifiers.isEmpty()) {
					expired.add(entry.getKey());
				}
			}
			for (ResourceLocation id : expired) {
				session.states.remove(id);
				boundary = true;
			}
			if (session.states.isEmpty() && session.active.isEmpty() && session.points.isEmpty()) {
				sessions.remove(playerId);
				timerPlayers.remove(playerId);
				boundary = true;
			} else {
				refreshTimers(playerId, session);
			}
			if (boundary) {
				session.epoch++;
				markDirty(playerId);
			}
		}
	}

	// 读取技能剩余普通冷却
	synchronized int cooldown(UUID playerId, ResourceLocation skillId) {
		SkillState state = state(playerId, skillId);
		return state == null ? 0 : state.cooldown;
	}

	// 读取技能剩余内置冷却
	synchronized int internalCooldown(UUID playerId, ResourceLocation skillId) {
		SkillState state = state(playerId, skillId);
		return state == null ? 0 : state.internalCooldown;
	}

	synchronized int stacks(UUID playerId, ResourceLocation skillId) {
		SkillState state = state(playerId, skillId);
		return state == null ? 0 : state.stacks;
	}

	synchronized int duration(UUID playerId, ResourceLocation skillId) {
		SkillState state = state(playerId, skillId);
		return state == null ? 0 : state.duration;
	}

	synchronized int temporaryModifiers(UUID playerId, ResourceLocation skillId) {
		SkillState state = state(playerId, skillId);
		return state == null ? 0 : state.tempModifiers.size();
	}

	// 把技能当前冷却映射为条件求值快照
	synchronized Map<ResourceLocation, Integer> cooldowns(UUID playerId) {
		Session session = sessions.get(playerId);
		if (session == null) {
			return Map.of();
		}
		Map<ResourceLocation, Integer> result = new LinkedHashMap<>();
		for (Map.Entry<ResourceLocation, SkillState> entry : session.states.entrySet()) {
			result.put(entry.getKey(), entry.getValue().cooldown);
		}
		return Map.copyOf(result);
	}

	// 增减当前生效技能的层数, 失败返回 -1
	synchronized int addStacks(UUID playerId, ResourceLocation skillId, int amount) {
		SkillState state = activeState(playerId, skillId);
		if (state == null) {
			return -1;
		}
		int max = maxStacks(state);
		int next = state.stacks + amount;
		if (next < 0) {
			next = 0;
		}
		if (next > max) {
			next = max;
		}
		state.stacks = next;
		markDirty(playerId);
		return next;
	}

	// 设置层数并限幅到最大层数
	synchronized int setStacks(UUID playerId, ResourceLocation skillId, int value) {
		SkillState state = activeState(playerId, skillId);
		if (state == null) {
			return -1;
		}
		int next = value;
		if (next < 0) {
			next = 0;
		}
		int max = maxStacks(state);
		if (next > max) {
			next = max;
		}
		state.stacks = next;
		markDirty(playerId);
		return next;
	}

	// 设置持续剩余时间, 负值按零处理
	synchronized int setDuration(UUID playerId, ResourceLocation skillId, int ticks) {
		SkillState state = activeState(playerId, skillId);
		if (state == null) {
			return -1;
		}
		state.duration = Math.max(0, ticks);
		Session session = sessions.get(playerId);
		if (session != null) {
			refreshTimers(playerId, session);
		}
		markDirty(playerId);
		return state.duration;
	}

	// 设置普通冷却并钳制为非负
	synchronized int startCooldown(UUID playerId, ResourceLocation skillId, int ticks) {
		return setCooldown(playerId, skillId, ticks, false);
	}

	// 设置内置冷却并钳制为非负
	synchronized int startInternalCooldown(UUID playerId, ResourceLocation skillId, int ticks) {
		return setCooldown(playerId, skillId, ticks, true);
	}

	// 清除普通冷却, 返回是否确实清除
	synchronized boolean clearCooldown(UUID playerId, ResourceLocation skillId) {
		SkillState state = state(playerId, skillId);
		if (state == null) {
			return false;
		}
		boolean cleared = state.cooldown > 0;
		state.cooldown = 0;
		Session session = sessions.get(playerId);
		if (session != null) {
			refreshTimers(playerId, session);
		}
		if (cleared) {
			markDirty(playerId);
		}
		return cleared;
	}

	// 添加临时修正, 相同修正不重复叠加
	synchronized boolean addTemporaryModifier(UUID playerId, ResourceLocation skillId, ModifierEntry modifier) {
		Objects.requireNonNull(modifier, "modifier");
		SkillState state = activeState(playerId, skillId);
		if (state == null) {
			return false;
		}
		for (ModifierEntry existing : state.tempModifiers) {
			if (sameModifier(existing, modifier)) {
				return false;
			}
		}
		state.tempModifiers.add(modifier);
		markDirty(playerId);
		return true;
	}

	// 移除与给定条目相同的临时修正
	synchronized boolean removeTemporaryModifier(UUID playerId, ResourceLocation skillId, ModifierEntry modifier) {
		Objects.requireNonNull(modifier, "modifier");
		SkillState state = activeState(playerId, skillId);
		if (state == null) {
			return false;
		}
		for (int index = 0; index < state.tempModifiers.size(); index++) {
			if (sameModifier(state.tempModifiers.get(index), modifier)) {
				state.tempModifiers.remove(index);
				markDirty(playerId);
				return true;
			}
		}
		return false;
	}

	// 清空技能的全部临时修正
	synchronized boolean clearTemporaryModifiers(UUID playerId, ResourceLocation skillId) {
		SkillState state = activeState(playerId, skillId);
		if (state == null || state.tempModifiers.isEmpty()) {
			return false;
		}
		state.tempModifiers.clear();
		markDirty(playerId);
		return true;
	}

	// 构建只读快照, 含仅保留冷却的退出技能
	synchronized SkillSnapshot snapshot(UUID playerId) {
		Session session = sessions.get(playerId);
		if (session == null) {
			return SkillSnapshot.EMPTY;
		}
		Set<ResourceLocation> ids = new LinkedHashSet<>(session.active.keySet());
		ids.addAll(session.states.keySet());
		List<ResourceLocation> ordered = new ArrayList<>(ids);
		ordered.sort(new Comparator<ResourceLocation>() {
			@Override
			public int compare(ResourceLocation left, ResourceLocation right) {
				return left.toString().compareTo(right.toString());
			}
		});
		List<SkillSnapshot.Entry> entries = new ArrayList<>();
		for (ResourceLocation id : ordered) {
			SkillState state = session.states.get(id);
			AppliedSkill skill = session.active.get(id);
			int points = session.points.getOrDefault(id, 0);
			int level = skill == null ? 0 : skill.level;
			int cooldown = state == null ? 0 : state.cooldown;
			int internal = state == null ? 0 : state.internalCooldown;
			int stacks = state == null ? 0 : state.stacks;
			int duration = state == null ? 0 : state.duration;
			int temporary = state == null ? 0 : state.tempModifiers.size();
			entries.add(new SkillSnapshot.Entry(id, points, level, cooldown, internal, stacks, duration, temporary));
		}
		return new SkillSnapshot(entries);
	}

	// 返回当前含技能状态的玩家 id, 用于粗粒度周期同步
	synchronized Set<UUID> snapshotPlayers() {
		Set<UUID> result = new LinkedHashSet<>();
		for (Map.Entry<UUID, Session> entry : sessions.entrySet()) {
			if (!entry.getValue().states.isEmpty() || !entry.getValue().active.isEmpty()) {
				result.add(entry.getKey());
			}
		}
		return result;
	}

	// 取出并清空待同步的玩家 id
	synchronized Set<UUID> takeDirty() {
		if (dirty.isEmpty()) {
			return Set.of();
		}
		Set<UUID> copy = new LinkedHashSet<>(dirty);
		dirty.clear();
		return copy;
	}

	// 停服后丢弃全部内存状态
	synchronized void reset() {
		sessions.clear();
		timerPlayers.clear();
		dirty.clear();
	}

	// 读取正在执行规则的技能 id
	@Nullable
	static ResourceLocation currentSkillId() {
		List<ResourceLocation> stack = CURRENT_SKILLS.get();
		if (stack.isEmpty()) {
			return null;
		}
		return stack.get(stack.size() - 1);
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

	// 汇总当前生效技能的被动修正与临时修正
	synchronized List<ModifierEntry> entries(UUID playerId) {
		Session session = sessions.get(playerId);
		if (session == null) {
			return List.of();
		}
		List<ModifierEntry> entries = new ArrayList<>();
		for (Map.Entry<ResourceLocation, AppliedSkill> entry : session.active.entrySet()) {
			entries.addAll(entry.getValue().entries);
			SkillState state = session.states.get(entry.getKey());
			if (state != null) {
				entries.addAll(state.tempModifiers);
			}
		}
		return List.copyOf(entries);
	}

	synchronized ModifierSnapshot modifiers(UUID playerId) {
		return ModifierApi.snapshot(entries(playerId));
	}

	private int setCooldown(UUID playerId, ResourceLocation skillId, int ticks, boolean internal) {
		SkillState state = state(playerId, skillId);
		if (state == null) {
			return -1;
		}
		int next = Math.max(0, ticks);
		if (internal) {
			state.internalCooldown = next;
		} else {
			state.cooldown = next;
		}
		Session session = sessions.get(playerId);
		if (session != null) {
			refreshTimers(playerId, session);
		}
		markDirty(playerId);
		return next;
	}

	private boolean isCurrent(UUID playerId, Session session, long epoch) {
		return sessions.get(playerId) == session && session.hunting && session.epoch == epoch;
	}

	private static void applyTrigger(SkillState state) {
		SkillDefinition definition = state.definition;
		if (definition == null) {
			return;
		}
		if (definition.getMaxStacks() > 0) {
			state.stacks = Math.min(definition.getMaxStacks(), state.stacks + 1);
		}
		if (definition.getDurationTicks() > 0) {
			state.duration = definition.getDurationTicks();
		}
		if (definition.getCooldownTicks() > 0) {
			state.cooldown = definition.getCooldownTicks();
		}
		if (definition.getInternalCooldownTicks() > 0) {
			state.internalCooldown = definition.getInternalCooldownTicks();
		}
	}

	private static int maxStacks(SkillState state) {
		if (state.definition == null) {
			return 1;
		}
		return state.definition.getMaxStacks();
	}

	private static boolean sameModifier(ModifierEntry left, ModifierEntry right) {
		return left.getStatKey().equals(right.getStatKey()) && left.getStage() == right.getStage()
				&& Double.compare(left.getValue(), right.getValue()) == 0
				&& left.getPriority() == right.getPriority();
	}

	@Nullable
	private SkillState state(UUID playerId, ResourceLocation skillId) {
		Session session = sessions.get(playerId);
		if (session == null) {
			return null;
		}
		return session.states.get(skillId);
	}

	@Nullable
	private SkillState activeState(UUID playerId, ResourceLocation skillId) {
		SkillState state = state(playerId, skillId);
		if (state == null || state.level <= 0) {
			return null;
		}
		return state;
	}

	private void refreshTimers(UUID playerId, Session session) {
		boolean any = false;
		for (SkillState state : session.states.values()) {
			if (state.cooldown > 0 || state.internalCooldown > 0 || state.duration > 0) {
				any = true;
				break;
			}
		}
		if (any) {
			timerPlayers.add(playerId);
		} else {
			timerPlayers.remove(playerId);
		}
	}

	private void markDirty(UUID playerId) {
		dirty.add(playerId);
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

	private static class Candidate {
		private final Rule rule;
		private final SkillState state;
		private final ResourceLocation skillId;
		private final int level;
		private final int skillOrder;
		private final int ruleIndex;

		private Candidate(Rule rule, SkillState state, ResourceLocation skillId, int level, int skillOrder, int ruleIndex) {
			this.rule = rule;
			this.state = state;
			this.skillId = skillId;
			this.level = level;
			this.skillOrder = skillOrder;
			this.ruleIndex = ruleIndex;
		}
	}

	private static class SkillState {
		private SkillDefinition definition;
		private int level;
		private int cooldown;
		private int internalCooldown;
		private int stacks;
		private int duration;
		private final List<ModifierEntry> tempModifiers = new ArrayList<>();

		private SkillState(SkillDefinition definition, int level) {
			this.definition = definition;
			this.level = level;
		}
	}

	private static class Session {
		private Map<ResourceLocation, Integer> points;
		private Map<ResourceLocation, AppliedSkill> active;
		private final Map<ResourceLocation, SkillState> states;
		private boolean hunting;
		private long epoch;

		private Session(Map<ResourceLocation, Integer> points, Map<ResourceLocation, AppliedSkill> active,
				Map<ResourceLocation, SkillState> states) {
			this.points = Map.copyOf(points);
			this.active = active;
			this.states = states;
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