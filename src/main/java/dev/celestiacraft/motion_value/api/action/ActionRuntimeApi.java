package dev.celestiacraft.motion_value.api.action;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.attack.AttackSegmentRuntime;
import dev.celestiacraft.motion_value.api.attack.DeflectionControl;
import dev.celestiacraft.motion_value.api.enhancement.WeaponEnhancementApi;
import dev.celestiacraft.motion_value.api.enhancement.WeaponEnhancementRegistry;
import dev.celestiacraft.motion_value.api.event.CombatStage;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeApi;
import dev.celestiacraft.motion_value.api.move.MoveAction;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.move.MoveRegistry;
import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.modifier.ModifierSnapshot;
import dev.celestiacraft.motion_value.api.resource.WeaponResourceApi;
import dev.celestiacraft.motion_value.api.resource.WeaponResourceDefinition;
import dev.celestiacraft.motion_value.api.resource.WeaponResourceRegistry;
import dev.celestiacraft.motion_value.api.rule.Condition;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import dev.celestiacraft.motion_value.api.skill.SkillApi;
import dev.celestiacraft.motion_value.common.attack.AttackDispatcher;
import dev.celestiacraft.motion_value.common.event.ActionEndedEvent;
import dev.celestiacraft.motion_value.common.event.ActionInterruptedEvent;
import dev.celestiacraft.motion_value.common.event.ActionPhaseChangedEvent;
import dev.celestiacraft.motion_value.common.event.ActionStartEvent;
import dev.celestiacraft.motion_value.common.event.ActionStartedEvent;
import dev.celestiacraft.motion_value.common.network.ActionNetwork;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public class ActionRuntimeApi {
	public static final ResourceLocation ATTACK_INPUT = MotionValue.loadResource("attack");
	public static final ResourceLocation SECONDARY_INPUT = MotionValue.loadResource("secondary");
	public static final ResourceLocation SPECIAL_INPUT = MotionValue.loadResource("special");
	public static final ResourceLocation ROLL_INPUT = MotionValue.loadResource("roll");
	public static final ResourceLocation SHOOT_INPUT = MotionValue.loadResource("shoot");
	public static final ResourceLocation AIM_INPUT = MotionValue.loadResource("aim");
	public static final ResourceLocation RELOAD_INPUT = MotionValue.loadResource("reload");
	public static final ResourceLocation COMBO_INPUT = MotionValue.loadResource("combo");
	private static final ActionCore CORE = new ActionCore(new ProductionHooks());

	private ActionRuntimeApi() {
	}

	// 注册服务端消耗处理器, 未注册的正消耗会拒绝启动
	public static void registerCostHandler(ResourceLocation id, ActionCostHandler handler) {
		CORE.registerCostHandler(id, handler);
	}

	// 设置变体与条件求值使用的数值来源
	public static void setValueProvider(ActionValueProvider provider) {
		CORE.setValueProvider(provider);
	}

	// 选择冷却在动作开始时还是完成时开始计时
	public static void setCooldownTiming(ActionCooldownTiming timing) {
		CORE.setCooldownTiming(timing);
	}

	// 注册攻击者某个输入意图对应的招式
	public static void registerInput(ResourceLocation attackerId, ResourceLocation inputId, ResourceLocation moveId) {
		CORE.registerInput(attackerId, inputId, moveId);
	}

	// 将默认攻击输入绑定到指定攻击者的招式
	public static void registerAttackInput(ResourceLocation attackerId, ResourceLocation moveId) {
		registerInput(attackerId, ATTACK_INPUT, moveId);
	}

	// 查询输入意图当前解析出的招式
	@Nullable
	public static ResourceLocation getInputMove(ResourceLocation attackerId, ResourceLocation inputId) {
		return CORE.inputMove(attackerId, inputId);
	}

	// 服务端启动指定动作, 玩家需处于狩猎模式
	public static ActionStartResult start(LivingEntity actor, ResourceLocation moveId) {
		return start(actor, moveId, null);
	}

	// 以显式数值快照启动动作
	public static ActionStartResult start(LivingEntity actor, ResourceLocation moveId, @Nullable RuleValues values) {
		Objects.requireNonNull(actor, "actor");
		Objects.requireNonNull(moveId, "moveId");
		return CORE.start(new LivingActor(actor), moveId, values);
	}

	// 启动怪物动作, 不经过玩家狩猎模式
	public static ActionStartResult startMonster(LivingEntity actor, ResourceLocation moveId) {
		return startMonster(actor, moveId, null);
	}

	// 以显式数值快照启动怪物动作
	public static ActionStartResult startMonster(LivingEntity actor, ResourceLocation moveId, @Nullable RuleValues values) {
		Objects.requireNonNull(actor, "actor");
		Objects.requireNonNull(moveId, "moveId");
		if (actor instanceof Player) {
			return ActionStartResult.WRONG_ATTACKER;
		}
		return CORE.start(new LivingActor(actor), moveId, values);
	}

	// 处理客户端攻击意图, 招式只由服务端映射决定
	public static ActionStartResult handleAttackRequest(ServerPlayer player) {
		Objects.requireNonNull(player, "player");
		return input(player, ATTACK_INPUT, true);
	}

	// 处理服务端输入意图, 松开只释放蓄力或引导
	public static ActionStartResult input(ServerPlayer player, ResourceLocation inputId, boolean pressed) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(inputId, "inputId");
		if (pressed && DeflectionControl.locked(player)) {
			return ActionStartResult.ALREADY_ACTING;
		}
		return CORE.input(new LivingActor(player), inputId, pressed);
	}

	// 按服务端世界 tick 推进该世界的动作
	public static void tick(ServerLevel level) {
		Objects.requireNonNull(level, "level");
		CORE.tick(level.dimension());
	}

	// 打断动作但保留已开始计算的冷却
	public static boolean interrupt(LivingEntity actor, ActionInterruptReason reason) {
		Objects.requireNonNull(actor, "actor");
		Objects.requireNonNull(reason, "reason");
		return CORE.interrupt(new LivingActor(actor), reason);
	}

	// 取消当前动作并保留冷却
	public static boolean cancel(LivingEntity actor) {
		return interrupt(actor, ActionInterruptReason.CANCELLED);
	}

	// 清理持有者全部动作与冷却状态
	public static boolean clear(LivingEntity actor) {
		return clear(actor, ActionInterruptReason.CLEARED);
	}

	// 以指定原因清理持有者全部动作与冷却状态
	public static boolean clear(LivingEntity actor, ActionInterruptReason reason) {
		Objects.requireNonNull(actor, "actor");
		Objects.requireNonNull(reason, "reason");
		return CORE.clear(new LivingActor(actor), reason);
	}

	// 清理全部持有者状态, 用于停服
	public static void clearAll(ActionInterruptReason reason) {
		CORE.clearAll(reason);
	}

	// 读取服务端权威动作快照
	public static ActionSnapshot getSnapshot(LivingEntity actor) {
		Objects.requireNonNull(actor, "actor");
		return CORE.snapshot(new LivingActor(actor));
	}

	// 读取当前动作 id
	@Nullable
	public static ResourceLocation getCurrentMove(LivingEntity actor) {
		Objects.requireNonNull(actor, "actor");
		return CORE.currentMoveId(new LivingActor(actor));
	}

	// 查询持有者是否有活动动作
	public static boolean isActing(LivingEntity actor) {
		Objects.requireNonNull(actor, "actor");
		return CORE.isActing(new LivingActor(actor));
	}

	// 查询指定招式剩余冷却 tick
	public static int getCooldownRemaining(LivingEntity actor, ResourceLocation moveId) {
		Objects.requireNonNull(actor, "actor");
		Objects.requireNonNull(moveId, "moveId");
		return CORE.cooldownRemaining(new LivingActor(actor), moveId);
	}

	// 返回当前动作声明的窗口列表
	public static List<MoveAction.Window> getWindows(LivingEntity actor) {
		Objects.requireNonNull(actor, "actor");
		return CORE.windows(new LivingActor(actor));
	}

	// 返回当前实体生效的统一窗口视图
	public static List<ActionWindows.ActiveWindow> getActiveWindows(LivingEntity actor) {
		Objects.requireNonNull(actor, "actor");
		return ActionWindows.active(actor);
	}

	// 查询当前实体是否存在生效窗口
	public static boolean hasActiveWindows(LivingEntity actor) {
		Objects.requireNonNull(actor, "actor");
		return ActionWindows.hasActive(actor);
	}

	// 返回最近已处理的动作 tick, 未行动时为 -1
	public static int getActionTick(LivingEntity actor) {
		Objects.requireNonNull(actor, "actor");
		return CORE.currentTick(new LivingActor(actor));
	}

	// 返回当前动作阶段
	public static ActionPhase getPhase(LivingEntity actor) {
		Objects.requireNonNull(actor, "actor");
		return CORE.phase(new LivingActor(actor));
	}

	// 返回当前模式, 未设置时使用攻击者默认模式
	@Nullable
	public static ResourceLocation getMode(LivingEntity actor) {
		Objects.requireNonNull(actor, "actor");
		return CORE.mode(new LivingActor(actor));
	}

	// 返回当前动作启动时固化的修正快照
	public static ModifierSnapshot getModifiers(LivingEntity actor) {
		Objects.requireNonNull(actor, "actor");
		return CORE.modifiers(new LivingActor(actor));
	}

	// 查询玩家或怪物当前是否按住瞄准
	public static boolean isAiming(LivingEntity actor) {
		Objects.requireNonNull(actor, "actor");
		return CORE.isAiming(new LivingActor(actor));
	}

	// 反应条件读取防守方启动时的数值
	public static RuleValues getActionValues(LivingEntity actor) {
		return CORE.actionValues(actor.getUUID());
	}

	private static class LivingActor implements ActionCore.ActorHandle {
		private final LivingEntity actor;

		// 包装服务端实体作为动作持有者
		private LivingActor(LivingEntity actor) {
			this.actor = actor;
		}

		@Override
		public UUID uuid() {
			return actor.getUUID();
		}

		@Override
		public int entityId() {
			return actor.getId();
		}

		@Override
		public boolean isPlayer() {
			return actor instanceof ServerPlayer;
		}

		@Override
		public LivingEntity entity() {
			return actor;
		}

		@Override
		public ItemStack weapon() {
			if (actor instanceof ServerPlayer player) {
				if (!HuntingModeApi.isActive(player)) {
					return ItemStack.EMPTY;
				}
				ItemStack stack = HuntingModeApi.getWeapon(player);
				return stack == null ? ItemStack.EMPTY : stack;
			}
			return ItemStack.EMPTY;
		}

		@Override
		@Nullable
		public ResourceLocation attackerId() {
			if (actor instanceof ServerPlayer) {
				ItemStack stack = weapon();
				if (stack.isEmpty()) {
					return null;
				}
				return ForgeRegistries.ITEMS.getKey(stack.getItem());
			}
			return ForgeRegistries.ENTITY_TYPES.getKey(actor.getType());
		}

		@Override
		@Nullable
		public ActionStartResult startFailure() {
			if (!actor.isAlive() || actor.isRemoved()) {
				return ActionStartResult.INVALID_ACTOR;
			}
			if (!(actor.level() instanceof ServerLevel level) || !level.getServer().isSameThread()) {
				return ActionStartResult.INVALID_ACTOR;
			}
			if (actor instanceof ServerPlayer player) {
				if (!HuntingModeApi.isActive(player)) {
					return ActionStartResult.HUNTING_INACTIVE;
				}
				ItemStack stack = HuntingModeApi.getWeapon(player);
				if (stack == null || stack.isEmpty() || !HuntingModeApi.isCurrentWeapon(player, stack)) {
					return ActionStartResult.INVALID_WEAPON;
				}
				if (ForgeRegistries.ITEMS.getKey(stack.getItem()) == null) {
					return ActionStartResult.INVALID_WEAPON;
				}
				return null;
			}
			if (ForgeRegistries.ENTITY_TYPES.getKey(actor.getType()) == null) {
				return ActionStartResult.INVALID_ACTOR;
			}
			return null;
		}

		@Override
		@Nullable
		public ActionInterruptReason invalidationReason(@Nullable ItemStack weapon) {
			if (!actor.isAlive()) {
				return ActionInterruptReason.DEAD;
			}
			if (actor.isRemoved()) {
				return ActionInterruptReason.REMOVED;
			}
			if (!(actor.level() instanceof ServerLevel level)) {
				return ActionInterruptReason.REMOVED;
			}
			if (level.getEntity(actor.getId()) != actor) {
				return ActionInterruptReason.REMOVED;
			}
			if (actor instanceof ServerPlayer player) {
				if (!HuntingModeApi.isActive(player)) {
					return ActionInterruptReason.HUNTING_DEACTIVATED;
				}
				if (weapon == null || weapon.isEmpty() || !HuntingModeApi.isCurrentWeapon(player, weapon)) {
					return ActionInterruptReason.INVALID_WEAPON;
				}
			}
			return null;
		}

		@Override
		public Object levelKey() {
			return actor.level().dimension();
		}

		@Override
		public void sync(ActionSnapshot snapshot) {
			if (actor instanceof ServerPlayer player && player.hasDisconnected()) {
				return;
			}
			if (actor.level() instanceof ServerLevel) {
				ActionNetwork.snapshot(actor, snapshot);
			}
		}
	}

	private static class ProductionHooks implements ActionCore.Hooks {
		@Override
		@Nullable
		public MoveDefinition findMove(ResourceLocation id) {
			return MoveRegistry.INSTANCE.snapshot().move(id).orElse(null);
		}

		@Override
		public MoveDefinition selectVariant(MoveDefinition move, RuleContext context) {
			return move.select(context);
		}

		@Override
		public void updateWindows(ActionCore.ActorHandle actor, MoveDefinition move, int tick) {
			LivingEntity entity = actor.entity();
			if (entity != null) {
				ActionWindows.update(entity, move, tick);
			}
		}

		@Override
		public void clearWindows(ActionCore.ActorHandle actor) {
			LivingEntity entity = actor.entity();
			if (entity != null) {
				ActionWindows.clear(entity);
			}
		}

		@Override
		public int tickAttack(ActionCore.ActorHandle actor, MoveDefinition move,
				AttackSegmentRuntime runtime, int tick, RuleValues values) {
			LivingEntity entity = actor.entity();
			if (entity == null) {
				return 0;
			}
			return AttackDispatcher.tick(entity, move, runtime, tick, values);
		}

		@Override
		public void endAttack(AttackSegmentRuntime runtime) {
			AttackDispatcher.end(runtime);
		}

		@Override
		public boolean preStart(ActionContext context, ActionSnapshot snapshot) {
			return !MinecraftForge.EVENT_BUS.post(new ActionStartEvent(context, snapshot));
		}

		@Override
		public void started(ActionContext context, ActionSnapshot snapshot) {
			MinecraftForge.EVENT_BUS.post(new ActionStartedEvent(context, snapshot));
		}

		@Override
		public void phaseChanged(ActionContext context, ActionPhase previous, ActionPhase phase, ActionSnapshot snapshot) {
			MinecraftForge.EVENT_BUS.post(new ActionPhaseChangedEvent(context, snapshot, previous, phase));
		}

		@Override
		public void ended(ActionContext context, ActionSnapshot snapshot) {
			MinecraftForge.EVENT_BUS.post(new ActionEndedEvent(context, snapshot));
		}

		@Override
		public void interrupted(ActionContext context, ActionInterruptReason reason, ActionSnapshot snapshot) {
			MinecraftForge.EVENT_BUS.post(new ActionInterruptedEvent(context, snapshot, reason));
		}

		@Override
		public Map<ResourceLocation, Double> resourceValues(ActionCore.ActorHandle actor) {
			LivingEntity entity = actor.entity();
			ItemStack weapon = actor.weapon();
			if (!(entity instanceof Player player) || weapon.isEmpty()) {
				return Map.of();
			}
			Map<ResourceLocation, Double> values = new LinkedHashMap<>();
			for (ResourceLocation id : WeaponResourceApi.getResourceIds(player, weapon)) {
				WeaponResourceDefinition definition = WeaponResourceRegistry.getDefinition(id);
				if (definition == null || definition.getMeter() == null) {
					continue;
				}
				values.put(id, (double) WeaponResourceApi.meter(player, weapon, id).get());
			}
			return values;
		}

		@Override
		public Map<ResourceLocation, Integer> enhancementValues(ActionCore.ActorHandle actor) {
			LivingEntity entity = actor.entity();
			ItemStack weapon = actor.weapon();
			if (!(entity instanceof Player player) || weapon.isEmpty()) {
				return Map.of();
			}
			Map<ResourceLocation, Integer> values = new LinkedHashMap<>();
			for (ResourceLocation id : WeaponEnhancementRegistry.getBoundEnhancements(weapon.getItem())) {
				int level = WeaponEnhancementApi.getLevel(player, weapon, id);
				values.put(id, level);
			}
			return values;
		}

		@Override
		public List<ResourceLocation> knownMoves(ActionCore.ActorHandle actor) {
			ResourceLocation attackerId = actor.attackerId();
			if (attackerId == null) {
				return List.of();
			}
			List<ResourceLocation> ids = new ArrayList<>();
			for (MoveDefinition move : MoveRegistry.INSTANCE.snapshot().movesFor(attackerId)) {
				ids.add(move.getId());
			}
			return ids;
		}

		@Override
		@Nullable
		public ResourceLocation initialMode(ActionCore.ActorHandle actor) {
			ResourceLocation attackerId = actor.attackerId();
			if (attackerId == null) {
				return null;
			}
			return MoveRegistry.INSTANCE.snapshot().attacker(attackerId).map((owner) -> {
				return owner.getDefaultMode();
			}).orElse(null);
		}

		@Override
		public List<ModifierEntry> modifiers(ActionCore.ActorHandle actor) {
			LivingEntity entity = actor.entity();
			ItemStack weapon = actor.weapon();
			if (!(entity instanceof ServerPlayer player) || weapon.isEmpty()) {
				return List.of();
			}
			List<ModifierEntry> entries = new ArrayList<>();
			entries.addAll(WeaponEnhancementApi.entries(player));
			entries.addAll(SkillApi.entries(player));
			return entries;
		}

		@Override
		public boolean testCondition(Condition condition, RuleContext context) {
			return condition.test(context);
		}

		@Override
		public void actionStart(ActionContext context) {
			fireTrigger(context, CombatStage.ACTION_START);
			if (ROLL_INPUT.equals(context.getInputId())) {
				fireTrigger(context, CombatStage.ROLL_START);
			}
		}

		@Override
		public void actionEnd(ActionContext context) {
			actionEnd(context, context.getValues());
		}

		@Override
		public void actionEnd(ActionContext context, RuleValues values) {
			fireTrigger(context, CombatStage.ACTION_END, values);
			if (ROLL_INPUT.equals(context.getInputId())) {
				fireTrigger(context, CombatStage.ROLL_END, values);
			}
		}

		@Override
		public void branchTriggered(ActionContext context, ResourceLocation targetMove, RuleValues values) {
			fireTrigger(context, CombatStage.BRANCH, values);
		}

		@Override
		public void modeChanged(ActionContext context, @Nullable ResourceLocation previous,
				ResourceLocation target, RuleValues values) {
			fireTrigger(context, CombatStage.MODE_SWITCH, values);
		}

		// 触发所选招式在指定动作阶段注册的规则
		private void fireTrigger(ActionContext context, CombatStage stage) {
			fireTrigger(context, stage, context.getValues());
		}

		// 使用指定数值触发所选招式的规则
		private void fireTrigger(ActionContext context, CombatStage stage, RuleValues values) {
			LivingEntity actor = context.getActor();
			if (actor == null) {
				return;
			}
			RuleContext rules = new RuleContext(actor, actor, null, null, 0, values);
			context.getDefinition().getTriggers().fire(stage.getId(), rules);
		}
	}
}