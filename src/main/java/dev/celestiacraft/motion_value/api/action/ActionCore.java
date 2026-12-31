package dev.celestiacraft.motion_value.api.action;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.attack.AttackSegmentRuntime;
import dev.celestiacraft.motion_value.api.move.AttackerDefinition;
import dev.celestiacraft.motion_value.api.move.MoveAction;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

class ActionCore {
	interface ActorHandle {
		UUID uuid();

		int entityId();

		boolean isPlayer();

		@Nullable
		LivingEntity entity();

		@Nullable
		ItemStack weapon();

		@Nullable
		ResourceLocation attackerId();

		@Nullable
		ActionStartResult startFailure();

		@Nullable
		ActionInterruptReason invalidationReason(@Nullable ItemStack weapon);

		Object levelKey();

		void sync(ActionSnapshot snapshot);
	}

	interface Hooks {
		@Nullable
		MoveDefinition findMove(ResourceLocation id);

		MoveDefinition selectVariant(MoveDefinition move, RuleContext context);

		void updateWindows(ActorHandle actor, MoveDefinition move, int tick);

		void clearWindows(ActorHandle actor);

		int tickAttack(ActorHandle actor, MoveDefinition move, AttackSegmentRuntime runtime, int tick, RuleValues values);

		void endAttack(AttackSegmentRuntime runtime);

		boolean preStart(ActionContext context, ActionSnapshot snapshot);

		void started(ActionContext context, ActionSnapshot snapshot);

		void phaseChanged(ActionContext context, ActionPhase previous, ActionPhase phase, ActionSnapshot snapshot);

		void ended(ActionContext context, ActionSnapshot snapshot);

		void interrupted(ActionContext context, ActionInterruptReason reason, ActionSnapshot snapshot);

		default Map<ResourceLocation, Double> resourceValues(ActorHandle actor) {
			return Map.of();
		}

		default Map<ResourceLocation, Integer> enhancementValues(ActorHandle actor) {
			return Map.of();
		}

		default List<ResourceLocation> knownMoves(ActorHandle actor) {
			return List.of();
		}

		default void actionStart(ActionContext context) {
		}

		default void actionEnd(ActionContext context) {
		}
	}

	private enum EntryKind {
		DISPATCH,
		RESUME,
		FINISH
	}

	private static class ActorState {
		private ActorHandle handle;
		private final Map<ResourceLocation, Integer> cooldowns = new LinkedHashMap<>();
		private ActiveAction action;

		// 绑定持有者的运行时句柄
		private ActorState(ActorHandle handle) {
			this.handle = handle;
		}
	}

	private static class ActiveAction {
		private final long instanceId;
		private final ResourceLocation moveId;
		private final MoveDefinition definition;
		private final RuleValues values;
		private final @Nullable ItemStack weapon;
		private final AttackSegmentRuntime runtime;
		private final ActionContext context;
		private final int duration;
		private int currentTick = -1;
		private int nextTick = 0;
		private int hitStopRemaining = 0;
		private ActionPhase phase = ActionPhase.ACTIVE;
		private boolean finished;

		// 固化一次动作实例使用的定义与运行时
		private ActiveAction(long instanceId, ResourceLocation moveId, MoveDefinition definition,
				RuleValues values, @Nullable ItemStack weapon, AttackSegmentRuntime runtime, ActionContext context) {
			this.instanceId = instanceId;
			this.moveId = moveId;
			this.definition = definition;
			this.values = values;
			this.weapon = weapon;
			this.runtime = runtime;
			this.context = context;
			this.duration = definition.getAction().getDuration();
		}
	}

	private static class TickEntry {
		private final ActorState state;
		private final ActiveAction active;
		private final int tick;
		private final EntryKind kind;
		private ActionInterruptReason interruptReason;
		private int hitStop;

		// 保存本 tick 与具体动作实例绑定的阶段项
		private TickEntry(ActorState state, ActiveAction active, int tick, EntryKind kind,
				@Nullable ActionInterruptReason interruptReason) {
			this.state = state;
			this.active = active;
			this.tick = tick;
			this.kind = kind;
			this.interruptReason = interruptReason;
		}
	}

	private static class InputKey {
		private final ResourceLocation attackerId;
		private final ResourceLocation inputId;

		// 保存输入映射的复合键
		private InputKey(ResourceLocation attackerId, ResourceLocation inputId) {
			this.attackerId = attackerId;
			this.inputId = inputId;
		}

		@Override
		public boolean equals(Object other) {
			if (this == other) {
				return true;
			}
			if (!(other instanceof InputKey key)) {
				return false;
			}
			return attackerId.equals(key.attackerId) && inputId.equals(key.inputId);
		}

		@Override
		public int hashCode() {
			return Objects.hash(attackerId, inputId);
		}
	}

	private final Hooks hooks;
	private final Map<UUID, ActorState> states = new LinkedHashMap<>();
	private final Set<UUID> starting = new HashSet<>();
	private final Map<ResourceLocation, ActionCostHandler> costHandlers = new LinkedHashMap<>();
	private final Map<InputKey, ResourceLocation> inputs = new HashMap<>();
	private @Nullable ActionValueProvider valueProvider;
	private ActionCooldownTiming cooldownTiming = ActionCooldownTiming.START;
	private long nextInstanceId = 0L;
	private boolean ticking;

	// 绑定钩子并初始化默认数值来源
	ActionCore(Hooks hooks) {
		this.hooks = Objects.requireNonNull(hooks, "hooks");
	}

	// 注册按 id 引用的消耗处理器
	void registerCostHandler(ResourceLocation id, ActionCostHandler handler) {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(handler, "handler");
		if (costHandlers.putIfAbsent(id, handler) != null) {
			throw new IllegalArgumentException("Duplicate cost handler: " + id);
		}
	}

	// 替换数值来源, 用于变体与条件求值
	void setValueProvider(ActionValueProvider provider) {
		this.valueProvider = Objects.requireNonNull(provider, "provider");
	}

	// 设置冷却从动作开始还是完成时计时
	void setCooldownTiming(ActionCooldownTiming timing) {
		this.cooldownTiming = Objects.requireNonNull(timing, "timing");
	}

	// 绑定攻击者输入意图对应的招式
	void registerInput(ResourceLocation attackerId, ResourceLocation inputId, ResourceLocation moveId) {
		Objects.requireNonNull(attackerId, "attackerId");
		Objects.requireNonNull(inputId, "inputId");
		Objects.requireNonNull(moveId, "moveId");
		inputs.put(new InputKey(attackerId, inputId), moveId);
	}

	// 查询输入意图解析出的招式
	@Nullable
	ResourceLocation inputMove(ResourceLocation attackerId, ResourceLocation inputId) {
		return inputs.get(new InputKey(attackerId, inputId));
	}

	// 防止同一持有者重入启动导致重复付款
	ActionStartResult start(ActorHandle actor, ResourceLocation moveId, @Nullable RuleValues explicitValues) {
		if (actor == null || moveId == null) {
			return ActionStartResult.INVALID_ACTOR;
		}
		UUID uuid = actor.uuid();
		if (!starting.add(uuid)) {
			return ActionStartResult.ALREADY_ACTING;
		}
		try {
			return startInternal(actor, uuid, moveId, explicitValues);
		} finally {
			starting.remove(uuid);
		}
	}

	// 执行校验, 变体, 预留提交与状态安装
	private ActionStartResult startInternal(ActorHandle actor, UUID uuid, ResourceLocation moveId,
			@Nullable RuleValues explicitValues) {
		ActionStartResult startFailure = actor.startFailure();
		if (startFailure != null) {
			return startFailure;
		}
		ActorState state = states.get(uuid);
		if (state != null && state.action != null) {
			return ActionStartResult.ALREADY_ACTING;
		}
		MoveDefinition base = hooks.findMove(moveId);
		if (base == null) {
			return ActionStartResult.UNKNOWN_MOVE;
		}
		ResourceLocation attackerId = actor.attackerId();
		if (attackerId == null || !base.getAttacker().getId().equals(attackerId)) {
			return ActionStartResult.WRONG_ATTACKER;
		}
		AttackerDefinition.Kind expected = actor.isPlayer()
				? AttackerDefinition.Kind.WEAPON : AttackerDefinition.Kind.MONSTER;
		if (base.getAttacker().getKind() != expected) {
			return ActionStartResult.WRONG_ATTACKER;
		}
		RuleValues values = explicitValues;
		if (values == null) {
			if (valueProvider != null) {
				values = valueProvider.values(actor.entity(), actor.weapon());
			} else {
				values = defaultValues(state, actor);
			}
		}
		if (values == null) {
			return ActionStartResult.INVALID_VALUES;
		}
		ActionStartResult requirement = prerequisites(base, values);
		if (requirement != null) {
			return requirement;
		}
		RuleContext ruleContext = new RuleContext(actor.entity(), actor.entity(), null, null, 0, values);
		MoveDefinition selected = hooks.selectVariant(base, ruleContext);
		if (selected == null) {
			return ActionStartResult.INVALID_VALUES;
		}
		ActionStartResult selectedRequirement = prerequisites(selected, values);
		if (selectedRequirement != null) {
			return selectedRequirement;
		}
		ActorState checked = states.get(uuid);
		if (checked != null && checked.cooldowns.getOrDefault(moveId, 0) > 0) {
			return ActionStartResult.ON_COOLDOWN;
		}
		long instanceId = ++nextInstanceId;
		ActionContext context = new ActionContext(actor.entity(), actor.weapon(), moveId, selected, values, instanceId);
		ActionSnapshot planned = new ActionSnapshot(true, actor.entityId(), uuid, moveId, instanceId,
				0, selected.getAction().getDuration(), 0, ActionPhase.ACTIVE);
		List<Map.Entry<ResourceLocation, Double>> costs = new ArrayList<>(selected.getCosts().entrySet());
		costs.sort(new Comparator<Map.Entry<ResourceLocation, Double>>() {
			@Override
			public int compare(Map.Entry<ResourceLocation, Double> left, Map.Entry<ResourceLocation, Double> right) {
				return left.getKey().toString().compareTo(right.getKey().toString());
			}
		});
		List<ActionCostHandler.Payment> prepared = new ArrayList<>();
		for (Map.Entry<ResourceLocation, Double> entry : costs) {
			double amount = entry.getValue();
			if (amount <= 0.0D) {
				continue;
			}
			ActionCostHandler handler = costHandlers.get(entry.getKey());
			if (handler == null) {
				rollback(prepared);
				return ActionStartResult.COST_UNAVAILABLE;
			}
			ActionCostHandler.Payment payment;
			try {
				payment = handler.prepare(context, amount);
			} catch (RuntimeException exception) {
				rollback(prepared);
				throw exception;
			}
			if (payment == null) {
				rollback(prepared);
				return ActionStartResult.COST_UNAVAILABLE;
			}
			prepared.add(payment);
		}
		boolean allowed;
		try {
			allowed = hooks.preStart(context, planned);
		} catch (RuntimeException exception) {
			rollback(prepared);
			throw exception;
		}
		if (!allowed) {
			rollback(prepared);
			return ActionStartResult.CANCELLED;
		}
		ActionStartResult invalid = validateOwner(actor, context);
		if (invalid != null) {
			rollback(prepared);
			return invalid;
		}
		for (ActionCostHandler.Payment payment : prepared) {
			boolean committed = false;
			try {
				committed = payment.commit();
			} catch (RuntimeException exception) {
				rollback(prepared);
				return ActionStartResult.COST_COMMIT_FAILED;
			}
			if (!committed) {
				rollback(prepared);
				return ActionStartResult.COST_COMMIT_FAILED;
			}
		}
		if (!prepared.isEmpty()) {
			invalid = validateOwner(actor, context);
			if (invalid != null) {
				rollback(prepared);
				return invalid;
			}
		}
		ActorState target = states.get(uuid);
		if (target != null && target.action != null) {
			rollback(prepared);
			return ActionStartResult.ALREADY_ACTING;
		}
		if (target == null) {
			target = new ActorState(actor);
			states.put(uuid, target);
		} else {
			target.handle = actor;
		}
		AttackSegmentRuntime runtime = new AttackSegmentRuntime(uuid, selected);
		ActiveAction active = new ActiveAction(instanceId, moveId, selected, values, actor.weapon(), runtime, context);
		target.action = active;
		if (selected.getCooldown() > 0 && cooldownTiming == ActionCooldownTiming.START) {
			target.cooldowns.put(moveId, selected.getCooldown());
		}
		hooks.actionStart(context);
		if (isCurrent(target, active)) {
			hooks.started(context, planned);
			if (isCurrent(target, active)) {
				actor.sync(planned);
			}
		}
		return ActionStartResult.SUCCESS;
	}

	// 启动事件与扣费回调均可能换装或退出狩猎模式
	@Nullable
	private static ActionStartResult validateOwner(ActorHandle actor, ActionContext context) {
		ActionStartResult failure = actor.startFailure();
		if (failure != null) {
			return failure;
		}
		if (actor.isPlayer() && actor.weapon() != context.getWeapon()) {
			return ActionStartResult.INVALID_WEAPON;
		}
		return null;
	}

	RuleValues actionValues(UUID id) {
		ActorState state = states.get(id);
		return state == null || state.action == null ? RuleValues.EMPTY : state.action.values;
	}

	// 校验招式声明的模式与强化态需求
	@Nullable
	private static ActionStartResult prerequisites(MoveDefinition definition, RuleValues values) {
		ResourceLocation mode = definition.getMode();
		if (mode != null && !mode.equals(values.getMode())) {
			return ActionStartResult.MODE_MISMATCH;
		}
		for (ResourceLocation enhancement : definition.getEnhancements()) {
			Integer level = values.getEnhancementLevel(enhancement);
			if (level == null || level <= 0) {
				return ActionStartResult.ENHANCEMENT_MISSING;
			}
		}
		return null;
	}

	// 汇总默认资源值, 强化级与已知动作冷却
	private RuleValues defaultValues(@Nullable ActorState state, ActorHandle actor) {
		Map<ResourceLocation, Double> resources = hooks.resourceValues(actor);
		Map<ResourceLocation, Integer> enhancements = hooks.enhancementValues(actor);
		Map<ResourceLocation, Integer> cooldowns = new LinkedHashMap<>();
		for (ResourceLocation id : hooks.knownMoves(actor)) {
			cooldowns.put(id, state == null ? 0 : state.cooldowns.getOrDefault(id, 0));
		}
		if (state != null) {
			for (Map.Entry<ResourceLocation, Integer> entry : state.cooldowns.entrySet()) {
				cooldowns.putIfAbsent(entry.getKey(), entry.getValue());
			}
		}
		return new RuleValues(null, 0, resources, enhancements, cooldowns);
	}

	// 按准备更新窗口, 命中判定, 收尾三阶段推进
	void tick(Object levelKey) {
		Objects.requireNonNull(levelKey, "levelKey");
		if (ticking) {
			return;
		}
		ticking = true;
		try {
			runTick(levelKey);
		} finally {
			ticking = false;
		}
	}

	// 执行全体三阶段调度并绑定动作实例
	private void runTick(Object levelKey) {
		List<ActorState> ordered = sortedStates();
		List<TickEntry> entries = new ArrayList<>();
		for (ActorState state : ordered) {
			if (states.get(state.handle.uuid()) != state) {
				continue;
			}
			if (!levelKey.equals(state.handle.levelKey())) {
				continue;
			}
			decrementCooldowns(state);
			ActiveAction active = state.action;
			if (active == null) {
				if (state.cooldowns.isEmpty()) {
					states.remove(state.handle.uuid(), state);
				}
				continue;
			}
			ActionInterruptReason invalid = state.handle.invalidationReason(active.weapon);
			if (invalid != null) {
				finish(state, active, invalid);
				continue;
			}
			if (active.hitStopRemaining > 0) {
				active.hitStopRemaining--;
				int frozen = Math.max(active.currentTick, 0);
				hooks.updateWindows(state.handle, active.definition, frozen);
				if (!isCurrent(state, active)) {
					continue;
				}
				if (active.hitStopRemaining > 0) {
					state.handle.sync(snapshot(state, active));
					continue;
				}
				if (active.nextTick >= active.duration) {
					entries.add(new TickEntry(state, active, -1, EntryKind.FINISH, null));
				} else {
					entries.add(new TickEntry(state, active, -1, EntryKind.RESUME, null));
				}
				continue;
			}
			int tick = active.nextTick;
			if (tick >= active.duration) {
				entries.add(new TickEntry(state, active, -1, EntryKind.FINISH, null));
				continue;
			}
			hooks.updateWindows(state.handle, active.definition, tick);
			if (!isCurrent(state, active)) {
				continue;
			}
			entries.add(new TickEntry(state, active, tick, EntryKind.DISPATCH, null));
		}
		for (TickEntry entry : entries) {
			if (entry.kind != EntryKind.DISPATCH || !isCurrent(entry.state, entry.active)) {
				continue;
			}
			ActionInterruptReason invalid = entry.state.handle.invalidationReason(entry.active.weapon);
			if (invalid != null) {
				entry.interruptReason = invalid;
				continue;
			}
			int hitStop = hooks.tickAttack(entry.state.handle, entry.active.definition,
					entry.active.runtime, entry.tick, entry.active.values);
			if (!isCurrent(entry.state, entry.active)) {
				continue;
			}
			entry.hitStop = hitStop;
		}
		for (TickEntry entry : entries) {
			if (!isCurrent(entry.state, entry.active)) {
				continue;
			}
			if (entry.interruptReason != null) {
				finish(entry.state, entry.active, entry.interruptReason);
				continue;
			}
			if (entry.kind == EntryKind.FINISH) {
				finish(entry.state, entry.active, null);
				continue;
			}
			if (entry.kind == EntryKind.RESUME) {
				setPhase(entry.state, entry.active, ActionPhase.ACTIVE);
				continue;
			}
			ActiveAction active = entry.active;
			active.currentTick = entry.tick;
			active.nextTick = entry.tick + 1;
			if (entry.hitStop > 0) {
				active.hitStopRemaining = entry.hitStop;
				setPhase(entry.state, active, ActionPhase.HIT_STOP);
				continue;
			}
			if (active.nextTick >= active.duration) {
				finish(entry.state, active, null);
				continue;
			}
			entry.state.handle.sync(snapshot(entry.state, active));
		}
	}

	// 扣除冷却, 仅在无活动动作时清理过期项
	private void decrementCooldowns(ActorState state) {
		if (state.cooldowns.isEmpty()) {
			return;
		}
		List<ResourceLocation> expired = new ArrayList<>();
		for (Map.Entry<ResourceLocation, Integer> entry : state.cooldowns.entrySet()) {
			int remaining = entry.getValue() - 1;
			if (remaining <= 0) {
				expired.add(entry.getKey());
			} else {
				entry.setValue(remaining);
			}
		}
		for (ResourceLocation id : expired) {
			state.cooldowns.remove(id);
		}
	}

	// 判断阶段项是否仍绑定当前活动实例
	private boolean isCurrent(ActorState state, ActiveAction active) {
		return states.get(state.handle.uuid()) == state && state.action == active;
	}

	// 更新动作阶段并通知阶段事件
	private void setPhase(ActorState state, ActiveAction active, ActionPhase next) {
		ActionPhase previous = active.phase;
		if (previous == next) {
			return;
		}
		active.phase = next;
		ActionSnapshot snapshot = snapshot(state, active);
		hooks.phaseChanged(active.context, previous, next, snapshot);
		if (isCurrent(state, active)) {
			state.handle.sync(snapshot);
		}
	}

	// 结束当前动作并执行全部清理路径
	private void finish(ActorState state, ActiveAction active, @Nullable ActionInterruptReason reason) {
		if (state.action != active || active.finished) {
			return;
		}
		active.finished = true;
		UUID uuid = state.handle.uuid();
		state.action = null;
		active.hitStopRemaining = 0;
		ActionSnapshot snapshot = inactiveSnapshot(state, active);
		if (reason == null && active.definition.getCooldown() > 0
				&& cooldownTiming == ActionCooldownTiming.END) {
			state.cooldowns.put(active.moveId, active.definition.getCooldown());
		}
		try {
			hooks.clearWindows(state.handle);
		} finally {
			hooks.endAttack(active.runtime);
		}
		if (states.get(uuid) == state) {
			if (state.action == null) {
				state.handle.sync(snapshot);
			}
		} else if (!states.containsKey(uuid)) {
			state.handle.sync(snapshot);
		}
		try {
			try {
				hooks.actionEnd(active.context);
			} finally {
				if (reason == null) {
					hooks.ended(active.context, snapshot);
				} else {
					hooks.interrupted(active.context, reason, snapshot);
				}
			}
		} finally {
			if (states.get(uuid) == state && state.action == null && state.cooldowns.isEmpty()) {
				states.remove(uuid, state);
			}
		}
	}

	// 打断当前动作并保留已收冷却
	boolean interrupt(ActorHandle actor, ActionInterruptReason reason) {
		Objects.requireNonNull(reason, "reason");
		if (actor == null) {
			return false;
		}
		ActorState state = states.get(actor.uuid());
		if (state == null) {
			return false;
		}
		state.handle = actor;
		ActiveAction active = state.action;
		if (active == null) {
			return false;
		}
		finish(state, active, reason);
		return true;
	}

	// 先摘除旧状态再结束, 防止误清新动作
	boolean clear(ActorHandle actor, ActionInterruptReason reason) {
		Objects.requireNonNull(reason, "reason");
		if (actor == null) {
			return false;
		}
		ActorState state = states.get(actor.uuid());
		if (state == null) {
			return false;
		}
		state.handle = actor;
		ActiveAction active = state.action;
		states.remove(actor.uuid(), state);
		if (active != null) {
			finish(state, active, reason);
		}
		return true;
	}

	// 按稳定顺序清理全部状态
	void clearAll(ActionInterruptReason reason) {
		Objects.requireNonNull(reason, "reason");
		List<ActorState> ordered = sortedStates();
		for (ActorState state : ordered) {
			if (states.get(state.handle.uuid()) == state) {
				clear(state.handle, reason);
			}
		}
		states.clear();
	}

	// 按 UUID 稳定排序当前状态快照
	private List<ActorState> sortedStates() {
		List<ActorState> ordered = new ArrayList<>(states.values());
		ordered.sort(new Comparator<ActorState>() {
			@Override
			public int compare(ActorState left, ActorState right) {
				return compareUuid(left.handle.uuid(), right.handle.uuid());
			}
		});
		return ordered;
	}

	// 构造当前动作或空闲状态的只读快照
	ActionSnapshot snapshot(ActorHandle actor) {
		Objects.requireNonNull(actor, "actor");
		ActorState state = states.get(actor.uuid());
		if (state == null || state.action == null) {
			return ActionSnapshot.idle(actor.entityId(), actor.uuid());
		}
		return snapshot(state, state.action);
	}

	// 读取当前动作 id
	@Nullable
	ResourceLocation currentMoveId(ActorHandle actor) {
		ActorState state = states.get(actor.uuid());
		if (state == null || state.action == null) {
			return null;
		}
		return state.action.moveId;
	}

	// 查询是否有活动动作
	boolean isActing(ActorHandle actor) {
		ActorState state = states.get(actor.uuid());
		return state != null && state.action != null;
	}

	// 查询指定招式剩余冷却
	int cooldownRemaining(ActorHandle actor, ResourceLocation moveId) {
		ActorState state = states.get(actor.uuid());
		if (state == null) {
			return 0;
		}
		return state.cooldowns.getOrDefault(moveId, 0);
	}

	// 返回当前动作声明的窗口定义
	List<MoveAction.Window> windows(ActorHandle actor) {
		ActorState state = states.get(actor.uuid());
		if (state == null || state.action == null) {
			return List.of();
		}
		return state.action.definition.getAction().getWindows();
	}

	// 返回最近一次已处理的动作 tick
	int currentTick(ActorHandle actor) {
		ActorState state = states.get(actor.uuid());
		if (state == null || state.action == null) {
			return -1;
		}
		return state.action.currentTick;
	}

	// 读取当前动作的阶段
	ActionPhase phase(ActorHandle actor) {
		ActorState state = states.get(actor.uuid());
		if (state == null || state.action == null) {
			return ActionPhase.IDLE;
		}
		return state.action.phase;
	}

	// 生成活动状态快照
	private ActionSnapshot snapshot(ActorState state, ActiveAction active) {
		int tick = Math.min(active.nextTick, active.duration);
		return new ActionSnapshot(true, state.handle.entityId(), state.handle.uuid(), active.moveId,
				active.instanceId, tick, active.duration, active.hitStopRemaining, active.phase);
	}

	// 生成动作结束后的空闲快照
	private ActionSnapshot inactiveSnapshot(ActorState state, ActiveAction active) {
		int tick = Math.min(active.nextTick, active.duration);
		return new ActionSnapshot(false, state.handle.entityId(), state.handle.uuid(), active.moveId,
				active.instanceId, tick, active.duration, 0, ActionPhase.IDLE);
	}

	// 逆序回滚已预留的消耗
	private static void rollback(List<ActionCostHandler.Payment> payments) {
		for (int index = payments.size() - 1; index >= 0; index--) {
			try {
				payments.get(index).rollback();
			} catch (RuntimeException exception) {
				MotionValue.LOGGER.error("Failed to roll back action cost {}", index, exception);
			}
		}
	}

	// 按 UUID 稳定排序持有者
	private static int compareUuid(UUID left, UUID right) {
		int high = Long.compare(left.getMostSignificantBits(), right.getMostSignificantBits());
		if (high != 0) {
			return high;
		}
		return Long.compare(left.getLeastSignificantBits(), right.getLeastSignificantBits());
	}
}