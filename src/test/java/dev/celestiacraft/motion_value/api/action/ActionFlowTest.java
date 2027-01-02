package dev.celestiacraft.motion_value.api.action;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.celestiacraft.motion_value.api.attack.AttackSegmentRuntime;
import dev.celestiacraft.motion_value.api.modifier.ModifierApi;
import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.modifier.ModifierSnapshot;
import dev.celestiacraft.motion_value.api.modifier.ModifierStage;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.move.MoveRegistry;
import dev.celestiacraft.motion_value.api.rule.Condition;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import lombok.Getter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class ActionFlowTest {
	private static final ResourceLocation WEAPON = id("blade");
	private static final ResourceLocation INPUT_BASIC = id("input_basic");
	private static final ResourceLocation INPUT_ONE = id("input_one");
	private static final ResourceLocation BUFFER_SRC = id("buffer_src");
	private static final ResourceLocation BUFFER_DST = id("buffer_dst");
	private static final ResourceLocation BUFFER_FAR = id("buffer_far");
	private static final ResourceLocation COND_SRC = id("cond_src");
	private static final ResourceLocation COND_DST = id("cond_dst");
	private static final ResourceLocation CANCEL_SRC = id("cancel_src");
	private static final ResourceLocation ROLL_DST = id("roll_dst");
	private static final ResourceLocation CANCEL_AXE = id("cancel_axe");
	private static final ResourceLocation AXE_ONLY = id("axe_only");
	private static final ResourceLocation SWORD_STRIKE = id("sword_strike");
	private static final ResourceLocation TO_AXE = id("to_axe");
	private static final ResourceLocation TO_SWORD = id("to_sword");
	private static final ResourceLocation TO_AXE_CANCEL = id("to_axe_cancel");
	private static final ResourceLocation CHARGE_HOLD = id("charge_hold");
	private static final ResourceLocation HEAVY_DST = id("heavy_dst");
	private static final ResourceLocation CHARGE_FAST = id("charge_fast");
	private static final ResourceLocation CHANNEL_HOLD = id("channel_hold");
	private static final ResourceLocation CHANNEL_INTERVAL = id("channel_interval");
	private static final ResourceLocation CHANNEL_MISSING = id("channel_missing");
	private static final ResourceLocation CHANNEL_MULTI = id("channel_multi");
	private static final ResourceLocation CHANNEL_MOD = id("channel_mod");
	private static final ResourceLocation CHANNEL_SECONDARY = id("channel_secondary");
	private static final ResourceLocation MOD_COOLDOWN = id("mod_cooldown");
	private static final ResourceLocation REENTRANT_SRC = id("reentrant_src");
	private static final ResourceLocation SHORT_NORMAL_SRC = id("short_normal_src");
	private static final ResourceLocation SHORT_CHARGE_SRC = id("short_charge_src");
	private static final ResourceLocation SHORT_CHANNEL_SRC = id("short_channel_src");
	private static final ResourceLocation PENDING_CHARGE_SRC = id("pending_charge_src");
	private static final ResourceLocation TO_AXE_PENDING = id("to_axe_pending");
	private static final ResourceLocation ENERGY = id("energy");
	private static final ResourceLocation RAGE = id("rage");
	private static final ResourceLocation SWORD = id("sword");
	private static final ResourceLocation AXE = id("axe");
	private static int checks;

	public static void main(String[] args) {
		registerMoves();
		testInputRoutingAndRelease();
		testBufferedBranch();
		testBranchConditionAndFailure();
		testCancelBranchAtomic();
		testChargeHoldAndBranch();
		testStreamingChargeAndModifier();
		testChannelCosts();
		testChannelHitStop();
		testChannelFailurePaths();
		testModeSwitch();
		testModifierSnapshotAndCooldown();
		testPendingBranchReentrancy();
		testShortPressBufferedRelease();
		testAimHoldShootAndClear();
		testActionContextPublicApi();
		System.out.println("Action flow checks passed: " + checks);
	}

	// 注册 10C 测试用招式定义
	private static void registerMoves() {
		MoveRegistry.INSTANCE.registerAttacker(WEAPON, json("""
				{"kind":"weapon","attack":100,"modes":["test_flow:sword","test_flow:axe"],
				"default_mode":"test_flow:sword"}
				"""));
		register(INPUT_BASIC, "{\"action\":{\"duration\":2}}");
		register(INPUT_ONE, "{\"action\":{\"duration\":1}}");
		register(BUFFER_DST, "{\"costs\":{\"test_flow:energy\":2},\"action\":{\"duration\":1}}");
		register(BUFFER_SRC, """
				{"action":{"duration":6,"input":{"buffer":4},"branches":[
				{"move":"test_flow:buffer_dst","start":3,"end":4}]}}
				""");
		register(BUFFER_FAR, """
				{"action":{"duration":4,"input":{"buffer":1},"branches":[
				{"move":"test_flow:input_one","start":3,"end":4}]}}
				""");
		register(COND_DST, "{\"costs\":{\"test_flow:energy\":1},\"action\":{\"duration\":1}}");
		register(COND_SRC, """
				{"action":{"duration":4,"input":{"buffer":3},"branches":[
				{"move":"test_flow:cond_dst","start":2,"end":3,
				"when":{"type":"resource","id":"test_flow:energy","op":"ge","value":5}}]}}
				""");
		register(CANCEL_SRC, """
				{"costs":{"test_flow:energy":1},"action":{"duration":6,"branches":[
				{"move":"test_flow:roll_dst","start":1,"end":3,"input":"motion_value:roll","cancel":true}]}}
				""");
		register(ROLL_DST, "{\"costs\":{\"test_flow:energy\":2},\"action\":{\"duration\":2}}");
		register(CANCEL_AXE, """
				{"action":{"duration":4,"branches":[
				{"move":"test_flow:axe_only","start":0,"end":2,"input":"motion_value:secondary","cancel":true}]}}
				""");
		register(AXE_ONLY, "{\"mode\":\"test_flow:axe\",\"action\":{\"duration\":1}}");
		register(SWORD_STRIKE, "{\"mode\":\"test_flow:sword\",\"action\":{\"duration\":1}}");
		register(TO_AXE, """
				{"mode":"test_flow:sword","target_mode":"test_flow:axe","costs":{"test_flow:energy":1},
				"action":{"duration":2}}
				""");
		register(TO_SWORD, """
				{"mode":"test_flow:axe","target_mode":"test_flow:sword","action":{"duration":2}}
				""");
		register(TO_AXE_CANCEL, """
				{"mode":"test_flow:sword","target_mode":"test_flow:axe","action":{"duration":4,"branches":[
				{"move":"test_flow:roll_dst","start":0,"end":2,"input":"motion_value:roll","cancel":true}]}}
				""");
		register(HEAVY_DST, "{\"action\":{\"duration\":1}}");
		register(CHARGE_HOLD, """
				{"action":{"duration":3,"charge":{"levels":[2,4],"hold":true},"branches":[
				{"move":"test_flow:heavy_dst","start":2,"end":3,
				"when":{"type":"charge","op":"ge","value":2}}]}}
				""");
		register(CHARGE_FAST, "{\"action\":{\"duration\":4,\"charge\":{\"levels\":[3],\"hold\":false}}}");
		register(CHANNEL_HOLD, """
				{"costs":{"test_flow:energy":1},"action":{"duration":4,
				"channel":{"cost":{"test_flow:energy":2},"interval":1}}}
				""");
		register(CHANNEL_INTERVAL, """
				{"action":{"duration":4,"channel":{"cost":{"test_flow:energy":2},"interval":2}}}
				""");
		register(CHANNEL_MISSING, """
				{"action":{"duration":4,"channel":{"cost":{"test_flow:rage":1},"interval":1}}}
				""");
		register(CHANNEL_MULTI, """
				{"action":{"duration":2,"channel":{"cost":{"test_flow:energy":1,"test_flow:rage":1},"interval":1}}}
				""");
		register(CHANNEL_MOD, """
				{"action":{"duration":3,"channel":{"cost":{"test_flow:energy":2},"interval":1}}}
				""");
		register(CHANNEL_SECONDARY, """
				{"action":{"duration":4,"channel":{"cost":{"test_flow:energy":1},"interval":1}}}
				""");
		register(MOD_COOLDOWN, """
				{"cooldown":2,"costs":{"test_flow:energy":1},"action":{"duration":1}}
				""");
		register(REENTRANT_SRC, """
				{"action":{"duration":1,"branches":[{"move":"test_flow:input_basic","start":0,"end":1}]}}
				""");
		register(SHORT_NORMAL_SRC, """
				{"action":{"duration":6,"input":{"buffer":4},"branches":[
				{"move":"test_flow:input_basic","start":3,"end":4}]}}
				""");
		register(SHORT_CHARGE_SRC, """
				{"action":{"duration":6,"input":{"buffer":4},"branches":[
				{"move":"test_flow:charge_hold","start":3,"end":4}]}}
				""");
		register(SHORT_CHANNEL_SRC, """
				{"action":{"duration":6,"input":{"buffer":4},"branches":[
				{"move":"test_flow:channel_hold","start":3,"end":4}]}}
				""");
		register(PENDING_CHARGE_SRC, """
				{"action":{"duration":2,"branches":[{"move":"test_flow:charge_hold","start":0,"end":1}]}}
				""");
		register(TO_AXE_PENDING, """
				{"mode":"test_flow:sword","target_mode":"test_flow:axe","action":{"duration":2,"branches":[
				{"move":"test_flow:axe_only","start":0,"end":1}]}}
				""");
		List<String> errors = new ArrayList<>();
		MoveRegistry.INSTANCE.reload(Map.of(), Map.of(), errors::add);
		check(errors.isEmpty(), "flow moves reload: " + errors);
	}

	private static void register(ResourceLocation moveId, String action) {
		MoveRegistry.INSTANCE.registerMove(moveId, json("{\"attacker\":\"test_flow:blade\","
				+ "\"type\":\"test_flow:slash\"," + action.substring(1)));
	}

	// 验证输入路由, 常量与松开不启动新动作
	private static void testInputRoutingAndRelease() {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		Ledger ledger = new Ledger();
		core.registerCostHandler(ENERGY, new CostHandler(ENERGY, ledger));
		ledger.balances.put(ENERGY, 10.0D);
		core.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, INPUT_BASIC);
		core.registerInput(WEAPON, ActionRuntimeApi.ROLL_INPUT, INPUT_ONE);
		core.registerInput(WEAPON, ActionRuntimeApi.SPECIAL_INPUT, INPUT_ONE);
		core.registerInput(WEAPON, ActionRuntimeApi.SECONDARY_INPUT, CHANNEL_SECONDARY);
		FakeActor actor = actor(1);
		check("attack".equals(ActionRuntimeApi.ATTACK_INPUT.getPath()), "attack input constant");
		check("secondary".equals(ActionRuntimeApi.SECONDARY_INPUT.getPath()), "secondary input constant");
		check("special".equals(ActionRuntimeApi.SPECIAL_INPUT.getPath()), "special input constant");
		check("roll".equals(ActionRuntimeApi.ROLL_INPUT.getPath()), "roll input constant");
		check("shoot".equals(ActionRuntimeApi.SHOOT_INPUT.getPath()), "shoot input constant");
		check("aim".equals(ActionRuntimeApi.AIM_INPUT.getPath()), "aim input constant");
		check("reload".equals(ActionRuntimeApi.RELOAD_INPUT.getPath()), "reload input constant");
		check("combo".equals(ActionRuntimeApi.COMBO_INPUT.getPath()), "combo input constant");
		check("motion_value".equals(ActionRuntimeApi.SHOOT_INPUT.getNamespace())
				&& "motion_value".equals(ActionRuntimeApi.AIM_INPUT.getNamespace())
				&& "motion_value".equals(ActionRuntimeApi.RELOAD_INPUT.getNamespace())
				&& "motion_value".equals(ActionRuntimeApi.COMBO_INPUT.getNamespace()),
				"aim and shoot input namespace");
		check(ActionRuntimeApi.SPECIAL_INPUT.getNamespace().equals("motion_value"), "input namespace");
		check(core.input(actor, ActionRuntimeApi.ATTACK_INPUT, false) == ActionStartResult.NO_INPUT,
				"idle release ignored");
		check(!core.isActing(actor), "idle release starts nothing");
		check(core.input(actor, id("unknown"), true) == ActionStartResult.NO_INPUT, "unmapped input");
		check(core.input(actor, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"attack press starts mapped move");
		check(INPUT_BASIC.equals(core.currentMoveId(actor)), "attack mapped move");
		check(core.input(actor, ActionRuntimeApi.ATTACK_INPUT, false) == ActionStartResult.NO_INPUT,
				"plain action ignores release");
		check(core.isActing(actor), "plain action continues after release");
		ticks(core, 2);
		check(!core.isActing(actor), "mapped move completed");
		check(core.input(actor, ActionRuntimeApi.ROLL_INPUT, true) == ActionStartResult.SUCCESS,
				"roll press starts mapped move");
		check(INPUT_ONE.equals(core.currentMoveId(actor)), "roll mapped move");
		check(core.input(actor, ActionRuntimeApi.ROLL_INPUT, false) == ActionStartResult.NO_INPUT,
				"roll release no new action");
		ticks(core, 1);
		check(core.input(actor, ActionRuntimeApi.SPECIAL_INPUT, true) == ActionStartResult.SUCCESS,
				"special press starts mapped move");
		ticks(core, 1);
		check(core.input(actor, ActionRuntimeApi.SECONDARY_INPUT, true) == ActionStartResult.SUCCESS,
				"secondary press starts channel");
		check(CHANNEL_SECONDARY.equals(core.currentMoveId(actor)), "secondary mapped channel");
		check(core.snapshot(actor).isChanneling(), "secondary channel active");
		check(core.input(actor, ActionRuntimeApi.SECONDARY_INPUT, false) == ActionStartResult.RELEASED,
				"secondary release handled");
		check(!core.isActing(actor), "channel release ends action");
		check(ledger.balance(ENERGY) == 10.0D, "release before first tick costs nothing");
	}

	// 验证预输入缓冲到窗口派生及目标扣费时机
	private static void testBufferedBranch() {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		Ledger ledger = new Ledger();
		core.registerCostHandler(ENERGY, new CostHandler(ENERGY, ledger));
		ledger.balances.put(ENERGY, 10.0D);
		core.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, BUFFER_SRC);
		FakeActor actor = actor(2);
		check(core.input(actor, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"buffer source start");
		long sourceInstance = core.snapshot(actor).getInstanceId();
		check(core.input(actor, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"early press accepted");
		ActionSnapshot buffered = core.snapshot(actor);
		check(ActionRuntimeApi.ATTACK_INPUT.equals(buffered.getBufferedInput()), "buffer recorded");
		check(buffered.getPendingMove() == null, "buffer is not pending yet");
		check(ledger.commits.isEmpty(), "buffered intent does not pay target");
		ticks(core, 3);
		check(core.snapshot(actor).getBufferedInput().equals(ActionRuntimeApi.ATTACK_INPUT),
				"buffer waits before window");
		ticks(core, 1);
		ActionSnapshot pending = core.snapshot(actor);
		check(pending.getBufferedInput() == null && BUFFER_DST.equals(pending.getPendingMove()),
				"buffer converts to pending at window");
		check(BUFFER_SRC.equals(core.currentMoveId(actor)), "source continues after pending");
		check(ledger.commits.isEmpty(), "pending branch still unpaid");
		ticks(core, 1);
		check(BUFFER_SRC.equals(core.currentMoveId(actor)) && hooks.endedCount == 0, "source still active");
		ticks(core, 1);
		check(BUFFER_DST.equals(core.currentMoveId(actor)) && core.isActing(actor), "derived move starts");
		check(core.snapshot(actor).getInstanceId() != sourceInstance, "derived instance id");
		check(ledger.balance(ENERGY) == 8.0D && ledger.commits.getOrDefault(ENERGY, 0) == 1,
				"derived cost once on start");
		check(hooks.interruptedCount == 0 && hooks.endedCount == 1, "source ended normally");
		check(hooks.triggers.equals(List.of("start:test_flow:buffer_src", "end:test_flow:buffer_src",
				"start:test_flow:buffer_dst", "branch:test_flow:buffer_src>test_flow:buffer_dst")),
				"buffer triggers: " + hooks.triggers);
		check(ActionRuntimeApi.ATTACK_INPUT.equals(hooks.contexts.get(hooks.contexts.size() - 1).getInputId()),
				"derived context input id");
		ticks(core, 1);
		check(!core.isActing(actor) && hooks.endedCount == 2, "derived move completed");

		FakeHooks farHooks = new FakeHooks();
		ActionCore farCore = new ActionCore(farHooks);
		farCore.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, BUFFER_FAR);
		FakeActor far = actor(3);
		farCore.input(far, ActionRuntimeApi.ATTACK_INPUT, true);
		check(farCore.input(far, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.NO_INPUT,
				"beyond buffer rejected");
		check(farCore.snapshot(far).getBufferedInput() == null, "no buffer stored beyond range");
		check(farCore.isActing(far) && BUFFER_FAR.equals(farCore.currentMoveId(far)),
				"unbuffered input leaves source");
	}

	// 验证派生条件与目标启动失败的资源语义
	private static void testBranchConditionAndFailure() {
		FakeHooks falseHooks = new FakeHooks();
		ActionCore falseCore = new ActionCore(falseHooks);
		Ledger falseLedger = new Ledger();
		falseCore.registerCostHandler(ENERGY, new CostHandler(ENERGY, falseLedger));
		falseHooks.meterValues = Map.of(ENERGY, 0.0D);
		falseCore.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, COND_SRC);
		FakeActor falseActor = actor(4);
		falseCore.input(falseActor, ActionRuntimeApi.ATTACK_INPUT, true);
		ticks(falseCore, 2);
		check(falseCore.input(falseActor, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.NO_INPUT,
				"branch condition false ignored");
		ActionSnapshot falseSnapshot = falseCore.snapshot(falseActor);
		check(falseSnapshot.getPendingMove() == null && COND_SRC.equals(falseCore.currentMoveId(falseActor)),
				"condition false keeps source");
		ticks(falseCore, 2);
		check(!falseCore.isActing(falseActor) && falseHooks.endedCount == 1, "source finishes alone");
		check(falseHooks.interruptedCount == 0 && falseLedger.commits.isEmpty(), "condition false no side effect");

		FakeHooks failHooks = new FakeHooks();
		ActionCore failCore = new ActionCore(failHooks);
		Ledger failLedger = new Ledger();
		failCore.registerCostHandler(ENERGY, new CostHandler(ENERGY, failLedger));
		failLedger.balances.put(ENERGY, 0.0D);
		failHooks.meterValues = Map.of(ENERGY, 5.0D);
		failCore.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, COND_SRC);
		FakeActor failActor = actor(5);
		failCore.input(failActor, ActionRuntimeApi.ATTACK_INPUT, true);
		ticks(failCore, 2);
		check(failCore.input(failActor, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"condition true queues branch");
		ticks(failCore, 2);
		check(!failCore.isActing(failActor), "target failure leaves no action");
		check(failHooks.endedCount == 1 && failHooks.interruptedCount == 0, "source ends normally");
		check(failLedger.commits.isEmpty() && failLedger.balance(ENERGY) == 0.0D, "target failure no charge");
		check(failHooks.triggers.equals(List.of("start:test_flow:cond_src", "end:test_flow:cond_src")),
				"failed target no start or branch trigger: " + failHooks.triggers);

		FakeHooks okHooks = new FakeHooks();
		ActionCore okCore = new ActionCore(okHooks);
		Ledger okLedger = new Ledger();
		okCore.registerCostHandler(ENERGY, new CostHandler(ENERGY, okLedger));
		okLedger.balances.put(ENERGY, 10.0D);
		okHooks.meterValues = Map.of(ENERGY, 5.0D);
		okCore.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, COND_SRC);
		FakeActor okActor = actor(6);
		okCore.input(okActor, ActionRuntimeApi.ATTACK_INPUT, true);
		ticks(okCore, 2);
		check(okCore.input(okActor, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"condition true buffered window pending");
		ticks(okCore, 2);
		check(COND_DST.equals(okCore.currentMoveId(okActor)) && okCore.isActing(okActor),
				"condition true target starts");
		check(okLedger.balance(ENERGY) == 9.0D && okLedger.commits.getOrDefault(ENERGY, 0) == 1,
				"target paid on start");
		check(okHooks.triggers.contains("branch:test_flow:cond_src>test_flow:cond_dst"), "branch trigger once");
		ticks(okCore, 1);
		check(!okCore.isActing(okActor) && okHooks.endedCount == 2, "target ends");
	}

	// 验证取消窗原子替换与失败不打断原动作
	private static void testCancelBranchAtomic() {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		Ledger ledger = new Ledger();
		core.registerCostHandler(ENERGY, new CostHandler(ENERGY, ledger));
		ledger.balances.put(ENERGY, 10.0D);
		core.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, CANCEL_SRC);
		FakeActor actor = actor(7);
		check(core.input(actor, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"cancel source start");
		check(ledger.balance(ENERGY) == 9.0D && ledger.commits.get(ENERGY) == 1, "source paid");
		long oldInstance = core.snapshot(actor).getInstanceId();
		ticks(core, 1);
		int windowsBefore = hooks.clearWindowsCount;
		ledger.balances.put(ENERGY, 1.0D);
		check(core.input(actor, ActionRuntimeApi.ROLL_INPUT, true) == ActionStartResult.COST_UNAVAILABLE,
				"cancel target cost failure");
		check(CANCEL_SRC.equals(core.currentMoveId(actor))
				&& core.snapshot(actor).getInstanceId() == oldInstance, "old survives cost failure");
		check(hooks.interruptedCount == 0 && hooks.endedCount == 0
				&& hooks.clearWindowsCount == windowsBefore, "cost failure no cleanup");
		check(ledger.balance(ENERGY) == 1.0D && ledger.commits.get(ENERGY) == 1, "cost failure no charge");
		ledger.balances.put(ENERGY, 10.0D);
		hooks.cancelStart = true;
		check(core.input(actor, ActionRuntimeApi.ROLL_INPUT, true) == ActionStartResult.CANCELLED,
				"cancel target pre-start canceled");
		check(CANCEL_SRC.equals(core.currentMoveId(actor))
				&& core.snapshot(actor).getInstanceId() == oldInstance, "old survives pre-start cancel");
		check(ledger.balance(ENERGY) == 10.0D && ledger.commits.get(ENERGY) == 1, "canceled target no charge");
		check(hooks.interruptedCount == 0 && hooks.clearWindowsCount == windowsBefore,
				"pre-start cancel no cleanup");
		hooks.cancelStart = false;
		ledger.balances.put(ENERGY, 10.0D);
		check(core.input(actor, ActionRuntimeApi.ROLL_INPUT, true) == ActionStartResult.SUCCESS,
				"cancel branch success");
		check(ROLL_DST.equals(core.currentMoveId(actor)) && core.isActing(actor), "cancel target active");
		check(core.snapshot(actor).getInstanceId() != oldInstance, "cancel target new instance");
		check(hooks.interruptedCount == 1
				&& hooks.interruptedReasons.get(0) == ActionInterruptReason.REPLACED
				&& hooks.endedCount == 0, "old replaced once");
		check(ledger.balance(ENERGY) == 8.0D && ledger.commits.get(ENERGY) == 2, "target charged once");
		check(hooks.clearWindowsCount == windowsBefore + 1 && hooks.endAttackCount == 1, "old cleanup once");
		check(hooks.triggers.equals(List.of("start:test_flow:cancel_src", "end:test_flow:cancel_src",
				"branch:test_flow:cancel_src>test_flow:roll_dst", "start:test_flow:roll_dst")),
				"cancel triggers: " + hooks.triggers);
		ticks(core, 2);
		check(!core.isActing(actor) && hooks.endedCount == 1, "cancel target completes");
		check(core.input(actor, ActionRuntimeApi.ROLL_INPUT, true) == ActionStartResult.NO_INPUT,
				"idle cancel target input unmapped");

		FakeHooks modeHooks = new FakeHooks();
		ActionCore modeCore = new ActionCore(modeHooks);
		modeCore.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, CANCEL_AXE);
		FakeActor modeActor = actor(8);
		check(modeCore.input(modeActor, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"cancel precondition source start");
		check(modeCore.input(modeActor, ActionRuntimeApi.SECONDARY_INPUT, true) == ActionStartResult.MODE_MISMATCH,
				"cancel branch mode mismatch");
		check(CANCEL_AXE.equals(modeCore.currentMoveId(modeActor)) && modeCore.isActing(modeActor),
				"old survives mode failure");
		check(modeHooks.interruptedCount == 0 && modeHooks.endedCount == 0, "mode failure no cleanup");
		check(modeCore.input(modeActor, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.NO_INPUT,
				"active input without branch ignored");
		check(CANCEL_AXE.equals(modeCore.currentMoveId(modeActor)), "ignored input leaves old");
	}

	// 验证蓄力等待, 松手冻结与蓄力条件派生
	private static void testChargeHoldAndBranch() {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		core.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, CHARGE_HOLD);
		FakeActor actor = actor(9);
		check(core.input(actor, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"charge hold start");
		ActionSnapshot initial = core.snapshot(actor);
		check(initial.getChargeMax() == 2 && initial.getChargeTicks() == 0 && initial.getChargeLevel() == 0,
				"charge initial counters");
		check(initial.isCharging() && initial.getTick() == 0, "charge initial state");
		check(hooks.tickAttackCount == 0 && hooks.activeWindows.contains(actor.uuid()),
				"charge opens first frame defense");
		ticks(core, 2);
		ActionSnapshot half = core.snapshot(actor);
		check(half.getChargeTicks() == 2 && half.getChargeLevel() == 1 && half.getTick() == 0,
				"charge level one at threshold");
		check(hooks.tickAttackCount == 0 && hooks.endedCount == 0, "charge hold does not dispatch");
		ticks(core, 2);
		ActionSnapshot full = core.snapshot(actor);
		check(full.getChargeTicks() == 4 && full.getChargeLevel() == 2 && full.getChargeMax() == 2,
				"charge max level");
		check(full.isActive() && full.isCharging() && full.getTick() == 0, "charge remains waiting");
		ticks(core, 1);
		check(core.snapshot(actor).getChargeLevel() == 2 && core.snapshot(actor).getChargeTicks() == 4,
				"charge caps at max");
		check(core.input(actor, ActionRuntimeApi.ATTACK_INPUT, false) == ActionStartResult.RELEASED,
				"charge release handled");
		ActionSnapshot released = core.snapshot(actor);
		check(released.isActive() && !released.isCharging() && released.getChargeLevel() == 2
				&& released.getChargeTicks() == 4, "release freezes charge");
		ticks(core, 1);
		check(hooks.tickAttackCount == 1 && core.currentTick(actor) == 0, "released charge dispatches tick zero");
		check(core.snapshot(actor).getChargeLevel() == 2, "charge stays frozen while acting");
		ticks(core, 1);
		check(core.currentTick(actor) == 1, "charge action advances second tick");
		check(core.input(actor, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"charged window branch accepted");
		ActionSnapshot pending = core.snapshot(actor);
		check(HEAVY_DST.equals(pending.getPendingMove()) && pending.getChargeLevel() == 2,
				"charged branch pending");
		ticks(core, 1);
		check(HEAVY_DST.equals(core.currentMoveId(actor)) && core.isActing(actor), "charged branch starts");
		check(hooks.tickAttackCount == 3, "source ticked three times");
		ticks(core, 1);
		check(!core.isActing(actor) && hooks.endedCount == 2, "charged branch completes");
		check(hooks.triggers.contains("branch:test_flow:charge_hold>test_flow:heavy_dst"),
				"charge branch trigger");
		check(hooks.windowDuringAttackOk, "window active during charged attacks");

		FakeHooks idleHooks = new FakeHooks();
		ActionCore idleCore = new ActionCore(idleHooks);
		FakeActor idle = actor(10);
		check(idleCore.input(idle, ActionRuntimeApi.ATTACK_INPUT, false) == ActionStartResult.NO_INPUT,
				"idle release no action");
		check(!idleCore.isActing(idle), "idle release stays idle");
	}

	// 验证非保持蓄力随动作增长并读取修正快照
	private static void testStreamingChargeAndModifier() {
		FakeHooks hooks = new FakeHooks();
		hooks.modifiers.add(new ModifierEntry(ActionStats.CHARGE_TIME, ModifierStage.FLAT, -1.0D, 0));
		ActionCore core = new ActionCore(hooks);
		core.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, CHARGE_FAST);
		FakeActor actor = actor(11);
		check(core.input(actor, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"stream charge start");
		check(core.modifiers(actor).evaluate(ActionStats.CHARGE_TIME, 3.0D) == 2.0D,
				"charge time modifier snapshot");
		hooks.modifiers.clear();
		check(core.modifiers(actor).evaluate(ActionStats.CHARGE_TIME, 3.0D) == 2.0D,
				"start modifier snapshot frozen");
		ticks(core, 1);
		check(core.snapshot(actor).getChargeTicks() == 1 && core.snapshot(actor).getChargeLevel() == 0,
				"stream charge tick one");
		ticks(core, 1);
		ActionSnapshot modified = core.snapshot(actor);
		check(modified.getChargeTicks() == 2 && modified.getChargeLevel() == 1 && modified.isCharging(),
				"modified threshold reaches level one");
		ticks(core, 1);
		check(core.snapshot(actor).getChargeTicks() == 2 && core.snapshot(actor).getChargeLevel() == 1,
				"stream charge caps at one level");
		ticks(core, 1);
		check(!core.isActing(actor) && hooks.endedCount == 1, "stream charge completes");

		FakeHooks rawHooks = new FakeHooks();
		ActionCore rawCore = new ActionCore(rawHooks);
		rawCore.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, CHARGE_FAST);
		FakeActor raw = actor(12);
		rawCore.input(raw, ActionRuntimeApi.ATTACK_INPUT, true);
		ticks(rawCore, 2);
		check(rawCore.snapshot(raw).getChargeLevel() == 0, "raw threshold not reached at two ticks");
		ticks(rawCore, 1);
		check(rawCore.snapshot(raw).getChargeLevel() == 1, "raw threshold reached at three ticks");
		check(rawCore.input(raw, ActionRuntimeApi.ATTACK_INPUT, false) == ActionStartResult.RELEASED,
				"stream release handled");
		ActionSnapshot released = rawCore.snapshot(raw);
		check(!released.isCharging() && released.getChargeTicks() == 3 && released.getChargeLevel() == 1,
				"stream release freezes counters");
		ticks(rawCore, 1);
		check(!rawCore.isActing(raw) && rawHooks.endedCount == 1, "stream action completes after release");
	}

	// 验证引导扣费与松开结束
	private static void testChannelCosts() {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		Ledger ledger = new Ledger();
		core.registerCostHandler(ENERGY, new CostHandler(ENERGY, ledger));
		ledger.balances.put(ENERGY, 10.0D);
		core.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, CHANNEL_HOLD);
		FakeActor actor = actor(13);
		check(core.input(actor, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"channel start");
		check(ledger.balance(ENERGY) == 9.0D && core.snapshot(actor).isChanneling(), "channel start cost");
		ticks(core, 1);
		check(ledger.balance(ENERGY) == 7.0D && ledger.commits.get(ENERGY) == 2, "channel tick zero cost");
		ticks(core, 1);
		check(ledger.balance(ENERGY) == 5.0D && ledger.commits.get(ENERGY) == 3, "channel tick one cost");
		check(core.currentTick(actor) == 1 && hooks.tickAttackCount == 2, "channel dispatched two ticks");
		check(core.input(actor, ActionRuntimeApi.ATTACK_INPUT, false) == ActionStartResult.RELEASED,
				"channel release handled");
		check(!core.isActing(actor), "channel release ends action");
		check(hooks.endedCount == 1 && hooks.interruptedCount == 0, "channel release normal end");
		check(ledger.balance(ENERGY) == 5.0D && ledger.commits.get(ENERGY) == 3, "release no extra cost");
		ticks(core, 1);
		check(ledger.balance(ENERGY) == 5.0D && hooks.tickAttackCount == 2, "ended channel not charged");

		FakeHooks intervalHooks = new FakeHooks();
		ActionCore intervalCore = new ActionCore(intervalHooks);
		Ledger intervalLedger = new Ledger();
		intervalCore.registerCostHandler(ENERGY, new CostHandler(ENERGY, intervalLedger));
		intervalLedger.balances.put(ENERGY, 10.0D);
		intervalCore.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, CHANNEL_INTERVAL);
		FakeActor interval = actor(14);
		intervalCore.input(interval, ActionRuntimeApi.ATTACK_INPUT, true);
		ticks(intervalCore, 4);
		check(!intervalCore.isActing(interval) && intervalHooks.endedCount == 1, "interval channel ends");
		check(intervalHooks.tickAttackCount == 4, "interval channel dispatches four ticks");
		check(intervalLedger.commits.get(ENERGY) == 2 && intervalLedger.balance(ENERGY) == 6.0D,
				"interval channel pays tick zero and two");
		check(intervalCore.input(interval, ActionRuntimeApi.ATTACK_INPUT, false) == ActionStartResult.NO_INPUT,
				"finished channel release ignored");

		FakeHooks modHooks = new FakeHooks();
		modHooks.modifiers.add(new ModifierEntry(ActionStats.CHANNEL_COST, ModifierStage.FLAT, -1.0D, 0));
		ActionCore modCore = new ActionCore(modHooks);
		Ledger modLedger = new Ledger();
		modCore.registerCostHandler(ENERGY, new CostHandler(ENERGY, modLedger));
		modLedger.balances.put(ENERGY, 10.0D);
		modCore.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, CHANNEL_MOD);
		FakeActor modActor = actor(15);
		modCore.input(modActor, ActionRuntimeApi.ATTACK_INPUT, true);
		check(modCore.modifiers(modActor).evaluate(ActionStats.CHANNEL_COST, 2.0D) == 1.0D,
				"channel cost modifier snapshot");
		modHooks.modifiers.clear();
		check(modCore.modifiers(modActor).evaluate(ActionStats.CHANNEL_COST, 2.0D) == 1.0D,
				"channel modifier remains frozen");
		ticks(modCore, 3);
		check(!modCore.isActing(modActor) && modHooks.endedCount == 1, "modified channel ends");
		check(modLedger.commits.get(ENERGY) == 3 && modLedger.balance(ENERGY) == 7.0D,
				"modified channel cost per tick");
	}

	// 验证引导命中停顿不重复扣费且保留窗口
	private static void testChannelHitStop() {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		Ledger ledger = new Ledger();
		core.registerCostHandler(ENERGY, new CostHandler(ENERGY, ledger));
		ledger.balances.put(ENERGY, 10.0D);
		core.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, CHANNEL_HOLD);
		FakeActor actor = actor(16);
		hooks.hitStopReturn = 2;
		check(core.input(actor, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"channel hit stop start");
		ticks(core, 1);
		check(core.phase(actor) == ActionPhase.HIT_STOP && core.snapshot(actor).getHitStopRemaining() == 2,
				"channel enters hit stop");
		check(ledger.balance(ENERGY) == 7.0D && hooks.tickAttackCount == 1, "first channel tick paid once");
		ticks(core, 1);
		check(core.phase(actor) == ActionPhase.HIT_STOP && ledger.balance(ENERGY) == 7.0D,
				"channel stopped costs nothing");
		check(hooks.activeWindows.contains(actor.uuid()), "channel hit stop keeps window");
		ticks(core, 1);
		check(core.phase(actor) == ActionPhase.ACTIVE && ledger.balance(ENERGY) == 7.0D,
				"channel resumes without charging upkeep");
		check(core.currentTick(actor) == 0 && hooks.tickAttackCount == 1, "resume does not resample tick");
		ticks(core, 1);
		check(ledger.balance(ENERGY) == 5.0D && hooks.tickAttackCount == 2, "next tick charges again");
		check(core.input(actor, ActionRuntimeApi.ATTACK_INPUT, false) == ActionStartResult.RELEASED,
				"stopped channel release ends");
		check(hooks.endedCount == 1 && hooks.windowDuringAttackOk, "channel stop windows and end");
	}

	// 验证引导耗尽, 缺处理器与提交失败
	private static void testChannelFailurePaths() {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		Ledger ledger = new Ledger();
		core.registerCostHandler(ENERGY, new CostHandler(ENERGY, ledger));
		ledger.balances.put(ENERGY, 4.0D);
		core.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, CHANNEL_HOLD);
		FakeActor actor = actor(17);
		core.input(actor, ActionRuntimeApi.ATTACK_INPUT, true);
		ticks(core, 1);
		check(ledger.balance(ENERGY) == 1.0D && hooks.tickAttackCount == 1, "upkeep first tick paid");
		ticks(core, 1);
		check(!core.isActing(actor), "upkeep exhaustion ends action");
		check(ledger.balance(ENERGY) == 1.0D && ledger.commits.get(ENERGY) == 2, "exhaustion no partial charge");
		check(hooks.tickAttackCount == 1, "exhausted tick not dispatched");
		check(hooks.interruptedCount == 1
				&& hooks.interruptedReasons.get(0) == ActionInterruptReason.RESOURCE_EXHAUSTED
				&& hooks.endedCount == 0, "exhaustion interrupt event");
		check(hooks.clearWindowsCount == 1 && hooks.endAttackCount == 1, "exhaustion cleanup once");

		FakeHooks missingHooks = new FakeHooks();
		ActionCore missingCore = new ActionCore(missingHooks);
		missingCore.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, CHANNEL_MISSING);
		FakeActor missing = actor(18);
		check(missingCore.input(missing, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"missing upkeep handler still starts");
		ticks(missingCore, 1);
		check(!missingCore.isActing(missing) && missingHooks.tickAttackCount == 0, "missing upkeep handler ends");
		check(missingHooks.interruptedReasons.size() == 1
				&& missingHooks.interruptedReasons.get(0) == ActionInterruptReason.RESOURCE_EXHAUSTED,
				"missing handler exhaustion reason");

		FakeHooks commitHooks = new FakeHooks();
		ActionCore commitCore = new ActionCore(commitHooks);
		Ledger commitLedger = new Ledger();
		CostHandler handler = new CostHandler(ENERGY, commitLedger);
		commitCore.registerCostHandler(ENERGY, handler);
		commitLedger.balances.put(ENERGY, 10.0D);
		commitCore.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, CHANNEL_HOLD);
		FakeActor commitActor = actor(19);
		commitCore.input(commitActor, ActionRuntimeApi.ATTACK_INPUT, true);
		handler.failCommit = true;
		ticks(commitCore, 1);
		check(!commitCore.isActing(commitActor) && commitHooks.tickAttackCount == 0, "upkeep commit failure ends");
		check(commitLedger.balance(ENERGY) == 9.0D && commitLedger.commits.get(ENERGY) == 1,
				"upkeep commit failure no balance change");
		check(commitLedger.rollbacks.getOrDefault(ENERGY, 0) >= 1, "upkeep commit failure rolls back");
		check(commitHooks.interruptedReasons.get(0) == ActionInterruptReason.RESOURCE_EXHAUSTED,
				"upkeep commit failure reason");

		FakeHooks multiHooks = new FakeHooks();
		ActionCore multiCore = new ActionCore(multiHooks);
		Ledger multiLedger = new Ledger();
		multiCore.registerCostHandler(ENERGY, new CostHandler(ENERGY, multiLedger));
		multiLedger.balances.put(ENERGY, 5.0D);
		multiCore.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, CHANNEL_MULTI);
		FakeActor multi = actor(20);
		multiCore.input(multi, ActionRuntimeApi.ATTACK_INPUT, true);
		ticks(multiCore, 1);
		check(!multiCore.isActing(multi) && multiHooks.tickAttackCount == 0, "multi upkeep missing handler ends");
		check(multiLedger.commits.isEmpty() && multiLedger.balance(ENERGY) == 5.0D,
				"multi upkeep no partial commit");
		check(multiLedger.rollbacks.getOrDefault(ENERGY, 0) == 1, "multi upkeep prepared payment rolled back");
	}

	// 验证模式前置, 完成切换与打断不切换
	private static void testModeSwitch() {
		FakeHooks hooks = new FakeHooks();
		hooks.initialMode = SWORD;
		ActionCore core = new ActionCore(hooks);
		Ledger ledger = new Ledger();
		core.registerCostHandler(ENERGY, new CostHandler(ENERGY, ledger));
		ledger.balances.put(ENERGY, 20.0D);
		FakeActor actor = actor(21);
		check(SWORD.equals(core.mode(actor)), "initial mode from hook");
		check(core.start(actor, AXE_ONLY, null) == ActionStartResult.MODE_MISMATCH,
				"axe move rejected in sword mode");
		check(core.start(actor, SWORD_STRIKE, null) == ActionStartResult.SUCCESS, "sword move accepted");
		ticks(core, 1);
		check(SWORD.equals(core.mode(actor)), "strike does not change mode");
		check(core.start(actor, TO_AXE, null) == ActionStartResult.SUCCESS, "mode switch move start");
		check(SWORD.equals(core.mode(actor)), "target mode waits completion");
		check(core.interrupt(actor, ActionInterruptReason.CANCELLED), "interrupt mode switch");
		check(SWORD.equals(core.mode(actor)) && hooks.modeLogs.isEmpty(), "interrupted move no mode switch");
		check(core.start(actor, TO_AXE, null) == ActionStartResult.SUCCESS, "mode switch restart");
		ticks(core, 2);
		check(AXE.equals(core.mode(actor)), "mode switched on completion");
		check(hooks.modeLogs.equals(List.of("mode:test_flow:sword>test_flow:axe:test_flow:to_axe")),
				"mode switch trigger once: " + hooks.modeLogs);
		check(hooks.triggers.contains("end:test_flow:to_axe"), "mode switch action end trigger");
		check(core.start(actor, AXE_ONLY, null) == ActionStartResult.SUCCESS, "axe move uses new default mode");
		ticks(core, 1);
		check(core.start(actor, SWORD_STRIKE, null) == ActionStartResult.MODE_MISMATCH,
				"old mode move rejected in axe mode");
		check(core.start(actor, TO_SWORD, null) == ActionStartResult.SUCCESS, "switch back start");
		ticks(core, 2);
		check(SWORD.equals(core.mode(actor)) && hooks.modeLogs.size() == 2, "switch back completes");
		check(core.start(actor, TO_AXE_PENDING, null) == ActionStartResult.SUCCESS,
				"pending mode switch start");
		check(core.input(actor, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"branch queued for target mode");
		check(AXE_ONLY.equals(core.snapshot(actor).getPendingMove()), "target mode branch pending");
		ticks(core, 2);
		check(AXE.equals(core.mode(actor)) && AXE_ONLY.equals(core.currentMoveId(actor)),
				"target mode branch starts after switch");
		ticks(core, 1);
		check(!core.isActing(actor) && hooks.modeLogs.size() == 3, "target mode branch completes");
		FakeHooks cancelHooks = new FakeHooks();
		cancelHooks.initialMode = SWORD;
		ActionCore cancelCore = new ActionCore(cancelHooks);
		Ledger cancelLedger = new Ledger();
		cancelCore.registerCostHandler(ENERGY, new CostHandler(ENERGY, cancelLedger));
		cancelLedger.balances.put(ENERGY, 20.0D);
		FakeActor cancelActor = actor(22);
		check(cancelCore.start(cancelActor, TO_AXE_CANCEL, null) == ActionStartResult.SUCCESS,
				"mode cancel source start");
		check(cancelCore.input(cancelActor, ActionRuntimeApi.ROLL_INPUT, true) == ActionStartResult.SUCCESS,
				"mode cancel branch success");
		check(ROLL_DST.equals(cancelCore.currentMoveId(cancelActor)) && SWORD.equals(cancelCore.mode(cancelActor)),
				"cancel prevents mode switch");
		ticks(cancelCore, 2);
		check(SWORD.equals(cancelCore.mode(cancelActor)) && cancelHooks.modeLogs.isEmpty(),
				"canceled switch never switches");
		check(cancelCore.start(cancelActor, TO_AXE, null) == ActionStartResult.SUCCESS, "switch before clear");
		ticks(cancelCore, 2);
		check(AXE.equals(cancelCore.mode(cancelActor)), "axe before clear");
		check(cancelCore.clear(cancelActor, ActionInterruptReason.CLEARED), "clear mode state");
		check(SWORD.equals(cancelCore.mode(cancelActor)), "clear resets mode to default");
	}

	// 验证动作修正快照与修改后冷却
	private static void testModifierSnapshotAndCooldown() {
		FakeHooks hooks = new FakeHooks();
		hooks.modifiers.add(new ModifierEntry(ActionStats.COOLDOWN, ModifierStage.FLAT, 3.0D, 0));
		ActionCore core = new ActionCore(hooks);
		Ledger ledger = new Ledger();
		core.registerCostHandler(ENERGY, new CostHandler(ENERGY, ledger));
		ledger.balances.put(ENERGY, 10.0D);
		FakeActor actor = actor(23);
		check(core.start(actor, MOD_COOLDOWN, null) == ActionStartResult.SUCCESS, "modified cooldown start");
		check(core.cooldownRemaining(actor, MOD_COOLDOWN) == 5, "cooldown gains flat modifier");
		check(core.modifiers(actor).evaluate(ActionStats.COOLDOWN, 2.0D) == 5.0D, "modifier snapshot accessor");
		ActionContext context = hooks.contexts.get(0);
		check(context.getModifiers() == core.modifiers(actor), "context carries same snapshot");
		hooks.modifiers.clear();
		check(core.modifiers(actor).evaluate(ActionStats.COOLDOWN, 2.0D) == 5.0D, "cooldown snapshot frozen");
		ticks(core, 1);
		check(!core.isActing(actor) && hooks.endedCount == 1, "modified cooldown move completes");
		check(core.cooldownRemaining(actor, MOD_COOLDOWN) == 4, "cooldown ticks after modified start");
		ticks(core, 4);
		check(core.cooldownRemaining(actor, MOD_COOLDOWN) == 0, "modified cooldown expires");
	}

	// 验证结束触发器启动新动作时跳过旧派生
	private static void testPendingBranchReentrancy() {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		core.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, REENTRANT_SRC);
		FakeActor actor = actor(24);
		check(core.input(actor, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"reentrant source start");
		check(core.input(actor, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"reentrant pending accepted");
		check(INPUT_BASIC.equals(core.snapshot(actor).getPendingMove()), "reentrant pending stored");
		final ActionCore owner = core;
		final FakeActor target = actor;
		hooks.onActionEnd = new Runnable() {
			@Override
			public void run() {
				check(owner.start(target, INPUT_ONE, null) == ActionStartResult.SUCCESS,
						"end trigger starts replacement");
			}
		};
		ticks(core, 1);
		check(INPUT_ONE.equals(core.currentMoveId(actor)) && core.isActing(actor),
				"end trigger action survives pending branch");
		check(!hooks.triggers.contains("branch:test_flow:reentrant_src>test_flow:input_basic"),
				"skipped pending branch no trigger");
		check(hooks.triggers.equals(List.of("start:test_flow:reentrant_src", "end:test_flow:reentrant_src",
				"start:test_flow:input_one")),
				"reentrant triggers: " + hooks.triggers);
		ticks(core, 1);
		check(!core.isActing(actor) && hooks.endedCount == 2, "replacement completes without stale branch");
	}

	// 验证缓冲后松手仍保留短按派生且不卡住蓄力或引导
	private static void testShortPressBufferedRelease() {
		FakeHooks normalHooks = new FakeHooks();
		ActionCore normalCore = new ActionCore(normalHooks);
		normalCore.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, SHORT_NORMAL_SRC);
		FakeActor normal = actor(25);
		check(normalCore.input(normal, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"short normal press start");
		check(normalHooks.contexts.get(0).getInputId().equals(ActionRuntimeApi.ATTACK_INPUT),
				"source context input id");
		check(normalCore.input(normal, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"short normal buffered press");
		check(ActionRuntimeApi.ATTACK_INPUT.equals(normalCore.snapshot(normal).getBufferedInput()),
				"short normal buffer recorded");
		check(normalCore.input(normal, ActionRuntimeApi.ATTACK_INPUT, false) == ActionStartResult.NO_INPUT,
				"short normal release on plain source");
		check(ActionRuntimeApi.ATTACK_INPUT.equals(normalCore.snapshot(normal).getBufferedInput()),
				"release preserves buffered short press");
		ticks(normalCore, 4);
		check(INPUT_BASIC.equals(normalCore.snapshot(normal).getPendingMove()), "short press becomes pending");
		ticks(normalCore, 2);
		check(INPUT_BASIC.equals(normalCore.currentMoveId(normal)) && normalCore.isActing(normal),
				"short press normal derivation starts after release");
		check(ActionRuntimeApi.ATTACK_INPUT.equals(normalHooks.contexts.get(normalHooks.contexts.size() - 1).getInputId()),
				"short normal derived context input id");
		check(normalHooks.triggers.contains("branch:test_flow:short_normal_src>test_flow:input_basic"),
				"short normal branch trigger");
		ticks(normalCore, 2);
		check(!normalCore.isActing(normal) && normalHooks.endedCount == 2, "short normal derivation completes");

		FakeHooks chargeHooks = new FakeHooks();
		ActionCore chargeCore = new ActionCore(chargeHooks);
		chargeCore.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, SHORT_CHARGE_SRC);
		FakeActor charge = actor(26);
		chargeCore.input(charge, ActionRuntimeApi.ATTACK_INPUT, true);
		check(chargeCore.input(charge, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"short charge buffered press");
		check(chargeCore.input(charge, ActionRuntimeApi.ATTACK_INPUT, false) == ActionStartResult.NO_INPUT,
				"short charge release before window");
		check(ActionRuntimeApi.ATTACK_INPUT.equals(chargeCore.snapshot(charge).getBufferedInput()),
				"release keeps charge buffer");
		ticks(chargeCore, 4);
		check(CHARGE_HOLD.equals(chargeCore.snapshot(charge).getPendingMove()), "short charge pending");
		ticks(chargeCore, 2);
		check(CHARGE_HOLD.equals(chargeCore.currentMoveId(charge)) && chargeCore.isActing(charge),
				"short charge derivation starts");
		ActionSnapshot chargeStarted = chargeCore.snapshot(charge);
		check(!chargeStarted.isCharging() && chargeStarted.getChargeTicks() == 0,
				"derived hold charge starts already released");
		check(ActionRuntimeApi.ATTACK_INPUT.equals(chargeHooks.contexts.get(chargeHooks.contexts.size() - 1).getInputId()),
				"short charge context input id");
		int chargeTicksBefore = chargeHooks.tickAttackCount;
		ticks(chargeCore, 3);
		check(!chargeCore.isActing(charge) && chargeHooks.endedCount == 2, "short charge derivation not stuck");
		check(chargeHooks.tickAttackCount - chargeTicksBefore == 3,
				"short charge derivation dispatches full duration");

		FakeHooks channelHooks = new FakeHooks();
		ActionCore channelCore = new ActionCore(channelHooks);
		Ledger channelLedger = new Ledger();
		channelCore.registerCostHandler(ENERGY, new CostHandler(ENERGY, channelLedger));
		channelLedger.balances.put(ENERGY, 10.0D);
		channelCore.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, SHORT_CHANNEL_SRC);
		FakeActor channel = actor(27);
		channelCore.input(channel, ActionRuntimeApi.ATTACK_INPUT, true);
		check(channelCore.input(channel, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"short channel buffered press");
		check(channelCore.input(channel, ActionRuntimeApi.ATTACK_INPUT, false) == ActionStartResult.NO_INPUT,
				"short channel release before window");
		ticks(channelCore, 4);
		ticks(channelCore, 2);
		check(CHANNEL_HOLD.equals(channelCore.currentMoveId(channel)) && channelCore.isActing(channel),
				"short channel derivation starts");
		check(!channelCore.snapshot(channel).isChanneling(), "derived channel starts already released");
		check(channelLedger.balance(ENERGY) == 9.0D, "derived channel pays start cost only");
		int channelTicksBefore = channelHooks.tickAttackCount;
		ticks(channelCore, 1);
		check(!channelCore.isActing(channel) && channelHooks.endedCount == 2, "released derived channel ends");
		check(channelHooks.tickAttackCount == channelTicksBefore && channelLedger.balance(ENERGY) == 9.0D,
				"released derived channel no upkeep or dispatch");

		FakeHooks pendingHooks = new FakeHooks();
		ActionCore pendingCore = new ActionCore(pendingHooks);
		pendingCore.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, PENDING_CHARGE_SRC);
		FakeActor pending = actor(28);
		pendingCore.input(pending, ActionRuntimeApi.ATTACK_INPUT, true);
		check(pendingCore.input(pending, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"pending short press accepted");
		check(CHARGE_HOLD.equals(pendingCore.snapshot(pending).getPendingMove()), "pending short press stored");
		check(pendingCore.input(pending, ActionRuntimeApi.ATTACK_INPUT, false) == ActionStartResult.NO_INPUT,
				"pending press released before source ends");
		ticks(pendingCore, 2);
		check(CHARGE_HOLD.equals(pendingCore.currentMoveId(pending)), "released pending derivation starts");
		check(!pendingCore.snapshot(pending).isCharging(), "released pending charge not waiting");
		ticks(pendingCore, 3);
		check(!pendingCore.isActing(pending) && pendingHooks.endedCount == 2, "released pending charge completes");
		check(pendingHooks.triggers.contains("branch:test_flow:pending_charge_src>test_flow:charge_hold"),
				"released pending branch trigger");
	}

	// 验证按住瞄准, 瞄准射击与退出换装清理
	private static void testAimHoldShootAndClear() {
		FakeHooks hooks = new FakeHooks();
		ActionCore core = new ActionCore(hooks);
		core.registerInput(WEAPON, ActionRuntimeApi.SHOOT_INPUT, INPUT_ONE);
		core.registerInput(WEAPON, ActionRuntimeApi.ATTACK_INPUT, INPUT_BASIC);
		FakeActor actor = actor(29);
		ActionSnapshot idle = core.snapshot(actor);
		check(!idle.isActive() && !idle.isAiming() && !core.isAiming(actor), "initial not aiming");
		check(core.input(actor, ActionRuntimeApi.AIM_INPUT, true) == ActionStartResult.SUCCESS,
				"aim press accepted");
		check(core.isAiming(actor), "aim press sets aiming");
		check(actor.syncs.size() == 1 && actor.syncs.get(0).isAiming() && !actor.syncs.get(0).isActive(),
				"aiming idle snapshot synced");
		check(core.input(actor, ActionRuntimeApi.AIM_INPUT, true) == ActionStartResult.SUCCESS
				&& core.isAiming(actor), "aim press repeat stays aiming");
		check(core.input(actor, ActionRuntimeApi.SHOOT_INPUT, true) == ActionStartResult.SUCCESS,
				"shoot while aiming starts action");
		check(INPUT_ONE.equals(core.currentMoveId(actor)) && core.isAiming(actor),
				"shoot action keeps aiming");
		check(core.snapshot(actor).isAiming() && core.snapshot(actor).isActive(), "active aim snapshot");
		ticks(core, 1);
		check(!core.isActing(actor) && core.isAiming(actor), "aiming persists after shot ends");
		check(core.input(actor, ActionRuntimeApi.AIM_INPUT, false) == ActionStartResult.RELEASED,
				"aim release accepted");
		check(!core.isAiming(actor) && !core.snapshot(actor).isAiming(), "aim release ends aiming");
		check(!actor.syncs.get(actor.syncs.size() - 1).isAiming(), "aim release syncs idle");
		check(core.input(actor, ActionRuntimeApi.AIM_INPUT, false) == ActionStartResult.NO_INPUT,
				"aim release repeat ignored");
		check(core.input(actor, ActionRuntimeApi.ATTACK_INPUT, true) == ActionStartResult.SUCCESS,
				"aim during action start input");
		check(core.input(actor, ActionRuntimeApi.AIM_INPUT, true) == ActionStartResult.SUCCESS,
				"aim press during action accepted");
		check(INPUT_BASIC.equals(core.currentMoveId(actor)) && core.isAiming(actor),
				"aim press does not replace action");
		check(core.snapshot(actor).isActive() && core.snapshot(actor).isAiming(),
				"active action snapshot includes aiming");
		check(core.input(actor, ActionRuntimeApi.AIM_INPUT, false) == ActionStartResult.RELEASED,
				"aim release during action accepted");
		check(core.isActing(actor) && INPUT_BASIC.equals(core.currentMoveId(actor)) && !core.isAiming(actor),
				"aim release keeps action running");
		check(core.snapshot(actor).isActive() && !core.snapshot(actor).isAiming(),
				"active snapshot clears aiming");
		ticks(core, 2);
		check(!core.isActing(actor), "aim action completed");

		FakeHooks clearHooks = new FakeHooks();
		ActionCore clearCore = new ActionCore(clearHooks);
		FakeActor exit = actor(30);
		check(clearCore.input(exit, ActionRuntimeApi.AIM_INPUT, true) == ActionStartResult.SUCCESS,
				"aim before exit");
		check(!clearCore.interrupt(exit, ActionInterruptReason.HUNTING_DEACTIVATED),
				"manual exit with no action");
		check(!clearCore.isAiming(exit), "manual exit clears aiming");
		check(!clearCore.inputHeld(exit.uuid(), ActionRuntimeApi.AIM_INPUT), "manual exit clears held input");
		check(!exit.syncs.get(exit.syncs.size() - 1).isAiming()
				&& !exit.syncs.get(exit.syncs.size() - 1).isActive(), "manual exit syncs idle");
		check(clearCore.input(exit, ActionRuntimeApi.AIM_INPUT, true) == ActionStartResult.SUCCESS,
				"aim before weapon change");
		check(clearCore.clear(exit, ActionInterruptReason.INVALID_WEAPON), "weapon change clear returns true");
		check(!clearCore.isAiming(exit), "weapon change clears aiming");
		check(!exit.syncs.get(exit.syncs.size() - 1).isAiming(), "weapon change syncs clear");
		check(clearCore.input(exit, ActionRuntimeApi.AIM_INPUT, true) == ActionStartResult.SUCCESS,
				"aim before stop");
		clearCore.clearAll(ActionInterruptReason.SERVER_STOPPING);
		check(!clearCore.isAiming(exit), "stop clears aiming");
		check(!exit.syncs.get(exit.syncs.size() - 1).isAiming(), "stop syncs clear");
	}

	private static void ticks(ActionCore core, int count) {
		for (int index = 0; index < count; index++) {
			core.tick("level");
		}
	}

	// 验证 ActionContext 构造默认值, 必填校验与只读访问
	private static void testActionContextPublicApi() {
		MoveDefinition move = MoveRegistry.INSTANCE.snapshot().move(MOD_COOLDOWN).orElseThrow();
		RuleValues values = new RuleValues(SWORD, 2, Map.of(ENERGY, 5.0D), Map.of(), Map.of());
		ModifierSnapshot snapshot = ModifierApi.snapshot(List.of(new ModifierEntry(ActionStats.COOLDOWN,
				ModifierStage.FLAT, 4.0D, 0)));
		LivingEntity actor = null;
		ItemStack weapon = null;
		ResourceLocation input = ActionRuntimeApi.AIM_INPUT;
		ActionContext defaults = new ActionContext(actor, weapon, MOD_COOLDOWN, move, values, 41L);
		check(defaults.getActor() == null && defaults.getWeapon() == null, "context nullable actor and weapon");
		check(MOD_COOLDOWN.equals(defaults.getMoveId()) && defaults.getDefinition() == move,
				"context identity fields");
		check(defaults.getValues() == values && defaults.getInstanceId() == 41L, "context values and instance id");
		check(defaults.getInputId() == null, "six-arg context defaults input id");
		check(defaults.getModifiers() != null
				&& defaults.getModifiers().evaluate(ActionStats.COOLDOWN, 2.0D) == 2.0D,
				"six-arg context default empty modifiers");
		ActionContext modified = new ActionContext(actor, weapon, MOD_COOLDOWN, move, values, 42L, snapshot);
		check(modified.getActor() == null && modified.getWeapon() == null, "seven-arg nullable fields");
		check(MOD_COOLDOWN.equals(modified.getMoveId()) && modified.getDefinition() == move
				&& modified.getValues() == values && modified.getInstanceId() == 42L, "seven-arg getters");
		check(modified.getModifiers() == snapshot, "seven-arg keeps supplied snapshot");
		check(modified.getModifiers().evaluate(ActionStats.COOLDOWN, 2.0D) == 6.0D, "supplied snapshot evaluates");
		check(modified.getInputId() == null, "seven-arg context defaults input id");
		ActionContext sourced = new ActionContext(actor, weapon, MOD_COOLDOWN, move, values, 43L, snapshot, input);
		check(sourced.getActor() == null && sourced.getWeapon() == null, "eight-arg nullable fields");
		check(MOD_COOLDOWN.equals(sourced.getMoveId()) && sourced.getDefinition() == move
				&& sourced.getValues() == values && sourced.getInstanceId() == 43L, "eight-arg getters");
		check(sourced.getModifiers() == snapshot, "eight-arg keeps supplied snapshot");
		check(input.equals(sourced.getInputId()), "eight-arg keeps source input");
		ActionContext unsourced = new ActionContext(actor, weapon, MOD_COOLDOWN, move, values, 44L, snapshot, null);
		check(unsourced.getInputId() == null, "eight-arg accepts null source input");
		expectMissing("moveId", () -> {
			new ActionContext(actor, weapon, null, move, values, 50L);
		});
		expectMissing("definition", () -> {
			new ActionContext(actor, weapon, MOD_COOLDOWN, null, values, 51L);
		});
		expectMissing("values", () -> {
			new ActionContext(actor, weapon, MOD_COOLDOWN, move, null, 52L);
		});
		expectMissing("modifiers", () -> {
			new ActionContext(actor, weapon, MOD_COOLDOWN, move, values, 53L, null);
		});
	}

	// 确认缺失的必填字段由构造器准确指出
	private static void expectMissing(String field, Runnable construct) {
		try {
			construct.run();
		} catch (NullPointerException expected) {
			check(field.equals(expected.getMessage()), "wrong missing field: " + field);
			return;
		}
		throw new AssertionError("accepted missing field: " + field);
	}

	private static FakeActor actor(int entityId) {
		return new FakeActor(new UUID(entityId, 0L), entityId + 100, true, WEAPON, "level");
	}

	private static class FakeActor implements ActionCore.ActorHandle {
		private final UUID uuid;
		private final int entityId;
		@Getter
		private final boolean player;
		private final ResourceLocation attackerId;
		private final Object levelKey;
		private final List<ActionSnapshot> syncs = new ArrayList<>();
		private ActionStartResult startFailure;
		private ActionInterruptReason invalidationReason;

		// 创建无实体的测试持有者
		private FakeActor(UUID uuid, int entityId, boolean player, ResourceLocation attackerId, Object levelKey) {
			this.uuid = uuid;
			this.entityId = entityId;
			this.player = player;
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
		@Nullable
		public LivingEntity entity() {
			return null;
		}

		@Override
		@Nullable
		public ItemStack weapon() {
			return null;
		}

		@Override
		@Nullable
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
		public ActionInterruptReason invalidationReason(@Nullable ItemStack weapon) {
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
		private static final Method MATCHES = conditionMatches();
		private final List<String> events = new ArrayList<>();
		private final List<String> triggers = new ArrayList<>();
		private final List<String> modeLogs = new ArrayList<>();
		private final List<ActionContext> contexts = new ArrayList<>();
		private final List<ActionInterruptReason> interruptedReasons = new ArrayList<>();
		private final List<ModifierEntry> modifiers = new ArrayList<>();
		private final Set<UUID> activeWindows = new HashSet<>();
		private Map<ResourceLocation, Double> meterValues = Map.of();
		private Map<ResourceLocation, Integer> levels = Map.of();
		private List<ResourceLocation> moveIds = List.of();
		private @Nullable ResourceLocation initialMode;
		private int hitStopReturn;
		private int tickAttackCount;
		private int clearWindowsCount;
		private int endAttackCount;
		private int endedCount;
		private int interruptedCount;
		private boolean windowDuringAttackOk = true;
		private boolean cancelStart;
		private Runnable onActionEnd;

		private static Method conditionMatches() {
			try {
				Method method = Condition.class.getDeclaredMethod("matches", RuleContext.class);
				method.setAccessible(true);
				return method;
			} catch (ReflectiveOperationException exception) {
				throw new ExceptionInInitializerError(exception);
			}
		}

		@Override
		@Nullable
		public MoveDefinition findMove(ResourceLocation id) {
			return MoveRegistry.INSTANCE.snapshot().move(id).orElse(null);
		}

		@Override
		public MoveDefinition selectVariant(MoveDefinition move, RuleContext context) {
			return move;
		}

		@Override
		public void updateWindows(ActionCore.ActorHandle actor, MoveDefinition move, int tick) {
			activeWindows.add(actor.uuid());
		}

		@Override
		public void clearWindows(ActionCore.ActorHandle actor) {
			clearWindowsCount++;
			activeWindows.remove(actor.uuid());
		}

		@Override
		public int tickAttack(ActionCore.ActorHandle actor, MoveDefinition move, AttackSegmentRuntime runtime,
				int tick, RuleValues values) {
			tickAttackCount++;
			if (!activeWindows.contains(actor.uuid())) {
				windowDuringAttackOk = false;
			}
			int result = hitStopReturn;
			hitStopReturn = 0;
			return result;
		}

		@Override
		public void endAttack(AttackSegmentRuntime runtime) {
			endAttackCount++;
		}

		@Override
		public boolean preStart(ActionContext context, ActionSnapshot snapshot) {
			contexts.add(context);
			events.add("pre");
			return !cancelStart;
		}

		@Override
		public void started(ActionContext context, ActionSnapshot snapshot) {
			contexts.add(context);
			events.add("started");
		}

		@Override
		public void phaseChanged(ActionContext context, ActionPhase previous, ActionPhase phase,
				ActionSnapshot snapshot) {
			events.add("phase:" + previous + ">" + phase);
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
		@Nullable
		public ResourceLocation initialMode(ActionCore.ActorHandle actor) {
			return initialMode;
		}

		@Override
		public List<ModifierEntry> modifiers(ActionCore.ActorHandle actor) {
			return List.copyOf(modifiers);
		}

		@Override
		public boolean testCondition(Condition condition, RuleContext context) {
			try {
				return (Boolean) MATCHES.invoke(condition, context);
			} catch (ReflectiveOperationException exception) {
				throw new AssertionError(exception);
			}
		}

		@Override
		public void branchTriggered(ActionContext context, ResourceLocation targetMove, RuleValues values) {
			triggers.add("branch:" + context.getMoveId() + ">" + targetMove);
		}

		@Override
		public void modeChanged(ActionContext context, @Nullable ResourceLocation previous,
				ResourceLocation target, RuleValues values) {
			modeLogs.add("mode:" + previous + ">" + target + ":" + context.getMoveId());
		}

		@Override
		public void actionStart(ActionContext context) {
			triggers.add("start:" + context.getMoveId());
		}

		@Override
		public void actionEnd(ActionContext context) {
			triggers.add("end:" + context.getMoveId());
		}

		@Override
		public void actionEnd(ActionContext context, RuleValues values) {
			actionEnd(context);
			Runnable callback = onActionEnd;
			onActionEnd = null;
			if (callback != null) {
				callback.run();
			}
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
		return ResourceLocation.fromNamespaceAndPath("test_flow", path);
	}

	private static void check(boolean ok, String label) {
		if (!ok) {
			throw new AssertionError(label);
		}
		checks++;
	}
}