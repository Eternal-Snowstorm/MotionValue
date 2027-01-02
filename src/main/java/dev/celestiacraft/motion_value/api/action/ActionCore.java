package dev.celestiacraft.motion_value.api.action;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.attack.AttackSegmentRuntime;
import dev.celestiacraft.motion_value.api.move.AttackerDefinition;
import dev.celestiacraft.motion_value.api.move.MoveAction;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.modifier.ModifierApi;
import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.modifier.ModifierSnapshot;
import dev.celestiacraft.motion_value.api.rule.Condition;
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

		default @Nullable ResourceLocation initialMode(ActorHandle actor) {
			return null;
		}

		default List<ModifierEntry> modifiers(ActorHandle actor) {
			return List.of();
		}

		default boolean testCondition(Condition condition, RuleContext context) {
			return condition.test(context);
		}

		default void branchTriggered(ActionContext context, ResourceLocation targetMove, RuleValues values) {
		}

		default void modeChanged(ActionContext context, @Nullable ResourceLocation previous, ResourceLocation target,
				RuleValues values) {
		}

		default void actionStart(ActionContext context) {
		}

		default void actionEnd(ActionContext context) {
		}

		default void actionEnd(ActionContext context, RuleValues values) {
			actionEnd(context);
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

	private static class BufferedIntent {
		private final ResourceLocation inputId;
		private final int expiresAt;

		// 保存按逻辑 tick 过期的输入意图
		private BufferedIntent(ResourceLocation inputId, int expiresAt) {
			this.inputId = inputId;
			this.expiresAt = expiresAt;
		}
	}

	private static class BranchReplacement {
		private final ActiveAction oldActive;
		private final ActionContext oldContext;
		private final RuleValues branchValues;

		// 保存取消窗替换前的旧动作与条件值
		private BranchReplacement(ActiveAction oldActive, ActionContext oldContext, RuleValues branchValues) {
			this.oldActive = oldActive;
			this.oldContext = oldContext;
			this.branchValues = branchValues;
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
		private final int cooldown;
		private final ModifierSnapshot modifiers;
		private final @Nullable MoveAction.Charge charge;
		private final int[] chargeThresholds;
		private final @Nullable MoveAction.Channel channel;
		private final Map<ResourceLocation, Double> channelCosts;
		private final @Nullable ResourceLocation startInputId;
		private @Nullable BufferedIntent buffered;
		private @Nullable ResourceLocation pendingMove;
		private @Nullable RuleValues pendingValues;
		private @Nullable ResourceLocation pendingInputId;
		private int currentTick = -1;
		private int nextTick = 0;
		private int hitStopRemaining = 0;
		private int chargeTicks = 0;
		private int chargeLevel = 0;
		private boolean chargeReleased;
		private boolean waitingRelease;
		private boolean channelReleased;
		private ActionPhase phase = ActionPhase.ACTIVE;
		private boolean finished;

		// 固化一次动作实例使用的定义与运行时
		private ActiveAction(long instanceId, ResourceLocation moveId, MoveDefinition definition,
				RuleValues values, @Nullable ItemStack weapon, AttackSegmentRuntime runtime, ActionContext context,
				int cooldown, ModifierSnapshot modifiers, @Nullable MoveAction.Charge charge, int[] chargeThresholds,
				@Nullable MoveAction.Channel channel, Map<ResourceLocation, Double> channelCosts,
				@Nullable ResourceLocation startInputId, boolean inputHeld) {
			this.instanceId = instanceId;
			this.moveId = moveId;
			this.definition = definition;
			this.values = values;
			this.weapon = weapon;
			this.runtime = runtime;
			this.context = context;
			this.cooldown = cooldown;
			this.modifiers = modifiers;
			this.charge = charge;
			this.chargeThresholds = chargeThresholds;
			this.channel = channel;
			this.channelCosts = channelCosts;
			this.startInputId = startInputId;
			this.duration = definition.getAction().getDuration();
			if (charge != null && startInputId != null && !inputHeld) {
				this.chargeReleased = true;
			}
			this.waitingRelease = charge != null && charge.isHold() && !this.chargeReleased;
			this.channelReleased = channel != null && startInputId != null && !inputHeld;
		}

		// 推进一次蓄力时间并刷新等级
		private void advanceCharge() {
			if (charge == null || chargeReleased || chargeThresholds.length == 0) {
				return;
			}
			int maximum = chargeThresholds[chargeThresholds.length - 1];
			if (chargeTicks >= maximum) {
				return;
			}
			chargeTicks++;
			while (chargeLevel < chargeThresholds.length && chargeTicks >= chargeThresholds[chargeLevel]) {
				chargeLevel++;
			}
		}

		// 判断当前是否仍处于蓄力状态
		private boolean charging() {
			return charge != null && !chargeReleased;
		}

		// 判断引导是否仍处于按住状态
		private boolean channeling() {
			return channel != null && !channelReleased;
		}

		// 返回释放蓄力或引导所使用的输入 id
		private ResourceLocation releaseInput() {
			if (charge != null && charge.getInput() != null) {
				return charge.getInput();
			}
			if (channel != null && channel.getInput() != null) {
				return channel.getInput();
			}
			if (startInputId != null) {
				return startInputId;
			}
			return ActionRuntimeApi.ATTACK_INPUT;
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
	private final Map<UUID, ResourceLocation> modes = new HashMap<>();
	private final Map<UUID, ActorHandle> aiming = new LinkedHashMap<>();
	private final Map<UUID, Set<ResourceLocation>> heldInputs = new HashMap<>();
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

	// 处理输入按下与松开, 松开不启动新动作
	ActionStartResult input(ActorHandle actor, ResourceLocation inputId, boolean pressed) {
		Objects.requireNonNull(actor, "actor");
		Objects.requireNonNull(inputId, "inputId");
		if (ActionRuntimeApi.AIM_INPUT.equals(inputId)) {
			return inputAim(actor, inputId, pressed);
		}
		if (!pressed) {
			markReleased(actor.uuid(), inputId);
			return release(actor, inputId);
		}
		ActionStartResult failure = actor.startFailure();
		if (failure != null) {
			return failure;
		}
		markHeld(actor.uuid(), inputId);
		ActorState state = states.get(actor.uuid());
		ActiveAction active = state == null ? null : state.action;
		if (active != null) {
			return pressActive(state, actor, active, inputId);
		}
		ResourceLocation attackerId = actor.attackerId();
		if (attackerId == null) {
			return ActionStartResult.NO_INPUT;
		}
		ResourceLocation moveId = inputMove(attackerId, inputId);
		if (moveId == null) {
			return ActionStartResult.NO_INPUT;
		}
		return startPipeline(actor, moveId, null, false, null, inputId);
	}

	// 处理按住瞄准与松开结束
	private ActionStartResult inputAim(ActorHandle actor, ResourceLocation inputId, boolean pressed) {
		if (pressed) {
			ActionStartResult failure = actor.startFailure();
			if (failure != null) {
				return failure;
			}
			markHeld(actor.uuid(), inputId);
			aiming.put(actor.uuid(), actor);
			actor.sync(snapshot(actor));
			return ActionStartResult.SUCCESS;
		}
		markReleased(actor.uuid(), inputId);
		if (aiming.remove(actor.uuid()) == null) {
			return ActionStartResult.NO_INPUT;
		}
		actor.sync(snapshot(actor));
		return ActionStartResult.RELEASED;
	}

	// 查询持有者是否正在瞄准
	boolean isAiming(ActorHandle actor) {
		Objects.requireNonNull(actor, "actor");
		return aiming.containsKey(actor.uuid());
	}

	// 记录已按下的输入键
	private void markHeld(UUID uuid, ResourceLocation inputId) {
		Set<ResourceLocation> held = heldInputs.get(uuid);
		if (held == null) {
			held = new HashSet<>();
			heldInputs.put(uuid, held);
		}
		held.add(inputId);
	}

	// 移除已松开的输入键
	private void markReleased(UUID uuid, ResourceLocation inputId) {
		Set<ResourceLocation> held = heldInputs.get(uuid);
		if (held == null) {
			return;
		}
		held.remove(inputId);
		if (held.isEmpty()) {
			heldInputs.remove(uuid);
		}
	}

	// 判断指定输入键是否仍按住
	boolean inputHeld(UUID uuid, @Nullable ResourceLocation inputId) {
		if (inputId == null) {
			return true;
		}
		Set<ResourceLocation> held = heldInputs.get(uuid);
		return held != null && held.contains(inputId);
	}

	// 松开当前蓄力或引导输入
	private ActionStartResult release(ActorHandle actor, ResourceLocation inputId) {
		ActorState state = states.get(actor.uuid());
		if (state == null || state.action == null) {
			return ActionStartResult.NO_INPUT;
		}
		ActiveAction active = state.action;
		if (!active.releaseInput().equals(inputId)) {
			return ActionStartResult.NO_INPUT;
		}
		if (active.channel != null) {
			finish(state, active, null);
			return ActionStartResult.RELEASED;
		}
		if (active.charge != null && !active.chargeReleased) {
			active.chargeReleased = true;
			active.waitingRelease = false;
			state.handle.sync(snapshot(state, active));
			return ActionStartResult.RELEASED;
		}
		return ActionStartResult.NO_INPUT;
	}

	// 在活动动作中处理按下输入与派生窗口
	private ActionStartResult pressActive(ActorState state, ActorHandle actor, ActiveAction active,
			ResourceLocation inputId) {
		int tick = windowTick(active);
		int buffer = active.definition.getAction().getInput().getBuffer();
		active.buffered = null;
		boolean future = false;
		for (MoveAction.Branch branch : active.definition.getAction().getBranches()) {
			if (!branch.getInput().equals(inputId)) {
				continue;
			}
			MoveAction.Window window = branch.getWindow();
			if (tick >= window.getStart() && tick < window.getEnd()) {
				RuleValues branchValues = dynamicValues(state, actor, active);
				RuleContext branchContext = new RuleContext(actor.entity(), actor.entity(), null, null, 0, branchValues);
				if (!hooks.testCondition(branch.getCondition(), branchContext)) {
					continue;
				}
				if (branch.isCancel()) {
					BranchReplacement replacement = new BranchReplacement(active, active.context, branchValues);
					return startPipeline(actor, branch.getMove(), null, true, replacement, inputId);
				}
				ActionStartResult failure = preflightBranch(actor, state, branch.getMove(), branchValues,
						active.definition.getTargetMode());
				if (failure != null) {
					return failure;
				}
				active.pendingMove = branch.getMove();
				active.pendingValues = branchValues;
				active.pendingInputId = inputId;
				state.handle.sync(snapshot(state, active));
				return ActionStartResult.SUCCESS;
			}
			if (buffer > 0 && window.getStart() > tick && window.getStart() <= tick + buffer) {
				future = true;
			}
		}
		if (future) {
			active.buffered = new BufferedIntent(inputId, tick + buffer);
			state.handle.sync(snapshot(state, active));
			return ActionStartResult.SUCCESS;
		}
		state.handle.sync(snapshot(state, active));
		return ActionStartResult.NO_INPUT;
	}

	// 在当前逻辑 tick 处理预输入缓冲
	private void processBuffered(ActorState state, ActorHandle actor, ActiveAction active, int tick) {
		BufferedIntent intent = active.buffered;
		if (intent == null) {
			return;
		}
		for (MoveAction.Branch branch : active.definition.getAction().getBranches()) {
			if (!branch.getInput().equals(intent.inputId)) {
				continue;
			}
			MoveAction.Window window = branch.getWindow();
			if (tick < window.getStart() || tick >= window.getEnd()) {
				continue;
			}
			RuleValues branchValues = dynamicValues(state, actor, active);
			RuleContext branchContext = new RuleContext(actor.entity(), actor.entity(), null, null, 0, branchValues);
			if (!hooks.testCondition(branch.getCondition(), branchContext)) {
				continue;
			}
			active.buffered = null;
			if (branch.isCancel()) {
				BranchReplacement replacement = new BranchReplacement(active, active.context, branchValues);
				startPipeline(actor, branch.getMove(), null, true, replacement, intent.inputId);
				return;
			}
			ActionStartResult failure = preflightBranch(actor, state, branch.getMove(), branchValues,
					active.definition.getTargetMode());
			if (failure == null) {
				active.pendingMove = branch.getMove();
				active.pendingValues = branchValues;
				active.pendingInputId = intent.inputId;
			}
			state.handle.sync(snapshot(state, active));
			return;
		}
		if (tick > intent.expiresAt) {
			active.buffered = null;
			state.handle.sync(snapshot(state, active));
		}
	}

	// 预检普通派生目标是否具备启动条件
	@Nullable
	private ActionStartResult preflightBranch(ActorHandle actor, @Nullable ActorState state, ResourceLocation moveId,
			RuleValues values, @Nullable ResourceLocation modeOverride) {
		ActionStartResult failure = actor.startFailure();
		if (failure != null) {
			return failure;
		}
		MoveDefinition target = hooks.findMove(moveId);
		if (target == null) {
			return ActionStartResult.UNKNOWN_MOVE;
		}
		ResourceLocation attackerId = actor.attackerId();
		if (attackerId == null || !target.getAttacker().getId().equals(attackerId)) {
			return ActionStartResult.WRONG_ATTACKER;
		}
		AttackerDefinition.Kind expected = actor.isPlayer()
				? AttackerDefinition.Kind.WEAPON : AttackerDefinition.Kind.MONSTER;
		if (target.getAttacker().getKind() != expected) {
			return ActionStartResult.WRONG_ATTACKER;
		}
		ActionStartResult requirement = prerequisitesWithMode(target, values, modeOverride);
		if (requirement != null) {
			return requirement;
		}
		if (state != null && state.cooldowns.getOrDefault(moveId, 0) > 0) {
			return ActionStartResult.ON_COOLDOWN;
		}
		return null;
	}

	// 返回当前窗口判定使用的逻辑 tick
	private int windowTick(ActiveAction active) {
		if (active.charge != null && active.waitingRelease) {
			return 0;
		}
		if (active.phase == ActionPhase.HIT_STOP) {
			return Math.max(active.currentTick, 0);
		}
		return Math.min(active.nextTick, active.duration);
	}

	// 防止同一持有者重入启动导致重复付款
	ActionStartResult start(ActorHandle actor, ResourceLocation moveId, @Nullable RuleValues explicitValues) {
		return startPipeline(actor, moveId, explicitValues, false, null, null);
	}

	// 在启动保护下执行动作启动或取消窗替换
	private ActionStartResult startPipeline(ActorHandle actor, ResourceLocation moveId, @Nullable RuleValues explicitValues,
			boolean replace, @Nullable BranchReplacement replacement, @Nullable ResourceLocation startInputId) {
		if (actor == null || moveId == null) {
			return ActionStartResult.INVALID_ACTOR;
		}
		UUID uuid = actor.uuid();
		if (!starting.add(uuid)) {
			return ActionStartResult.ALREADY_ACTING;
		}
		try {
			return startInternal(actor, uuid, moveId, explicitValues, replace, replacement, startInputId);
		} finally {
			starting.remove(uuid);
		}
	}

	// 执行校验, 变体, 预留提交与状态安装
	private ActionStartResult startInternal(ActorHandle actor, UUID uuid, ResourceLocation moveId,
			@Nullable RuleValues explicitValues, boolean replace, @Nullable BranchReplacement replacement,
			@Nullable ResourceLocation startInputId) {
		ActionStartResult startFailure = actor.startFailure();
		if (startFailure != null) {
			return startFailure;
		}
		ActorState state = states.get(uuid);
		ActiveAction existing = state == null ? null : state.action;
		if (existing != null) {
			if (!replace || replacement == null || existing != replacement.oldActive || existing.finished) {
				return ActionStartResult.ALREADY_ACTING;
			}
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
				values = defaultValues(state, actor, 0);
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
		ModifierSnapshot modifiers = ModifierApi.snapshot(hooks.modifiers(actor));
		int cooldown = modifiers.evaluateInt(ActionStats.COOLDOWN, selected.getCooldown(), 0, Integer.MAX_VALUE);
		MoveAction action = selected.getAction();
		MoveAction.Charge charge = action.getCharge();
		int[] chargeThresholds = effectiveChargeThresholds(charge, modifiers);
		MoveAction.Channel channel = action.getChannel();
		Map<ResourceLocation, Double> channelCosts = effectiveChannelCosts(channel, modifiers);
		long instanceId = ++nextInstanceId;
		ActionContext context = new ActionContext(actor.entity(), actor.weapon(), moveId, selected, values, instanceId,
				modifiers, startInputId);
		ActionSnapshot planned = new ActionSnapshot(true, actor.entityId(), uuid, moveId, instanceId,
				0, selected.getAction().getDuration(), 0, ActionPhase.ACTIVE, mode(actor), 0, 0,
				chargeThresholds.length, charge != null, channel != null, null, null, aiming.containsKey(uuid),
				cameraTrack(selected), selected.getCameraStrength(), selected.getCameraTags());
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
		if (replace) {
			if (target == null || target != state || target.action != replacement.oldActive
					|| replacement.oldActive.finished) {
				rollback(prepared);
				return ActionStartResult.ALREADY_ACTING;
			}
			finish(target, replacement.oldActive, ActionInterruptReason.REPLACED);
			hooks.branchTriggered(replacement.oldContext, moveId, replacement.branchValues);
			target = states.get(uuid);
			if (target != null && target.action != null) {
				rollback(prepared);
				return ActionStartResult.ALREADY_ACTING;
			}
		} else if (target != null && target.action != null) {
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
		boolean startHeld = inputHeld(uuid, startInputId);
		ActiveAction active = new ActiveAction(instanceId, moveId, selected, values, actor.weapon(), runtime, context,
				cooldown, modifiers, charge, chargeThresholds, channel, channelCosts, startInputId, startHeld);
		target.action = active;
		if (cooldown > 0 && cooldownTiming == ActionCooldownTiming.START) {
			target.cooldowns.put(moveId, cooldown);
		}
		// 在实体受击前开放首帧窗口，命中采样仍留在世界 tick 末尾
		hooks.updateWindows(actor, selected, 0);
		hooks.actionStart(context);
		if (isCurrent(target, active)) {
			hooks.started(context, planned);
			if (isCurrent(target, active)) {
				actor.sync(planned);
			}
		}
		return ActionStartResult.SUCCESS;
	}

	// 计算经修正后的蓄力等级阈值
	private static int[] effectiveChargeThresholds(@Nullable MoveAction.Charge charge, ModifierSnapshot modifiers) {
		if (charge == null) {
			return new int[0];
		}
		List<Integer> levels = charge.getLevels();
		int[] result = new int[levels.size()];
		int previous = 0;
		for (int index = 0; index < levels.size(); index++) {
			int scaled = modifiers.evaluateInt(ActionStats.CHARGE_TIME, levels.get(index), 1, Integer.MAX_VALUE);
			if (scaled <= previous) {
				if (previous >= Integer.MAX_VALUE - 1) {
					throw new ArithmeticException("Charge thresholds overflow");
				}
				scaled = previous + 1;
			}
			result[index] = scaled;
			previous = scaled;
		}
		return result;
	}

	// 计算经修正后的持续引导消耗
	private static Map<ResourceLocation, Double> effectiveChannelCosts(@Nullable MoveAction.Channel channel,
			ModifierSnapshot modifiers) {
		if (channel == null) {
			return Map.of();
		}
		Map<ResourceLocation, Double> result = new LinkedHashMap<>();
		List<ResourceLocation> ids = new ArrayList<>(channel.getCost().keySet());
		ids.sort(new Comparator<ResourceLocation>() {
			@Override
			public int compare(ResourceLocation left, ResourceLocation right) {
				return left.toString().compareTo(right.toString());
			}
		});
		for (ResourceLocation id : ids) {
			double amount = modifiers.evaluate(ActionStats.CHANNEL_COST, channel.getCost().get(id));
			if (amount > 0.0D) {
				result.put(id, amount);
			}
		}
		return Map.copyOf(result);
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

	// 查询当前动作的修正快照
	ModifierSnapshot modifiers(ActorHandle actor) {
		Objects.requireNonNull(actor, "actor");
		ActorState state = states.get(actor.uuid());
		if (state == null || state.action == null) {
			return ModifierApi.snapshot(List.of());
		}
		return state.action.modifiers;
	}

	// 查询当前运行模式, 无状态时使用武器默认模式
	@Nullable
	ResourceLocation mode(ActorHandle actor) {
		ResourceLocation stored = modes.get(actor.uuid());
		if (stored != null) {
			return stored;
		}
		return hooks.initialMode(actor);
	}

	// 校验招式声明的模式与强化态需求
	@Nullable
	private static ActionStartResult prerequisites(MoveDefinition definition, RuleValues values) {
		return prerequisitesWithMode(definition, values, null);
	}

	// 按待切换模式校验目标的模式与强化态需求
	@Nullable
	private static ActionStartResult prerequisitesWithMode(MoveDefinition definition, RuleValues values,
			@Nullable ResourceLocation modeOverride) {
		ResourceLocation mode = definition.getMode();
		ResourceLocation actualMode = modeOverride == null ? values.getMode() : modeOverride;
		if (mode != null && !mode.equals(actualMode)) {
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

	// 汇总默认资源值, 强化级, 模式与已知动作冷却
	private RuleValues defaultValues(@Nullable ActorState state, ActorHandle actor, int chargeLevel) {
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
		return new RuleValues(mode(actor), chargeLevel, resources, enhancements, cooldowns);
	}

	// 读取活动动作的动态条件值并允许自定义覆盖
	private RuleValues dynamicValues(ActorState state, ActorHandle actor, ActiveAction active) {
		if (valueProvider != null) {
			RuleValues custom = valueProvider.values(actor.entity(), actor.weapon());
			if (custom != null) {
				return custom;
			}
		}
		return defaultValues(state, actor, active.chargeLevel);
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
			if (active.channel != null && active.channelReleased) {
				entries.add(new TickEntry(state, active, -1, EntryKind.FINISH, null));
				continue;
			}
			if (active.hitStopRemaining > 0) {
				active.hitStopRemaining--;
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
			if (active.charge != null && active.waitingRelease) {
				active.advanceCharge();
				state.handle.sync(snapshot(state, active));
				continue;
			}
			int tick = active.nextTick;
			if (tick >= active.duration) {
				entries.add(new TickEntry(state, active, -1, EntryKind.FINISH, null));
				continue;
			}
			if (active.buffered != null) {
				processBuffered(state, state.handle, active, tick);
				if (!isCurrent(state, active)) {
					continue;
				}
			}
			if (active.channel != null && tick % active.channel.getInterval() == 0) {
				if (!payUpkeep(active)) {
					entries.add(new TickEntry(state, active, -1, EntryKind.FINISH,
							ActionInterruptReason.RESOURCE_EXHAUSTED));
					continue;
				}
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
				hooks.updateWindows(entry.state.handle, entry.active.definition, entry.active.nextTick);
				setPhase(entry.state, entry.active, ActionPhase.ACTIVE);
				continue;
			}
			ActiveAction active = entry.active;
			active.currentTick = entry.tick;
			active.nextTick = entry.tick + 1;
			if (active.charge != null && !active.charge.isHold()) {
				active.advanceCharge();
			}
			if (entry.hitStop > 0) {
				active.hitStopRemaining = entry.hitStop;
				setPhase(entry.state, active, ActionPhase.HIT_STOP);
				continue;
			}
			if (active.nextTick >= active.duration) {
				finish(entry.state, active, null);
				continue;
			}
			// 全部命中判定结束后再为下一帧切换窗口
			hooks.updateWindows(entry.state.handle, active.definition, active.nextTick);
			entry.state.handle.sync(snapshot(entry.state, active));
		}
	}

	// 支付一次持续引导消耗, 失败时回滚全部预留
	private boolean payUpkeep(ActiveAction active) {
		if (active.channelCosts.isEmpty()) {
			return true;
		}
		List<Map.Entry<ResourceLocation, Double>> costs = new ArrayList<>(active.channelCosts.entrySet());
		costs.sort(new Comparator<Map.Entry<ResourceLocation, Double>>() {
			@Override
			public int compare(Map.Entry<ResourceLocation, Double> left, Map.Entry<ResourceLocation, Double> right) {
				return left.getKey().toString().compareTo(right.getKey().toString());
			}
		});
		List<ActionCostHandler.Payment> prepared = new ArrayList<>();
		for (Map.Entry<ResourceLocation, Double> entry : costs) {
			ActionCostHandler handler = costHandlers.get(entry.getKey());
			if (handler == null) {
				rollback(prepared);
				return false;
			}
			ActionCostHandler.Payment payment;
			try {
				payment = handler.prepare(active.context, entry.getValue());
			} catch (RuntimeException exception) {
				rollback(prepared);
				throw exception;
			}
			if (payment == null) {
				rollback(prepared);
				return false;
			}
			prepared.add(payment);
		}
		for (ActionCostHandler.Payment payment : prepared) {
			boolean committed = false;
			try {
				committed = payment.commit();
			} catch (RuntimeException exception) {
				rollback(prepared);
				return false;
			}
			if (!committed) {
				rollback(prepared);
				return false;
			}
		}
		return true;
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
		ResourceLocation previousMode = mode(state.handle);
		ResourceLocation targetMode = active.definition.getTargetMode();
		boolean modeSwitched = reason == null && targetMode != null;
		if (modeSwitched) {
			modes.put(uuid, targetMode);
		}
		ActionSnapshot snapshot = inactiveSnapshot(state, active);
		if (reason == null && active.cooldown > 0 && cooldownTiming == ActionCooldownTiming.END) {
			state.cooldowns.put(active.moveId, active.cooldown);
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
		RuleValues finalValues = dynamicValues(state, state.handle, active);
		try {
			try {
				hooks.actionEnd(active.context, finalValues);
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
		if (modeSwitched) {
			hooks.modeChanged(active.context, previousMode, targetMode, finalValues);
		}
		if (reason == null && active.pendingMove != null) {
			startPendingBranch(state.handle, active);
		}
	}

	// 在当前动作正常结束后启动预存的普通派生
	private void startPendingBranch(ActorHandle actor, ActiveAction old) {
		ResourceLocation pending = old.pendingMove;
		if (pending == null) {
			return;
		}
		ActorState current = states.get(actor.uuid());
		if (current != null && current.action != null) {
			return;
		}
		ActionStartResult result = startPipeline(actor, pending, null, false, null, old.pendingInputId);
		if (result == ActionStartResult.SUCCESS) {
			RuleValues values = old.pendingValues == null ? old.values : old.pendingValues;
			hooks.branchTriggered(old.context, pending, values);
		}
	}

	// 打断当前动作并保留已收冷却
	boolean interrupt(ActorHandle actor, ActionInterruptReason reason) {
		Objects.requireNonNull(reason, "reason");
		if (actor == null) {
			return false;
		}
		boolean hadAiming = false;
		if (reason == ActionInterruptReason.HUNTING_DEACTIVATED) {
			heldInputs.remove(actor.uuid());
			hadAiming = aiming.remove(actor.uuid()) != null;
		}
		ActorState state = states.get(actor.uuid());
		if (state == null) {
			if (hadAiming) {
				actor.sync(snapshot(actor));
			}
			return false;
		}
		state.handle = actor;
		ActiveAction active = state.action;
		if (active == null) {
			if (hadAiming) {
				actor.sync(snapshot(actor));
			}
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
		boolean hadAiming = aiming.remove(actor.uuid()) != null;
		boolean hadMode = modes.remove(actor.uuid()) != null;
		heldInputs.remove(actor.uuid());
		ActorState state = states.get(actor.uuid());
		if (state == null) {
			if (hadAiming || hadMode) {
				actor.sync(snapshot(actor));
			}
			return hadMode || hadAiming;
		}
		state.handle = actor;
		ActiveAction active = state.action;
		states.remove(actor.uuid(), state);
		if (active != null) {
			finish(state, active, reason);
		} else if (hadAiming || hadMode) {
			actor.sync(snapshot(actor));
		}
		return true;
	}

	// 按稳定顺序清理全部状态
	void clearAll(ActionInterruptReason reason) {
		Objects.requireNonNull(reason, "reason");
		List<ActorHandle> aimHandles = new ArrayList<>(aiming.values());
		List<ActorState> ordered = sortedStates();
		for (ActorState state : ordered) {
			if (states.get(state.handle.uuid()) == state) {
				clear(state.handle, reason);
			}
		}
		states.clear();
		modes.clear();
		heldInputs.clear();
		aiming.clear();
		for (ActorHandle handle : aimHandles) {
			handle.sync(ActionSnapshot.idle(handle.entityId(), handle.uuid()));
		}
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
			return new ActionSnapshot(false, actor.entityId(), actor.uuid(), null, 0L, 0, 0, 0,
					ActionPhase.IDLE, mode(actor), 0, 0, 0, false, false, null, null, aiming.containsKey(actor.uuid()));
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
		ResourceLocation buffered = active.buffered == null ? null : active.buffered.inputId;
		return new ActionSnapshot(true, state.handle.entityId(), state.handle.uuid(), active.moveId,
				active.instanceId, tick, active.duration, active.hitStopRemaining, active.phase,
				mode(state.handle), active.chargeLevel, active.chargeTicks, active.chargeThresholds.length,
				active.charging(), active.channeling(), buffered, active.pendingMove,
				aiming.containsKey(state.handle.uuid()), cameraTrack(active.definition),
				active.definition.getCameraStrength(), active.definition.getCameraTags());
	}

	// 读取招式表现层声明的相机轨道 id
	@Nullable
	private static ResourceLocation cameraTrack(MoveDefinition definition) {
		return definition.getPresentation().get("camera");
	}

	// 生成动作结束后的空闲快照
	private ActionSnapshot inactiveSnapshot(ActorState state, ActiveAction active) {
		int tick = Math.min(active.nextTick, active.duration);
		return new ActionSnapshot(false, state.handle.entityId(), state.handle.uuid(), active.moveId,
				active.instanceId, tick, active.duration, 0, ActionPhase.IDLE, mode(state.handle),
				active.chargeLevel, active.chargeTicks, active.chargeThresholds.length, false, false, null, null,
				aiming.containsKey(state.handle.uuid()));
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