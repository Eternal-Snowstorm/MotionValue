package dev.celestiacraft.motion_value.api.action;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.celestiacraft.motion_value.api.attack.AttackSegmentRuntime;
import dev.celestiacraft.motion_value.api.move.MoveAction;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.move.MoveRegistry;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import dev.celestiacraft.motion_value.common.event.ActionStartEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class ActionTest {
	private static final ResourceLocation WEAPON = id("blade");
	private static final ResourceLocation MONSTER = id("beast");
	private static final ResourceLocation BASIC = id("basic");
	private static final ResourceLocation COSTLY = id("costly");
	private static final ResourceLocation SINGLE = id("single");
	private static final ResourceLocation ONE = id("one_tick");
	private static final ResourceLocation VARIANT = id("variant");
	private static final ResourceLocation REQUIRED = id("required");
	private static final ResourceLocation MONSTER_MOVE = id("bite");
	private static final ResourceLocation WINDOW_MOVE = id("window");
	private static final ResourceLocation ENERGY = id("energy");
	private static final ResourceLocation RAGE = id("rage");
	private static final ResourceLocation CHARGED = id("charged");
	private static final ResourceLocation SWORD = id("sword");
	private static ItemStack weapon;
	private static int checks;

	public static void main(String[] args) throws Exception {
		weapon = null;
		registerMoves();
		testLifecycleAndHitStop();
		testFinalTickHitStop();
		testCosts();
		testVariantAndValidation();
		testCooldownAndClear();
		testOrderAndLevel();
		testThreePhaseOrder();
		testReentrantHitStopsOldAndStartsNew();
		testReentrantStartDoesNotDoubleCharge();
		testInterruptEventsAndCleanup();
		testPreconditionsAndDefaultValues();
		testTriggerReentrancy();
		testWindowAndInput();
		System.out.println("Action checks passed: " + checks);
	}

	// 注册测试用攻击者与招式定义
	private static void registerMoves() {
		MoveRegistry.INSTANCE.registerAttacker(WEAPON, json("""
				{"kind":"weapon","attack":100,"modes":["test_action:sword"],"enhancements":["test_action:charged"]}
				"""));
		MoveRegistry.INSTANCE.registerAttacker(MONSTER, json("""
				{"kind":"monster","attack":10}
				"""));
		MoveRegistry.INSTANCE.registerMove(BASIC, move(WEAPON, 4, 10, "{}"));
		MoveRegistry.INSTANCE.registerMove(COSTLY, move(WEAPON, 2, 5,
				"{\"test_action:energy\":2,\"test_action:rage\":3}"));
		MoveRegistry.INSTANCE.registerMove(SINGLE, move(WEAPON, 1, 0,
				"{\"test_action:energy\":2}"));
		MoveRegistry.INSTANCE.registerMove(ONE, move(WEAPON, 1, 0, "{}"));
		MoveRegistry.INSTANCE.registerMove(REQUIRED, json("""
				{"attacker":"test_action:blade","type":"test_action:slash","mode":"test_action:sword",
				"enhancements":["test_action:charged"],"costs":{},"cooldown":0,"action":{"duration":1}}
				"""));
		MoveRegistry.INSTANCE.registerMove(MONSTER_MOVE, move(MONSTER, 2, 0, "{}"));
		MoveRegistry.INSTANCE.registerMove(WINDOW_MOVE, json("""
				{"attacker":"test_action:blade","type":"test_action:slash","costs":{},"cooldown":0,
				"action":{"duration":4,"windows":[{"start":1,"end":3}]}}
				"""));
		String variantMove = """
				{"attacker":"test_action:blade","type":"test_action:slash","costs":{"test_action:energy":1},
				"cooldown":5,"action":{"duration":4},
				"variants":[{"when":{"type":"chance","value":1},
				"override":{"costs":{"test_action:energy":7},"cooldown":2,"action":{"duration":2}}}]}
				""";
		MoveRegistry.INSTANCE.registerMove(VARIANT, json(variantMove));
		List<String> errors = new ArrayList<>();
		MoveRegistry.INSTANCE.reload(Map.of(), Map.of(), errors::add);
		check(errors.isEmpty(), "move reload: " + errors);
	}

	// 构造最小招式 JSON
	private static JsonObject move(ResourceLocation attacker, int duration, int cooldown, String costs) {
		return json("{\"attacker\":\"" + attacker + "\",\"type\":\"test_action:slash\",\"cooldown\":"
				+ cooldown + ",\"costs\":" + costs + ",\"action\":{\"duration\":" + duration + "}}");
	}

	// 验证完整生命周期与命中停顿不重复采样
	private static void testLifecycleAndHitStop() {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		FakeActor actor = new FakeActor(new UUID(1L, 0L), 10, true, weapon, WEAPON, "level");
		ActionStartResult result = core.start(actor, BASIC, null);
		check(result == ActionStartResult.SUCCESS, "start success");
		ActionSnapshot started = core.snapshot(actor);
		check(started.isActive() && started.getTick() == 0 && started.getDuration() == 4
				&& started.getPhase() == ActionPhase.ACTIVE, "start snapshot");
		check(core.cooldownRemaining(actor, BASIC) == 10, "cooldown on start");
		check(hooks.events.equals(List.of("pre", "started")), "start events: " + hooks.events);
		check(hooks.lastWindowTick == 0 && hooks.tickAttackCount == 0, "frame zero visible before entity attacks");
		check(hooks.triggers.equals(List.of("start:test_action:basic")), "start trigger once");
		core.tick("level");
		core.tick("level");
		check(hooks.dispatchedTicks.equals(List.of(0, 1)), "first ticks");
		check(hooks.lastWindowTick == 2, "next frame visible before next world tick");
		check(core.currentTick(actor) == 1 && core.phase(actor) == ActionPhase.ACTIVE, "active after tick 1");
		hooks.hitStopReturn = 2;
		core.tick("level");
		check(hooks.dispatchedTicks.equals(List.of(0, 1, 2)), "tick 2 dispatch");
		check(core.phase(actor) == ActionPhase.HIT_STOP, "hit stop phase");
		check(core.snapshot(actor).getHitStopRemaining() == 2, "hit stop remaining");
		int attackCalls = hooks.tickAttackCount;
		int windowCalls = hooks.updateWindowsCount;
		core.tick("level");
		check(hooks.lastWindowTick == 2 && hooks.updateWindowsCount == windowCalls, "stop does not reopen a window");
		core.tick("level");
		check(hooks.tickAttackCount == attackCalls, "hit stop skipped attack sampling");
		check(hooks.updateWindowsCount == windowCalls + 1, "resume advances windows once");
		check(hooks.clearWindowsCount == 0, "hit stop did not clear windows");
		check(hooks.lastWindowTick == 3, "next window available immediately after hit stop");
		check(core.phase(actor) == ActionPhase.ACTIVE && core.currentTick(actor) == 2, "resumed after stop");
		core.tick("level");
		check(hooks.dispatchedTicks.equals(List.of(0, 1, 2, 3)), "remaining ticks: " + hooks.dispatchedTicks);
		check(hooks.endedCount == 1 && hooks.interruptedCount == 0, "normal end once");
		check(hooks.clearWindowsCount == 1 && hooks.endAttackCount == 1, "end cleanup once");
		check(hooks.endRuntimes.size() == 1 && hooks.endRuntimes.get(0) == hooks.runtimes.get(0),
				"end same runtime");
		check(hooks.runtimes.size() == 4 && hooks.runtimes.get(0) == hooks.runtimes.get(3),
				"fixed action runtime");
		check(!core.isActing(actor) && !core.snapshot(actor).isActive(), "idle after end");
		check(hooks.events.contains("phase:ACTIVE>HIT_STOP") && hooks.events.contains("phase:HIT_STOP>ACTIVE"),
				"phase events: " + hooks.events);
		check(hooks.events.get(hooks.events.size() - 1).equals("ended"), "ended last");
		check(hooks.triggers.equals(List.of("start:test_action:basic", "end:test_action:basic")),
				"complete trigger once: " + hooks.triggers);
		check(hooks.windowDuringAttackOk, "window active during every attack");
		check(core.start(actor, BASIC, null) == ActionStartResult.ON_COOLDOWN, "cooldown blocks restart");
		for (int index = 0; index < 4; index++) {
			core.tick("level");
		}
		check(core.cooldownRemaining(actor, BASIC) == 0, "cooldown expires");
		check(core.start(actor, BASIC, null) == ActionStartResult.SUCCESS, "restart after cooldown");
	}

	// 验证最后一 tick 命中停顿后再正常结束
	private static void testFinalTickHitStop() {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		FakeActor actor = new FakeActor(new UUID(2L, 0L), 11, true, weapon, WEAPON, "level");
		hooks.hitStopReturn = 3;
		check(core.start(actor, ONE, null) == ActionStartResult.SUCCESS, "start one tick move");
		core.tick("level");
		check(hooks.tickAttackCount == 1 && hooks.endedCount == 0, "final tick starts stop");
		check(core.snapshot(actor).getHitStopRemaining() == 3, "final stop count");
		core.tick("level");
		core.tick("level");
		check(hooks.tickAttackCount == 1 && hooks.endedCount == 0, "still stopped");
		check(!hooks.activeWindows.isEmpty(), "final hit stop keeps window");
		core.tick("level");
		check(hooks.tickAttackCount == 1 && hooks.endedCount == 1 && hooks.clearWindowsCount == 1
				&& hooks.endAttackCount == 1, "end after final stop");
		check(!core.isActing(actor), "idle after final stop");
		check(hooks.windowDuringAttackOk, "final frame defense window active");
	}

	// 验证多资源消耗预留提交回滚与取消不收费
	private static void testCosts() {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		Ledger ledger = new Ledger();
		core.registerCostHandler(ENERGY, new CostHandler(ENERGY, ledger));
		core.registerCostHandler(RAGE, new CostHandler(RAGE, ledger));
		FakeActor actor = new FakeActor(new UUID(3L, 0L), 12, true, weapon, WEAPON, "level");
		ledger.balances.put(ENERGY, 10.0D);
		ledger.balances.put(RAGE, 10.0D);
		check(core.start(actor, COSTLY, null) == ActionStartResult.SUCCESS, "paid start");
		check(ledger.balance(ENERGY) == 8.0D && ledger.balance(RAGE) == 7.0D, "charged once");
		check(ledger.commits.get(ENERGY) == 1 && ledger.commits.get(RAGE) == 1, "committed counts");
		check(core.interrupt(actor, ActionInterruptReason.CANCELLED), "interrupt active");
		check(ledger.balance(ENERGY) == 8.0D && ledger.balance(RAGE) == 7.0D, "cancel no refund");
		check(core.start(actor, COSTLY, null) == ActionStartResult.ON_COOLDOWN, "no repeat charge on cooldown");
		check(ledger.balance(ENERGY) == 8.0D && ledger.balance(RAGE) == 7.0D, "balance unchanged on reject");
		check(hooks.interruptedCount == 1, "interrupt event once");
		check(hooks.triggers.equals(List.of("start:test_action:costly", "end:test_action:costly")),
				"costly start and interrupt triggers once: " + hooks.triggers);

		FakeHooks denyHooks = new FakeHooks();
		ActionCore denyCore = new ActionCore(denyHooks);
		Ledger denyLedger = new Ledger();
		denyCore.registerCostHandler(ENERGY, new CostHandler(ENERGY, denyLedger));
		denyCore.registerCostHandler(RAGE, new CostHandler(RAGE, denyLedger));
		denyLedger.balances.put(ENERGY, 2.0D);
		denyLedger.balances.put(RAGE, 2.0D);
		FakeActor denyActor = new FakeActor(new UUID(4L, 0L), 13, true, weapon, WEAPON, "level");
		check(denyCore.start(denyActor, COSTLY, null) == ActionStartResult.COST_UNAVAILABLE, "second resource missing");
		check(denyLedger.balance(ENERGY) == 2.0D && denyLedger.balance(RAGE) == 2.0D, "no partial deduction");
		check(denyLedger.rollbacks.getOrDefault(ENERGY, 0) == 1, "first reservation rolled back");
		check(denyHooks.events.isEmpty(), "no events on unaffordable");

		denyLedger.balances.put(RAGE, 10.0D);
		denyHooks.onPreStart = () -> {
			denyActor.startFailure = ActionStartResult.HUNTING_INACTIVE;
		};
		check(denyCore.start(denyActor, COSTLY, null) == ActionStartResult.HUNTING_INACTIVE,
				"deactivation during start cancels reservations");
		check(denyLedger.commits.isEmpty() && !denyCore.isActing(denyActor), "no payment after deactivation");
		check(denyLedger.rollbacks.get(ENERGY) == 2 && denyLedger.rollbacks.get(RAGE) == 1,
				"all reservations returned on deactivation");

		FakeHooks missingHooks = new FakeHooks();
		ActionCore missingCore = new ActionCore(missingHooks);
		Ledger missingLedger = new Ledger();
		missingCore.registerCostHandler(ENERGY, new CostHandler(ENERGY, missingLedger));
		missingLedger.balances.put(ENERGY, 10.0D);
		FakeActor missingActor = new FakeActor(new UUID(5L, 0L), 14, true, weapon, WEAPON, "level");
		check(missingCore.start(missingActor, COSTLY, null) == ActionStartResult.COST_UNAVAILABLE,
				"missing handler rejected");
		check(missingLedger.balance(ENERGY) == 10.0D, "missing handler no deduction");

		FakeHooks cancelHooks = new FakeHooks();
		cancelHooks.cancelStart = true;
		ActionCore cancelCore = new ActionCore(cancelHooks);
		Ledger cancelLedger = new Ledger();
		cancelCore.registerCostHandler(ENERGY, new CostHandler(ENERGY, cancelLedger));
		cancelCore.registerCostHandler(RAGE, new CostHandler(RAGE, cancelLedger));
		cancelLedger.balances.put(ENERGY, 10.0D);
		cancelLedger.balances.put(RAGE, 10.0D);
		FakeActor cancelActor = new FakeActor(new UUID(6L, 0L), 15, true, weapon, WEAPON, "level");
		check(cancelCore.start(cancelActor, COSTLY, null) == ActionStartResult.CANCELLED, "start canceled");
		check(cancelLedger.balance(ENERGY) == 10.0D && cancelLedger.balance(RAGE) == 10.0D,
				"canceled start no charge");
		check(cancelCore.cooldownRemaining(cancelActor, COSTLY) == 0, "canceled start no cooldown");
		check(cancelHooks.events.equals(List.of("pre")), "canceled start event only");
		check(cancelHooks.triggers.isEmpty(), "canceled start no triggers");

		FakeHooks failHooks = new FakeHooks();
		ActionCore failCore = new ActionCore(failHooks);
		Ledger failLedger = new Ledger();
		CostHandler failEnergy = new CostHandler(ENERGY, failLedger);
		CostHandler failRage = new CostHandler(RAGE, failLedger);
		failRage.failCommit = true;
		failCore.registerCostHandler(ENERGY, failEnergy);
		failCore.registerCostHandler(RAGE, failRage);
		failLedger.balances.put(ENERGY, 10.0D);
		failLedger.balances.put(RAGE, 10.0D);
		FakeActor failActor = new FakeActor(new UUID(7L, 0L), 16, true, weapon, WEAPON, "level");
		check(failCore.start(failActor, COSTLY, null) == ActionStartResult.COST_COMMIT_FAILED, "commit failure");
		check(failLedger.balance(ENERGY) == 10.0D && failLedger.balance(RAGE) == 10.0D,
				"commit failure rollback");
		check(failHooks.endedCount == 0 && failCore.cooldownRemaining(failActor, COSTLY) == 0,
				"commit failure no state");
	}

	// 验证变体选择与玩家怪物启动校验
	private static void testVariantAndValidation() throws Exception {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		Ledger ledger = new Ledger();
		core.registerCostHandler(ENERGY, new CostHandler(ENERGY, ledger));
		ledger.balances.put(ENERGY, 20.0D);
		MoveDefinition base = MoveRegistry.INSTANCE.snapshot().move(VARIANT).orElseThrow();
		MoveDefinition variant = variantOf(base);
		hooks.variantOverride = variant;
		RuleValues values = new RuleValues(WEAPON, 2, Map.of(ENERGY, 5.0D), Map.of(), Map.of());
		FakeActor actor = new FakeActor(new UUID(8L, 0L), 17, true, weapon, WEAPON, "level");
		check(core.start(actor, VARIANT, values) == ActionStartResult.SUCCESS, "variant start");
		check(hooks.ruleContexts.size() == 1 && hooks.ruleContexts.get(0).getValues() == values,
				"variant context values");
		check(hooks.contexts.get(0).getDefinition() == variant, "selected variant definition");
		check(core.snapshot(actor).getDuration() == 2 && core.cooldownRemaining(actor, VARIANT) == 2,
				"variant duration and cooldown");
		check(ledger.balance(ENERGY) == 13.0D, "variant cost charged");

		FakeHooks badHooks = new FakeHooks();
		ActionCore badCore = new ActionCore(badHooks);
		Ledger badLedger = new Ledger();
		badCore.registerCostHandler(ENERGY, new CostHandler(ENERGY, badLedger));
		badLedger.balances.put(ENERGY, 100.0D);
		FakeActor inactive = new FakeActor(new UUID(9L, 0L), 18, true, weapon, WEAPON, "level");
		inactive.startFailure = ActionStartResult.HUNTING_INACTIVE;
		check(badCore.start(inactive, VARIANT, values) == ActionStartResult.HUNTING_INACTIVE,
				"hunting inactive rejected");
		check(badLedger.balance(ENERGY) == 100.0D, "inactive not charged");
		inactive.startFailure = ActionStartResult.INVALID_WEAPON;
		check(badCore.start(inactive, VARIANT, values) == ActionStartResult.INVALID_WEAPON,
				"invalid weapon rejected");
		inactive.startFailure = null;
		FakeActor wrong = new FakeActor(new UUID(10L, 0L), 19, true, weapon, MONSTER, "level");
		check(badCore.start(wrong, VARIANT, values) == ActionStartResult.WRONG_ATTACKER, "wrong attacker");
		check(badCore.start(actor, id("missing"), values) == ActionStartResult.UNKNOWN_MOVE, "unknown move");
		FakeActor monster = new FakeActor(new UUID(11L, 0L), 20, false, null, MONSTER, "level");
		check(badCore.start(monster, MONSTER_MOVE, values) == ActionStartResult.SUCCESS, "monster start");
		check(badCore.snapshot(monster).getDuration() == 2 && badCore.snapshot(monster).isActive(),
				"monster snapshot");
		check(badCore.interrupt(monster, ActionInterruptReason.INTERRUPTED), "monster interrupt");
		check(badCore.start(monster, VARIANT, values) == ActionStartResult.WRONG_ATTACKER,
				"monster cannot use weapon move");
		check(badHooks.contexts.get(badHooks.contexts.size() - 1).getWeapon() == null,
				"monster weapon empty");

		FakeHooks invalidHooks = new FakeHooks();
		ActionCore invalidCore = new ActionCore(invalidHooks);
		FakeActor dying = new FakeActor(new UUID(12L, 0L), 21, true, weapon, WEAPON, "level");
		check(invalidCore.start(dying, ONE, null) == ActionStartResult.SUCCESS, "start before death");
		dying.invalidationReason = ActionInterruptReason.DEAD;
		invalidCore.tick("level");
		check(invalidHooks.interruptedCount == 1 && invalidHooks.interruptedReasons.get(0) == ActionInterruptReason.DEAD,
				"invalid context interrupted");
		check(invalidHooks.clearWindowsCount == 1 && invalidHooks.endAttackCount == 1,
				"invalid context cleanup");
		check(invalidHooks.tickAttackCount == 0, "invalid context no hit sampling");
		check(!invalidCore.isActing(dying), "invalid context ended");
	}

	// 验证完成时冷却计时与清理接口
	private static void testCooldownAndClear() {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		FakeActor actor = new FakeActor(new UUID(13L, 0L), 22, true, weapon, WEAPON, "level");
		core.setCooldownTiming(ActionCooldownTiming.END);
		check(core.start(actor, BASIC, null) == ActionStartResult.SUCCESS, "start for end timing");
		core.interrupt(actor, ActionInterruptReason.INTERRUPTED);
		check(core.cooldownRemaining(actor, BASIC) == 0, "interrupt no end cooldown");
		FakeActor second = new FakeActor(new UUID(14L, 0L), 23, true, weapon, WEAPON, "level");
		check(core.start(second, BASIC, null) == ActionStartResult.SUCCESS, "end timing start");
		check(core.cooldownRemaining(second, BASIC) == 0, "end timing no start cooldown");
		for (int index = 0; index < 4; index++) {
			core.tick("level");
		}
		check(hooks.endedCount == 1 && core.cooldownRemaining(second, BASIC) == 10, "cooldown set on end");
		check(core.clear(second, ActionInterruptReason.LOGOUT), "clear with cooldown");
		check(core.cooldownRemaining(second, BASIC) == 0 && !core.isActing(second), "clear removes state");
		check(!core.clear(second, ActionInterruptReason.LOGOUT), "clear idempotent");

		FakeHooks clearHooks = new FakeHooks();
		ActionCore clearCore = new ActionCore(clearHooks);
		FakeActor cleared = new FakeActor(new UUID(15L, 0L), 24, true, weapon, WEAPON, "level");
		check(clearCore.start(cleared, ONE, null) == ActionStartResult.SUCCESS, "start before clear");
		check(clearCore.clear(cleared, ActionInterruptReason.LOGOUT), "clear active");
		check(clearHooks.interruptedCount == 1
				&& clearHooks.interruptedReasons.get(0) == ActionInterruptReason.LOGOUT, "clear reason event");
		check(clearHooks.clearWindowsCount == 1 && clearHooks.endAttackCount == 1, "clear cleanup");
		FakeActor first = new FakeActor(new UUID(16L, 0L), 25, true, weapon, WEAPON, "level");
		FakeActor secondActor = new FakeActor(new UUID(17L, 0L), 26, true, weapon, WEAPON, "level");
		clearCore.start(first, ONE, null);
		clearCore.start(secondActor, ONE, null);
		clearCore.clearAll(ActionInterruptReason.SERVER_STOPPING);
		check(!clearCore.isActing(first) && !clearCore.isActing(secondActor), "clear all");
	}

	// 验证世界过滤与稳定推进顺序
	private static void testOrderAndLevel() {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		FakeActor alpha = new FakeActor(new UUID(2L, 0L), 30, true, weapon, WEAPON, "alpha");
		FakeActor beta = new FakeActor(new UUID(1L, 0L), 31, true, weapon, WEAPON, "beta");
		check(core.start(alpha, BASIC, null) == ActionStartResult.SUCCESS, "alpha start");
		check(core.start(beta, BASIC, null) == ActionStartResult.SUCCESS, "beta start");
		core.tick("alpha");
		check(core.currentTick(alpha) == 0 && core.currentTick(beta) == -1, "level filter");
		core.tick("beta");
		check(core.currentTick(beta) == 0, "beta tick");
		FakeActor high = new FakeActor(new UUID(5L, 0L), 32, false, null, MONSTER, "same");
		FakeActor low = new FakeActor(new UUID(4L, 0L), 33, false, null, MONSTER, "same");
		core.start(high, MONSTER_MOVE, null);
		core.start(low, MONSTER_MOVE, null);
		hooks.dispatchedActors.clear();
		core.tick("same");
		check(hooks.dispatchedActors.equals(List.of(low.uuid(), high.uuid())), "stable uuid order");
	}

	// 验证三阶段顺序与最后一帧防御窗口
	private static void testThreePhaseOrder() {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		FakeActor first = new FakeActor(new UUID(1L, 0L), 50, true, weapon, WEAPON, "order");
		FakeActor second = new FakeActor(new UUID(2L, 0L), 51, true, weapon, WEAPON, "order");
		check(core.start(first, ONE, null) == ActionStartResult.SUCCESS, "order first start");
		check(core.start(second, ONE, null) == ActionStartResult.SUCCESS, "order second start");
		check(hooks.activeWindows.containsAll(List.of(first.uuid(), second.uuid())),
				"one tick actions defend before either entity ticks");
		core.tick("order");
		check(hooks.orderWindowsBeforeAttacks(), "all windows before all attacks: " + hooks.phaseLog);
		check(hooks.attackBeforeClear(first.uuid()) && hooks.attackBeforeClear(second.uuid()),
				"final frame attack before clear: " + hooks.phaseLog);
		check(hooks.windowDuringAttackOk, "order window active during attacks");
		check(hooks.phaseLog.indexOf("clear:" + first.uuid()) < hooks.phaseLog.indexOf("clear:" + second.uuid()),
				"stable finish order");
	}

	// 验证命中回调打断旧动作并启动新动作
	private static void testReentrantHitStopsOldAndStartsNew() {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		FakeActor actor = new FakeActor(new UUID(2L, 0L), 60, true, weapon, WEAPON, "reenter");
		check(core.start(actor, BASIC, null) == ActionStartResult.SUCCESS, "old action start");
		long oldInstance = core.snapshot(actor).getInstanceId();
		final ActionStartResult[] nested = new ActionStartResult[1];
		hooks.onTickAttack = new Runnable() {
			@Override
			public void run() {
				core.interrupt(actor, ActionInterruptReason.INTERRUPTED);
				nested[0] = core.start(actor, ONE, null);
			}
		};
		core.tick("reenter");
		check(nested[0] == ActionStartResult.SUCCESS, "new action started inside hit");
		check(core.isActing(actor) && ONE.equals(core.currentMoveId(actor)), "new action survives");
		ActionSnapshot newSnapshot = core.snapshot(actor);
		check(newSnapshot.isActive() && newSnapshot.getInstanceId() != oldInstance, "new instance active");
		check(hooks.endedCount == 0 && hooks.interruptedCount == 1, "old interrupted only");
		check(hooks.endAttackCount == 1 && hooks.clearWindowsCount == 1, "old cleaned once");
		check(hooks.tickAttackCount == 1, "old hit sampled once");
		check(newSnapshot.getTick() == 0, "new action not advanced by old tick");
		check(hooks.triggers.equals(List.of("start:test_action:basic", "end:test_action:basic",
				"start:test_action:one_tick")), "reentrant hit triggers: " + hooks.triggers);
		core.tick("reenter");
		check(!core.isActing(actor) && hooks.endedCount == 1, "new action completes next tick");
		check(hooks.endAttackCount == 2 && hooks.clearWindowsCount == 2, "new action cleanup");
		check(hooks.tickAttackCount == 2, "new action sampled once");
		check(hooks.triggers.get(hooks.triggers.size() - 1).equals("end:test_action:one_tick"),
				"new action end trigger");
	}

	// 验证重入启动被拒绝不会重复付款
	private static void testReentrantStartDoesNotDoubleCharge() {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		Ledger ledger = new Ledger();
		core.registerCostHandler(ENERGY, new CostHandler(ENERGY, ledger));
		ledger.balances.put(ENERGY, 10.0D);
		FakeActor actor = new FakeActor(new UUID(3L, 0L), 61, true, weapon, WEAPON, "reenter");
		final ActionStartResult[] nested = new ActionStartResult[1];
		hooks.onPreStart = new Runnable() {
			@Override
			public void run() {
				nested[0] = core.start(actor, SINGLE, null);
			}
		};
		check(core.start(actor, SINGLE, null) == ActionStartResult.SUCCESS, "outer start success");
		check(nested[0] == ActionStartResult.ALREADY_ACTING, "nested start rejected");
		check(ledger.commits.getOrDefault(ENERGY, 0) == 1 && ledger.balance(ENERGY) == 8.0D,
				"single charge on reentrant start");
		check(hooks.events.equals(List.of("pre", "started")), "single start event pair");
		check(hooks.preStartCalls == 1, "pre start nested stopped");
		check(hooks.triggers.equals(List.of("start:test_action:single")), "single start trigger on reentrant");
	}

	// 验证打断事件中启动的新动作不被清理
	private static void testInterruptEventsAndCleanup() {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		FakeActor actor = new FakeActor(new UUID(4L, 0L), 62, true, weapon, WEAPON, "event");
		check(core.start(actor, BASIC, null) == ActionStartResult.SUCCESS, "start before interrupt");
		final ActionStartResult[] nested = new ActionStartResult[1];
		hooks.onInterrupted = new Runnable() {
			@Override
			public void run() {
				nested[0] = core.start(actor, ONE, null);
			}
		};
		check(core.interrupt(actor, ActionInterruptReason.INTERRUPTED), "interrupt active");
		check(nested[0] == ActionStartResult.SUCCESS, "start inside interrupted event");
		check(core.isActing(actor) && ONE.equals(core.currentMoveId(actor)), "new action not cleaned");
		ActionSnapshot latest = core.snapshot(actor);
		check(latest.isActive() && ONE.equals(latest.getMoveId()), "new snapshot not overwritten by old idle");
		core.tick("event");
		check(!core.isActing(actor) && hooks.endedCount == 1, "new action finishes normally");

		FakeHooks clearHooks = new FakeHooks();
		ActionCore clearCore = new ActionCore(clearHooks);
		FakeActor other = new FakeActor(new UUID(5L, 0L), 63, true, weapon, WEAPON, "event");
		check(clearCore.start(other, BASIC, null) == ActionStartResult.SUCCESS, "start before clear hook");
		final ActionStartResult[] inside = new ActionStartResult[1];
		clearHooks.onClearWindows = new Runnable() {
			@Override
			public void run() {
				inside[0] = clearCore.start(other, ONE, null);
			}
		};
		check(clearCore.interrupt(other, ActionInterruptReason.INTERRUPTED), "interrupt triggers clear hook");
		check(inside[0] == ActionStartResult.SUCCESS, "start inside clear windows");
		check(clearCore.isActing(other) && ONE.equals(clearCore.currentMoveId(other)),
				"new action survives old cleanup");
		check(clearHooks.endAttackCount == 1 && clearHooks.clearWindowsCount == 1, "old cleanup only");
		clearCore.tick("event");
		check(!clearCore.isActing(other) && clearHooks.endedCount == 1, "surviving action completes");

		FakeHooks otherHooks = new FakeHooks();
		ActionCore otherCore = new ActionCore(otherHooks);
		FakeActor first = new FakeActor(new UUID(6L, 0L), 64, true, weapon, WEAPON, "pair");
		FakeActor second = new FakeActor(new UUID(7L, 0L), 65, true, weapon, WEAPON, "pair");
		otherCore.start(first, BASIC, null);
		otherCore.start(second, BASIC, null);
		otherHooks.onTickAttack = new Runnable() {
			@Override
			public void run() {
				otherCore.interrupt(second, ActionInterruptReason.INTERRUPTED);
			}
		};
		otherCore.tick("pair");
		check(otherHooks.dispatchedActors.equals(List.of(first.uuid())), "interrupted peer skipped");
		check(!otherCore.isActing(second) && otherCore.isActing(first), "only peer interrupted");
		check(otherHooks.interruptedReasons.contains(ActionInterruptReason.INTERRUPTED), "peer interrupted event");

		FakeHooks phaseHooks = new FakeHooks();
		ActionCore phaseCore = new ActionCore(phaseHooks);
		FakeActor phased = new FakeActor(new UUID(8L, 0L), 66, true, weapon, WEAPON, "phase");
		phaseCore.start(phased, BASIC, null);
		phaseHooks.hitStopReturn = 2;
		phaseHooks.interruptOnPhase = ActionPhase.HIT_STOP;
		phaseHooks.onPhase = new Runnable() {
			@Override
			public void run() {
				phaseCore.interrupt(phased, ActionInterruptReason.INTERRUPTED);
			}
		};
		phaseCore.tick("phase");
		check(!phaseCore.isActing(phased), "phase event interrupt ends old action");
		check(!phaseCore.snapshot(phased).isActive(), "phase interrupt does not sync old active");
		check(phaseHooks.endedCount == 0 && phaseHooks.interruptedCount == 1, "phase interrupt event once");
		check(phaseHooks.endAttackCount == 1 && phaseHooks.clearWindowsCount == 1, "phase interrupt cleanup once");
	}

	// 验证模式强化态前置条件与默认数值来源
	private static void testPreconditionsAndDefaultValues() {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		hooks.meterValues = Map.of(ENERGY, 7.0D);
		hooks.levels = Map.of(CHARGED, 2);
		hooks.moveIds = List.of(BASIC, VARIANT, REQUIRED);
		FakeActor actor = new FakeActor(new UUID(19L, 0L), 41, true, weapon, WEAPON, "level");
		RuleValues wrongMode = new RuleValues(id("spear"), 0, Map.of(), Map.of(CHARGED, 1), Map.of());
		check(core.start(actor, REQUIRED, wrongMode) == ActionStartResult.MODE_MISMATCH,
				"mode precondition mismatch");
		RuleValues missingEnhancement = new RuleValues(SWORD, 0, Map.of(), Map.of(), Map.of());
		check(core.start(actor, REQUIRED, missingEnhancement) == ActionStartResult.ENHANCEMENT_MISSING,
				"enhancement missing");
		RuleValues zeroEnhancement = new RuleValues(SWORD, 0, Map.of(), Map.of(CHARGED, 0), Map.of());
		check(core.start(actor, REQUIRED, zeroEnhancement) == ActionStartResult.ENHANCEMENT_MISSING,
				"enhancement zero rejected");
		check(hooks.triggers.isEmpty(), "failed precondition no trigger");
		RuleValues valid = new RuleValues(SWORD, 0, Map.of(), Map.of(CHARGED, 1), Map.of());
		check(core.start(actor, REQUIRED, valid) == ActionStartResult.SUCCESS, "mode enhancement satisfied");
		check(hooks.triggers.equals(List.of("start:test_action:required")), "precondition start trigger");
		core.interrupt(actor, ActionInterruptReason.INTERRUPTED);
		check(hooks.triggers.equals(List.of("start:test_action:required", "end:test_action:required")),
				"precondition interrupt trigger");

		FakeHooks defaultHooks = new FakeHooks();
		ActionCore defaultCore = new ActionCore(defaultHooks);
		defaultHooks.meterValues = Map.of(ENERGY, 7.0D);
		defaultHooks.levels = Map.of(CHARGED, 2);
		defaultHooks.moveIds = List.of(BASIC, VARIANT);
		FakeActor defaultActor = new FakeActor(new UUID(20L, 0L), 42, true, weapon, WEAPON, "level");
		check(defaultCore.start(defaultActor, BASIC, null) == ActionStartResult.SUCCESS,
				"default values start");
		RuleValues first = defaultHooks.ruleContexts.get(defaultHooks.ruleContexts.size() - 1).getValues();
		check(first.getResource(ENERGY) == 7.0D && first.getEnhancementLevel(CHARGED) == 2,
				"default meter and enhancement values");
		check(first.getCooldownTicks(BASIC) == 0 && first.getCooldownTicks(VARIANT) == 0,
				"default known cooldowns");
		check(first.getMode() == null && first.getChargeLevel() == 0, "default mode and charge");
		check(defaultCore.start(defaultActor, REQUIRED, null) == ActionStartResult.ALREADY_ACTING,
				"active action blocks before preconditions");
		defaultCore.interrupt(defaultActor, ActionInterruptReason.INTERRUPTED);
		check(defaultCore.start(defaultActor, REQUIRED, null) == ActionStartResult.MODE_MISMATCH,
				"default mode missing fails precondition");
		check(defaultCore.start(defaultActor, VARIANT, null) == ActionStartResult.COST_UNAVAILABLE,
				"unbound cost rejected");
		RuleValues afterCooldown = defaultHooks.ruleContexts.get(defaultHooks.ruleContexts.size() - 1).getValues();
		check(afterCooldown.getCooldownTicks(BASIC) == 10, "default cooldown reads known action cooldown");
		check(afterCooldown.getCooldownTicks(VARIANT) == 0, "unstarted known cooldown zero");

		FakeHooks customHooks = new FakeHooks();
		ActionCore customCore = new ActionCore(customHooks);
		customHooks.meterValues = Map.of(ENERGY, 99.0D);
		customHooks.levels = Map.of(CHARGED, 1);
		final RuleValues override = new RuleValues(SWORD, 3, Map.of(ENERGY, 1.0D), Map.of(CHARGED, 1), Map.of());
		customCore.setValueProvider(new ActionValueProvider() {
			@Override
			public RuleValues values(@Nullable LivingEntity actor, ItemStack stack) {
				return override;
			}
		});
		FakeActor customActor = new FakeActor(new UUID(21L, 0L), 43, true, weapon, WEAPON, "level");
		check(customCore.start(customActor, REQUIRED, null) == ActionStartResult.SUCCESS, "custom values start");
		check(customHooks.ruleContexts.get(0).getValues() == override, "custom value provider overrides defaults");
		check(customHooks.contexts.get(0).getValues() == override, "custom values carried in context");
	}

	// 验证阶段触发回调中的重入保护
	private static void testTriggerReentrancy() {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		FakeActor actor = new FakeActor(new UUID(22L, 0L), 44, true, weapon, WEAPON, "event");
		check(core.start(actor, BASIC, null) == ActionStartResult.SUCCESS, "trigger start basic");
		hooks.onActionEnd = new Runnable() {
			@Override
			public void run() {
				check(core.start(actor, ONE, null) == ActionStartResult.SUCCESS, "start inside end trigger");
			}
		};
		check(core.interrupt(actor, ActionInterruptReason.INTERRUPTED), "interrupt triggers end trigger");
		check(core.isActing(actor) && ONE.equals(core.currentMoveId(actor)), "action from end trigger survives");
		check(core.snapshot(actor).isActive() && ONE.equals(core.snapshot(actor).getMoveId()),
				"end trigger snapshot remains active");
		check(hooks.triggers.equals(List.of("start:test_action:basic", "end:test_action:basic",
				"start:test_action:one_tick")), "end trigger reentrant triggers: " + hooks.triggers);
		core.tick("event");
		check(!core.isActing(actor) && hooks.endedCount == 1, "end trigger action completes");
		check(hooks.triggers.get(hooks.triggers.size() - 1).equals("end:test_action:one_tick"),
				"end trigger action end once");

		FakeHooks startHooks = new FakeHooks();
		ActionCore startCore = new ActionCore(startHooks);
		FakeActor started = new FakeActor(new UUID(23L, 0L), 45, true, weapon, WEAPON, "event");
		startHooks.onActionStart = new Runnable() {
			@Override
			public void run() {
				startCore.interrupt(started, ActionInterruptReason.INTERRUPTED);
			}
		};
		check(startCore.start(started, BASIC, null) == ActionStartResult.SUCCESS, "start trigger interrupt start");
		check(!startCore.isActing(started), "start trigger interrupt leaves no old instance");
		check(startHooks.triggers.equals(List.of("start:test_action:basic", "end:test_action:basic")),
				"start trigger interrupt triggers once: " + startHooks.triggers);
		check(startHooks.endedCount == 0 && startHooks.interruptedCount == 1 && startHooks.tickAttackCount == 0,
				"start trigger interrupt events");
		startCore.tick("event");
		check(startHooks.tickAttackCount == 0, "interrupted start not advanced");

		FakeHooks nestedHooks = new FakeHooks();
		ActionCore nestedCore = new ActionCore(nestedHooks);
		FakeActor nestedActor = new FakeActor(new UUID(24L, 0L), 46, true, weapon, WEAPON, "event");
		final ActionStartResult[] nestedResult = new ActionStartResult[1];
		nestedHooks.onActionStart = new Runnable() {
			@Override
			public void run() {
				nestedResult[0] = nestedCore.start(nestedActor, ONE, null);
			}
		};
		check(nestedCore.start(nestedActor, BASIC, null) == ActionStartResult.SUCCESS,
				"start trigger nested start outer");
		check(nestedResult[0] == ActionStartResult.ALREADY_ACTING, "start trigger nested start rejected");
		check(nestedCore.isActing(nestedActor) && BASIC.equals(nestedCore.currentMoveId(nestedActor)),
				"start trigger nested keeps outer");
		check(nestedHooks.triggers.equals(List.of("start:test_action:basic")),
				"start trigger nested no second trigger");
	}

	// 验证窗口访问, 快照与输入映射
	private static void testWindowAndInput() {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		FakeActor actor = new FakeActor(new UUID(18L, 0L), 40, true, weapon, WEAPON, "level");
		check(core.start(actor, WINDOW_MOVE, null) == ActionStartResult.SUCCESS, "window move start");
		List<MoveAction.Window> windows = core.windows(actor);
		check(windows.size() == 1 && windows.get(0).getStart() == 1 && windows.get(0).getEnd() == 3,
				"window definitions");
		check(core.currentTick(actor) == -1, "tick before advance");
		core.tick("level");
		check(core.currentTick(actor) == 0, "last processed tick");
		core.tick("level");
		check(core.currentTick(actor) == 1 && core.windows(actor).size() == 1, "window tick access");
		ActionContext context = hooks.contexts.get(0);
		ActionSnapshot snapshot = hooks.snapshots.get(0);
		ActionStartEvent event = new ActionStartEvent(context, snapshot);
		check(event.getContext() == context && event.getSnapshot() == snapshot, "start event carry");
		check(core.snapshot(actor) != core.snapshot(actor), "snapshot immutable copy");
		check(ActionSnapshot.NONE.getPhase() == ActionPhase.IDLE && !ActionSnapshot.NONE.isActive(), "empty snapshot");
		core.registerInput(WEAPON, id("attack"), BASIC);
		check(BASIC.equals(core.inputMove(WEAPON, id("attack"))), "input mapping");
		core.registerInput(WEAPON, id("attack"), COSTLY);
		check(COSTLY.equals(core.inputMove(WEAPON, id("attack"))), "input mapping replaces");
		check(core.inputMove(WEAPON, id("other")) == null, "unknown input");
		ResourceLocation apiAttacker = id("api_blade");
		ActionRuntimeApi.registerAttackInput(apiAttacker, BASIC);
		check(BASIC.equals(ActionRuntimeApi.getInputMove(apiAttacker, ActionRuntimeApi.ATTACK_INPUT)),
				"static input mapping");
		ActionSnapshot moved = new ActionSnapshot(true, 5, actor.uuid(), BASIC, 7L, 2, 4, 1, ActionPhase.HIT_STOP);
		check(moved.isActive() && moved.getTick() == 2 && moved.getHitStopRemaining() == 1,
				"snapshot getters");
	}

	// 读取变体定义用于注入选择钩子
	private static MoveDefinition variantOf(MoveDefinition base) throws Exception {
		Field variantsField = MoveDefinition.class.getDeclaredField("variants");
		variantsField.setAccessible(true);
		List<?> variants = (List<?>) variantsField.get(base);
		Object variant = variants.get(0);
		Field definitionField = variant.getClass().getDeclaredField("definition");
		definitionField.setAccessible(true);
		return (MoveDefinition) definitionField.get(variant);
	}

	private static class FakeActor implements ActionCore.ActorHandle {
		private final UUID uuid;
		private final int entityId;
		private final boolean player;
		private final ItemStack weapon;
		private final ResourceLocation attackerId;
		private final Object levelKey;
		private final List<ActionSnapshot> syncs = new ArrayList<>();
		private ActionStartResult startFailure;
		private ActionInterruptReason invalidationReason;

		// 创建无实体的测试持有者
		private FakeActor(UUID uuid, int entityId, boolean player, ItemStack weapon,
				ResourceLocation attackerId, Object levelKey) {
			this.uuid = uuid;
			this.entityId = entityId;
			this.player = player;
			this.weapon = weapon;
			this.attackerId = attackerId;
			this.levelKey = levelKey;
		}

		@Override
		public UUID uuid() {
			return uuid;
		}

		@Override
		public int entityId() {
			return entityId;
		}

		@Override
		public boolean isPlayer() {
			return player;
		}

		@Override
		@Nullable
		public LivingEntity entity() {
			return null;
		}

		@Override
		public ItemStack weapon() {
			return weapon;
		}

		@Override
		public ResourceLocation attackerId() {
			return attackerId;
		}

		@Override
		@Nullable
		public ActionStartResult startFailure() {
			return startFailure;
		}

		@Override
		@Nullable
		public ActionInterruptReason invalidationReason(ItemStack weapon) {
			return invalidationReason;
		}

		@Override
		public Object levelKey() {
			return levelKey;
		}

		@Override
		public void sync(ActionSnapshot snapshot) {
			syncs.add(snapshot);
		}
	}

	private static class FakeHooks implements ActionCore.Hooks {
		private final List<String> events = new ArrayList<>();
		private final List<String> triggers = new ArrayList<>();
		private final List<String> phaseLog = new ArrayList<>();
		private final List<Integer> dispatchedTicks = new ArrayList<>();
		private final List<AttackSegmentRuntime> runtimes = new ArrayList<>();
		private final List<AttackSegmentRuntime> endRuntimes = new ArrayList<>();
		private final List<RuleContext> ruleContexts = new ArrayList<>();
		private final List<ActionContext> contexts = new ArrayList<>();
		private final List<ActionSnapshot> snapshots = new ArrayList<>();
		private final List<ActionInterruptReason> interruptedReasons = new ArrayList<>();
		private final List<UUID> dispatchedActors = new ArrayList<>();
		private final Set<UUID> activeWindows = new HashSet<>();
		private Map<ResourceLocation, Double> meterValues = Map.of();
		private Map<ResourceLocation, Integer> levels = Map.of();
		private List<ResourceLocation> moveIds = List.of();
		private int hitStopReturn;
		private int updateWindowsCount;
		private int clearWindowsCount;
		private int tickAttackCount;
		private int endAttackCount;
		private int endedCount;
		private int interruptedCount;
		private int lastWindowTick = -1;
		private int preStartCalls;
		private boolean windowDuringAttackOk = true;
		private boolean cancelStart;
		private MoveDefinition variantOverride;
		private Runnable onTickAttack;
		private Runnable onPreStart;
		private Runnable onInterrupted;
		private Runnable onClearWindows;
		private Runnable onPhase;
		private Runnable onActionStart;
		private Runnable onActionEnd;
		private ActionPhase interruptOnPhase;

		@Override
		@Nullable
		public MoveDefinition findMove(ResourceLocation id) {
			return MoveRegistry.INSTANCE.snapshot().move(id).orElse(null);
		}

		@Override
		public MoveDefinition selectVariant(MoveDefinition move, RuleContext context) {
			ruleContexts.add(context);
			return variantOverride == null ? move : variantOverride;
		}

		@Override
		public void updateWindows(ActionCore.ActorHandle actor, MoveDefinition move, int tick) {
			updateWindowsCount++;
			lastWindowTick = tick;
			activeWindows.add(actor.uuid());
			phaseLog.add("window:" + actor.uuid() + ":" + tick);
		}

		@Override
		public void clearWindows(ActionCore.ActorHandle actor) {
			clearWindowsCount++;
			activeWindows.remove(actor.uuid());
			phaseLog.add("clear:" + actor.uuid());
			Runnable callback = onClearWindows;
			onClearWindows = null;
			if (callback != null) {
				callback.run();
			}
		}

		@Override
		public int tickAttack(ActionCore.ActorHandle actor, MoveDefinition move,
				AttackSegmentRuntime runtime, int tick, RuleValues values) {
			tickAttackCount++;
			if (!activeWindows.contains(actor.uuid())) {
				windowDuringAttackOk = false;
			}
			phaseLog.add("attack:" + actor.uuid() + ":" + tick);
			runtimes.add(runtime);
			dispatchedTicks.add(tick);
			dispatchedActors.add(actor.uuid());
			Runnable callback = onTickAttack;
			onTickAttack = null;
			if (callback != null) {
				callback.run();
			}
			int result = hitStopReturn;
			hitStopReturn = 0;
			return result;
		}

		@Override
		public void endAttack(AttackSegmentRuntime runtime) {
			endAttackCount++;
			endRuntimes.add(runtime);
			phaseLog.add("endAttack");
		}

		@Override
		public boolean preStart(ActionContext context, ActionSnapshot snapshot) {
			preStartCalls++;
			contexts.add(context);
			snapshots.add(snapshot);
			events.add("pre");
			Runnable callback = onPreStart;
			onPreStart = null;
			if (callback != null) {
				callback.run();
			}
			return !cancelStart;
		}

		@Override
		public void started(ActionContext context, ActionSnapshot snapshot) {
			contexts.add(context);
			snapshots.add(snapshot);
			events.add("started");
		}

		@Override
		public void phaseChanged(ActionContext context, ActionPhase previous, ActionPhase phase, ActionSnapshot snapshot) {
			events.add("phase:" + previous + ">" + phase);
			if (phase == interruptOnPhase && onPhase != null) {
				Runnable callback = onPhase;
				onPhase = null;
				callback.run();
			}
		}

		@Override
		public void ended(ActionContext context, ActionSnapshot snapshot) {
			endedCount++;
			events.add("ended");
		}

		@Override
		public void interrupted(ActionContext context, ActionInterruptReason reason, ActionSnapshot snapshot) {
			interruptedCount++;
			interruptedReasons.add(reason);
			events.add("interrupted:" + reason);
			Runnable callback = onInterrupted;
			onInterrupted = null;
			if (callback != null) {
				callback.run();
			}
		}

		@Override
		public Map<ResourceLocation, Double> resourceValues(ActionCore.ActorHandle actor) {
			return meterValues;
		}

		@Override
		public Map<ResourceLocation, Integer> enhancementValues(ActionCore.ActorHandle actor) {
			return levels;
		}

		@Override
		public List<ResourceLocation> knownMoves(ActionCore.ActorHandle actor) {
			return moveIds;
		}

		@Override
		public void actionStart(ActionContext context) {
			triggers.add("start:" + context.getMoveId());
			Runnable callback = onActionStart;
			onActionStart = null;
			if (callback != null) {
				callback.run();
			}
		}

		@Override
		public void actionEnd(ActionContext context) {
			triggers.add("end:" + context.getMoveId());
			Runnable callback = onActionEnd;
			onActionEnd = null;
			if (callback != null) {
				callback.run();
			}
		}

		// 判断本帧所有窗口更新都在命中之前
		private boolean orderWindowsBeforeAttacks() {
			int lastWindow = -1;
			int firstAttack = Integer.MAX_VALUE;
			for (int index = 0; index < phaseLog.size(); index++) {
				String entry = phaseLog.get(index);
				if (entry.startsWith("window:")) {
					lastWindow = index;
				}
				if (entry.startsWith("attack:") && firstAttack == Integer.MAX_VALUE) {
					firstAttack = index;
				}
			}
			return lastWindow >= 0 && lastWindow < firstAttack;
		}

		// 判断指定实体的命中发生在清理之前
		private boolean attackBeforeClear(UUID actorId) {
			int attack = -1;
			int clear = Integer.MAX_VALUE;
			for (int index = 0; index < phaseLog.size(); index++) {
				String entry = phaseLog.get(index);
				if (entry.equals("attack:" + actorId + ":0")) {
					attack = index;
				}
				if (entry.equals("clear:" + actorId) && clear == Integer.MAX_VALUE) {
					clear = index;
				}
			}
			return attack >= 0 && attack < clear;
		}
	}

	private static class Ledger {
		private final Map<ResourceLocation, Double> balances = new HashMap<>();
		private final Map<ResourceLocation, Integer> commits = new HashMap<>();
		private final Map<ResourceLocation, Integer> rollbacks = new HashMap<>();

		// 读取资源当前余额
		private double balance(ResourceLocation id) {
			return balances.getOrDefault(id, 0.0D);
		}
	}

	private static class CostHandler implements ActionCostHandler {
		private final ResourceLocation id;
		private final Ledger ledger;
		private boolean failCommit;

		// 绑定资源 id 与测试账本
		private CostHandler(ResourceLocation id, Ledger ledger) {
			this.id = id;
			this.ledger = ledger;
		}

		@Override
		@Nullable
		public Payment prepare(ActionContext context, double amount) {
			if (ledger.balance(id) < amount) {
				return null;
			}
			return new TestPayment(id, ledger, amount, failCommit);
		}
	}

	private static class TestPayment implements ActionCostHandler.Payment {
		private final ResourceLocation id;
		private final Ledger ledger;
		private final double amount;
		private final boolean failCommit;
		private boolean committed;

		// 记录一次预留的支付事务
		private TestPayment(ResourceLocation id, Ledger ledger, double amount, boolean failCommit) {
			this.id = id;
			this.ledger = ledger;
			this.amount = amount;
			this.failCommit = failCommit;
		}

		@Override
		public boolean commit() {
			if (failCommit) {
				return false;
			}
			ledger.balances.put(id, ledger.balance(id) - amount);
			ledger.commits.put(id, ledger.commits.getOrDefault(id, 0) + 1);
			committed = true;
			return true;
		}

		@Override
		public void rollback() {
			ledger.rollbacks.put(id, ledger.rollbacks.getOrDefault(id, 0) + 1);
			if (committed) {
				ledger.balances.put(id, ledger.balance(id) + amount);
				committed = false;
			}
		}
	}

	private static JsonObject json(String text) {
		return JsonParser.parseString(text).getAsJsonObject();
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("test_action", path);
	}

	private static void check(boolean ok, String label) {
		if (!ok) {
			throw new AssertionError(label);
		}
		checks++;
	}
}