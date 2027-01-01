package dev.celestiacraft.motion_value.api.action;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class QuickUseTest {
	private static int checks;

	public static void main(String[] args) {
		testValidation();
		testFoodCountdownInPlace();
		testBowlAndBottleReturnWithFullInventory();
		testMovedQuantityHungerAndMode();
		testExitAndDeathCleanup();
		testForgeEvents();
		testThrowableInstantAndRestore();
		testThrowableFailureAndException();
		testThrowableInventoryChanged();
		System.out.println("QuickUse checks passed: " + checks);
	}

	// 校验参数, 类型, 冷却, 饥饿与模式拦截
	private static void testValidation() {
		QuickUseEngine<FakePlayer, FakeStack> engine = createEngine(new FakeHost());
		FakePlayer player = new FakePlayer();
		player.selected = 5;
		check(!engine.use(null, 0), "null player");
		check(!engine.use(player, -1) && !engine.use(player, 9), "slot range");
		check(!engine.use(player, 0), "empty slot");
		FakeStack sword = new FakeStack("sword", QuickUseEngine.Kind.NONE, 1);
		FakeStack shield = new FakeStack("shield_item", QuickUseEngine.Kind.NONE, 1);
		FakeStack block = new FakeStack("stone_block", QuickUseEngine.Kind.NONE, 1);
		player.slots[1] = sword;
		player.slots[2] = shield;
		player.slots[3] = block;
		check(!engine.use(player, 1) && !engine.use(player, 2) && !engine.use(player, 3),
				"unsupported tools, shields and blocks rejected");
		check(player.beginCount == 0 && player.useOffhandCount == 0, "rejected before hooks");
		FakeStack bread = new FakeStack("bread", QuickUseEngine.Kind.FOOD, 1);
		player.slots[4] = bread;
		player.cooldowns.add("bread");
		check(!engine.use(player, 4), "cooldown rejects");
		player.cooldowns.clear();
		player.hungry = false;
		check(!engine.use(player, 4), "hunger check rejects food");
		player.hungry = true;
		player.available = false;
		check(!engine.use(player, 4), "inactive mode rejects");
		player.available = true;
		player.using = true;
		check(!engine.use(player, 4), "already using rejects");
		player.using = false;
		check(player.beginCount == 0 && player.slots[4] == bread && player.offhand == FakeStack.EMPTY,
				"reject leaves inventory untouched");
		check(player.selected == 5 && player.syncs == 0 && !engine.active(player),
				"reject leaves no runtime state");
		FakeStack snowball = new FakeStack("snowball", QuickUseEngine.Kind.THROWABLE, 1);
		player.slots[5] = snowball;
		player.beginDuration = 2;
		check(engine.use(player, 4), "food starts session");
		check(!engine.use(player, 5), "active session blocks second quick use");
		check(player.useOffhandCount == 0 && player.slots[5] == snowball && player.offhand == FakeStack.EMPTY,
				"blocked throwable untouched");
		engine.stop(player);
	}

	// 验证食物原槽倒计时, 到期原地扣减且不动副手
	private static void testFoodCountdownInPlace() {
		FakeHost host = new FakeHost();
		QuickUseEngine<FakePlayer, FakeStack> engine = createEngine(host);
		FakePlayer player = new FakePlayer();
		player.selected = 6;
		FakeStack parked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		player.offhand = parked;
		FakeStack bread = new FakeStack("bread", QuickUseEngine.Kind.FOOD, 2);
		player.slots[3] = bread;
		player.beginDuration = 3;
		check(engine.use(player, 3), "food starts");
		check(player.slots[3] == bread && bread.count == 2, "food stays in original slot");
		check(player.offhand == parked && player.selected == 6, "offhand and selection unchanged");
		check(engine.active(player) && player.startingDuringBegin, "start hook allowed synchronously");
		check(!engine.starting(player, bread), "start allowance ends after hook");
		check(player.beginCount == 1 && player.finishCount == 0 && player.useOffhandCount == 0,
				"countdown starts without offhand use");
		engine.tick(player);
		check(player.useTicks.equals(List.of(3)) && player.finishCount == 0 && engine.active(player),
				"first countdown tick");
		engine.tick(player);
		check(player.useTicks.equals(List.of(3, 2)) && player.finishCount == 0 && engine.active(player),
				"second countdown tick");
		engine.tick(player);
		check(player.useTicks.equals(List.of(3, 2, 1)) && player.finishCount == 1 && player.lastFinishRemaining == 0,
				"third tick finishes item");
		check(player.slots[3] == bread && bread.count == 1 && player.offhand == parked,
				"remainder remains in original slot");
		check(!engine.active(player) && player.returned.isEmpty() && player.dropped.isEmpty(),
				"no extra stacks after finish");
		int syncs = player.syncs;
		engine.tick(player);
		check(player.finishCount == 1 && player.syncs == syncs, "finished session tick is noop");
	}

	// 验证碗与瓶容器返还以及满背包仍不丢失
	private static void testBowlAndBottleReturnWithFullInventory() {
		QuickUseEngine<FakePlayer, FakeStack> engine = createEngine(new FakeHost());
		FakePlayer bowlPlayer = new FakePlayer();
		FakeStack bowlParked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		bowlPlayer.offhand = bowlParked;
		FakeStack stew = new FakeStack("stew", QuickUseEngine.Kind.FOOD, 1);
		stew.bowlRemainder = true;
		bowlPlayer.slots[4] = stew;
		bowlPlayer.beginDuration = 1;
		check(engine.use(bowlPlayer, 4), "bowl food starts");
		engine.tick(bowlPlayer);
		check(bowlPlayer.slots[4] != stew && bowlPlayer.slots[4].name.equals("bowl")
				&& bowlPlayer.slots[4].count == 1, "bowl returned to original slot");
		check(stew.count == 0 && bowlPlayer.offhand == bowlParked, "stew consumed, offhand unchanged");
		check(bowlPlayer.returned.isEmpty() && bowlPlayer.dropped.isEmpty(), "bowl handled once");
		FakePlayer potionPlayer = new FakePlayer();
		potionPlayer.fullInventory = true;
		FakeStack potionParked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		potionPlayer.offhand = potionParked;
		FakeStack potion = new FakeStack("potion", QuickUseEngine.Kind.POTION, 1);
		potionPlayer.slots[0] = potion;
		potionPlayer.beginDuration = 1;
		check(engine.use(potionPlayer, 0), "potion starts");
		engine.tick(potionPlayer);
		check(potionPlayer.slots[0].name.equals("glass_bottle") && potionPlayer.slots[0].count == 1,
				"glass bottle returned to original slot");
		check(potion.count == 0 && potionPlayer.offhand == potionParked, "potion consumed, offhand unchanged");
		check(potionPlayer.returned.isEmpty() && potionPlayer.dropped.isEmpty(),
				"bottle placed in slot even with full inventory");
		FakePlayer moved = new FakePlayer();
		moved.fullInventory = true;
		FakeStack movedParked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		moved.offhand = movedParked;
		FakeStack movedPotion = new FakeStack("potion", QuickUseEngine.Kind.POTION, 1);
		moved.slots[1] = movedPotion;
		FakeStack replacement = new FakeStack("apple", QuickUseEngine.Kind.FOOD, 1);
		moved.replaceSlotDuringFinish = replacement;
		moved.beginDuration = 1;
		check(engine.use(moved, 1), "potion starts for moved slot finish");
		engine.tick(moved);
		check(moved.slots[1] == replacement, "external slot replacement preserved");
		check(moved.dropped.size() == 1 && moved.dropped.get(0).name.equals("glass_bottle"),
				"bottle dropped when slot replaced and inventory full");
		check(moved.returned.isEmpty() && moved.offhand == movedParked, "no old stack added");
	}

	// 验证移动热栏, 数量变化, 饥饿与模式失效都会取消
	private static void testMovedQuantityHungerAndMode() {
		QuickUseEngine<FakePlayer, FakeStack> engine = createEngine(new FakeHost());
		FakePlayer moved = new FakePlayer();
		FakeStack movedParked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		moved.offhand = movedParked;
		FakeStack movedBread = new FakeStack("bread", QuickUseEngine.Kind.FOOD, 2);
		moved.slots[3] = movedBread;
		FakeStack apple = new FakeStack("apple", QuickUseEngine.Kind.FOOD, 1);
		moved.beginDuration = 3;
		check(engine.use(moved, 3), "moved food starts");
		moved.slots[4] = movedBread;
		moved.slots[3] = apple;
		engine.tick(moved);
		check(!engine.active(moved) && moved.finishCount == 0 && moved.stopCount == 1,
				"moved hotbar item cancels countdown");
		check(moved.slots[4] == movedBread && movedBread.count == 2 && moved.slots[3] == apple,
				"moved item stays where player put it");
		check(moved.offhand == movedParked && moved.returned.isEmpty() && moved.dropped.isEmpty(),
				"moving item does not add old stack");
		int stops = moved.stopCount;
		engine.tick(moved);
		check(moved.stopCount == stops, "cleared session no longer ticks");
		FakePlayer changed = new FakePlayer();
		FakeStack changedParked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		changed.offhand = changedParked;
		FakeStack changedBread = new FakeStack("bread", QuickUseEngine.Kind.FOOD, 2);
		changed.slots[2] = changedBread;
		changed.beginDuration = 3;
		check(engine.use(changed, 2), "quantity test starts");
		changedBread.count = 1;
		engine.tick(changed);
		check(!engine.active(changed) && changed.finishCount == 0 && changed.stopCount == 1,
				"quantity change cancels without finish");
		check(changed.slots[2] == changedBread && changedBread.count == 1 && changed.offhand == changedParked,
				"changed stack untouched");
		check(changed.returned.isEmpty() && changed.dropped.isEmpty(), "quantity cancel adds nothing");
		FakePlayer tagged = new FakePlayer();
		FakeStack taggedParked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		tagged.offhand = taggedParked;
		FakeStack taggedBread = new FakeStack("bread", QuickUseEngine.Kind.FOOD, 2);
		tagged.slots[2] = taggedBread;
		tagged.beginDuration = 3;
		check(engine.use(tagged, 2), "tag test starts");
		taggedBread.tag = "changed";
		engine.tick(tagged);
		check(!engine.active(tagged) && tagged.finishCount == 0 && tagged.stopCount == 1,
				"tag change cancels without finish");
		check(tagged.slots[2] == taggedBread && taggedBread.count == 2 && taggedBread.tag.equals("changed")
				&& tagged.offhand == taggedParked, "tagged stack kept in place");
		FakePlayer hungry = new FakePlayer();
		FakeStack hungryParked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		hungry.offhand = hungryParked;
		FakeStack hungryBread = new FakeStack("bread", QuickUseEngine.Kind.FOOD, 1);
		hungry.slots[1] = hungryBread;
		hungry.beginDuration = 3;
		check(engine.use(hungry, 1), "hunger test starts");
		hungry.hungry = false;
		engine.tick(hungry);
		check(!engine.active(hungry) && hungry.finishCount == 0 && hungry.stopCount == 1,
				"hunger loss cancels without finish");
		check(hungry.slots[1] == hungryBread && hungryBread.count == 1 && hungry.offhand == hungryParked,
				"hunger cancel keeps item");
		FakePlayer inactive = new FakePlayer();
		FakeStack inactiveParked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		inactive.offhand = inactiveParked;
		FakeStack inactiveBread = new FakeStack("bread", QuickUseEngine.Kind.FOOD, 2);
		inactive.slots[2] = inactiveBread;
		inactive.beginDuration = 3;
		check(engine.use(inactive, 2), "mode test starts");
		inactive.available = false;
		engine.tick(inactive);
		check(!engine.active(inactive) && inactive.finishCount == 0 && inactive.stopCount == 1,
				"mode loss cancels without finish");
		check(inactive.slots[2] == inactiveBread && inactiveBread.count == 2
				&& inactive.offhand == inactiveParked, "mode cancel keeps stack");
	}

	// 验证退出与死亡清理不复制已不在场的旧栈
	private static void testExitAndDeathCleanup() {
		QuickUseEngine<FakePlayer, FakeStack> engine = createEngine(new FakeHost());
		FakePlayer exit = new FakePlayer();
		FakeStack exitParked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		exit.offhand = exitParked;
		FakeStack exitBread = new FakeStack("bread", QuickUseEngine.Kind.FOOD, 2);
		exit.slots[3] = exitBread;
		exit.beginDuration = 5;
		check(engine.use(exit, 3), "exit test starts");
		engine.stop(exit);
		check(!engine.active(exit) && exit.finishCount == 0 && exit.stopCount == 1,
				"exit stops countdown without finishing");
		check(exit.lastStopStack == exitBread && exit.lastStopRemaining == 5, "stop hook receives stack");
		check(exit.slots[3] == exitBread && exitBread.count == 2 && exit.offhand == exitParked,
				"exit leaves item and offhand in place");
		check(exit.returned.isEmpty() && exit.dropped.isEmpty(), "exit adds no stacks");
		FakePlayer dead = new FakePlayer();
		FakeStack deadParked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		dead.offhand = deadParked;
		FakeStack deadBread = new FakeStack("bread", QuickUseEngine.Kind.FOOD, 2);
		dead.slots[2] = deadBread;
		dead.beginDuration = 5;
		check(engine.use(dead, 2), "death test starts");
		for (int index = 0; index < dead.slots.length; index++) {
			dead.slots[index] = FakeStack.EMPTY;
		}
		dead.offhand = FakeStack.EMPTY;
		engine.stop(dead);
		check(!engine.active(dead) && dead.finishCount == 0 && dead.stopCount == 1, "death cleanup stops");
		check(dead.slots[2] == FakeStack.EMPTY && dead.offhand == FakeStack.EMPTY, "death inventory stays empty");
		check(dead.returned.isEmpty() && dead.dropped.isEmpty(), "death cleanup adds no old stacks");
		check(deadBread.count == 2 && deadParked.count == 1, "detached stacks remain detached");
		FakePlayer movedDead = new FakePlayer();
		FakeStack movedDeadParked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		movedDead.offhand = movedDeadParked;
		FakeStack movedDeadBread = new FakeStack("bread", QuickUseEngine.Kind.FOOD, 1);
		movedDead.slots[5] = movedDeadBread;
		movedDead.beginDuration = 4;
		check(engine.use(movedDead, 5), "moved death test starts");
		movedDead.slots[6] = movedDeadBread;
		movedDead.slots[5] = FakeStack.EMPTY;
		engine.stop(movedDead);
		check(movedDead.slots[6] == movedDeadBread && movedDeadBread.count == 1, "moved item not duplicated");
		check(movedDead.slots[5] == FakeStack.EMPTY && movedDead.returned.isEmpty() && movedDead.dropped.isEmpty(),
				"cleanup after move adds nothing");
	}

	// 验证开始取消, 时长改写, tick 取消与完成结果改写
	private static void testForgeEvents() {
		QuickUseEngine<FakePlayer, FakeStack> engine = createEngine(new FakeHost());
		FakePlayer canceled = new FakePlayer();
		FakeStack canceledParked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		canceled.offhand = canceledParked;
		FakeStack canceledBread = new FakeStack("bread", QuickUseEngine.Kind.FOOD, 1);
		canceled.slots[2] = canceledBread;
		canceled.beginDuration = 3;
		canceled.cancelBegin = true;
		check(!engine.use(canceled, 2), "canceled start fails");
		check(canceled.startingDuringBegin && !engine.active(canceled) && canceled.finishCount == 0
				&& canceled.stopCount == 0, "canceled start leaves no state");
		check(canceled.slots[2] == canceledBread && canceledBread.count == 1
				&& canceled.offhand == canceledParked, "canceled start untouched");
		FakePlayer duration = new FakePlayer();
		FakeStack durationParked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		duration.offhand = durationParked;
		FakeStack durationBread = new FakeStack("bread", QuickUseEngine.Kind.FOOD, 1);
		duration.slots[1] = durationBread;
		duration.beginDuration = 2;
		check(engine.use(duration, 1), "duration override starts");
		engine.tick(duration);
		check(duration.useTicks.equals(List.of(2)) && engine.active(duration), "duration two first tick");
		engine.tick(duration);
		check(duration.useTicks.equals(List.of(2, 1)) && duration.finishCount == 1
				&& duration.slots[1] == FakeStack.EMPTY, "duration two finishes in two ticks");
		FakePlayer tickCancel = new FakePlayer();
		FakeStack tickParked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		tickCancel.offhand = tickParked;
		FakeStack tickBread = new FakeStack("bread", QuickUseEngine.Kind.FOOD, 1);
		tickCancel.slots[2] = tickBread;
		tickCancel.beginDuration = 3;
		tickCancel.tickOverride = -1;
		check(engine.use(tickCancel, 2), "tick cancel starts");
		engine.tick(tickCancel);
		check(!engine.active(tickCancel) && tickCancel.finishCount == 0 && tickCancel.stopCount == 1
				&& tickCancel.lastStopRemaining == 3, "tick cancel aborts with remaining");
		check(tickCancel.slots[2] == tickBread && tickBread.count == 1 && tickCancel.offhand == tickParked,
				"tick cancel keeps stack");
		FakePlayer replace = new FakePlayer();
		FakeStack replaceParked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		replace.offhand = replaceParked;
		FakeStack replaceBread = new FakeStack("bread", QuickUseEngine.Kind.FOOD, 1);
		replace.slots[1] = replaceBread;
		FakeStack override = new FakeStack("special_result", QuickUseEngine.Kind.NONE, 1);
		replace.finishResultOverride = override;
		replace.beginDuration = 1;
		check(engine.use(replace, 1), "finish override starts");
		engine.tick(replace);
		check(replace.slots[1] == override && replace.offhand == replaceParked,
				"forge finish result replaces slot stack");
		check(replace.returned.isEmpty() && replace.dropped.isEmpty(), "finish override adds no duplicate");
	}

	// 验证投掷物仅瞬间借手并正确返还与扣减
	private static void testThrowableInstantAndRestore() {
		QuickUseEngine<FakePlayer, FakeStack> engine = createEngine(new FakeHost());
		FakePlayer player = new FakePlayer();
		player.selected = 7;
		FakeStack parked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		player.offhand = parked;
		FakeStack snowball = new FakeStack("snowball", QuickUseEngine.Kind.THROWABLE, 3);
		player.slots[8] = snowball;
		check(engine.use(player, 8), "throwable consumed");
		check(player.observedOffhand == snowball && player.observedSlotDuringUse == parked,
				"throwable borrows offhand only during use");
		check(player.offhand == parked && player.slots[8] == snowball && snowball.count == 2,
				"throwable restored and decremented");
		check(player.selected == 7 && !engine.active(player) && player.finishCount == 0
				&& player.stopCount == 0, "throwable has no persistent session");
		check(player.returned.isEmpty() && player.dropped.isEmpty(), "throwable leaves no extra stacks");
		FakePlayer last = new FakePlayer();
		FakeStack lastParked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		last.offhand = lastParked;
		FakeStack single = new FakeStack("snowball", QuickUseEngine.Kind.THROWABLE, 1);
		last.slots[8] = single;
		check(engine.use(last, 8), "last throwable consumed");
		check(last.slots[8] == FakeStack.EMPTY && single.count == 0 && last.offhand == lastParked,
				"last throwable empties slot and restores offhand");
		check(last.returned.isEmpty() && last.dropped.isEmpty(), "last throwable adds no copy");
		FakePlayer emptyOff = new FakePlayer();
		FakeStack pearl = new FakeStack("ender_pearl", QuickUseEngine.Kind.THROWABLE, 2);
		emptyOff.slots[0] = pearl;
		check(engine.use(emptyOff, 0), "throwable with empty offhand");
		check(emptyOff.offhand == FakeStack.EMPTY && emptyOff.slots[0] == pearl && pearl.count == 1,
				"empty offhand stays empty");
		FakePlayer override = new FakePlayer();
		FakeStack overrideParked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		override.offhand = overrideParked;
		FakeStack overrideBall = new FakeStack("snowball", QuickUseEngine.Kind.THROWABLE, 2);
		override.slots[3] = overrideBall;
		FakeStack special = new FakeStack("special_outcome", QuickUseEngine.Kind.NONE, 1);
		override.useOutcomeOverride = special;
		check(engine.use(override, 3), "returned result object accepted");
		check(override.slots[3] == special && overrideBall.count == 2 && override.offhand == overrideParked,
				"returned outcome placed in slot");
		check(override.returned.isEmpty() && override.dropped.isEmpty(), "returned outcome adds no extra stack");
	}

	// 验证投掷物失败返回与异常都会还原
	private static void testThrowableFailureAndException() {
		QuickUseEngine<FakePlayer, FakeStack> engine = createEngine(new FakeHost());
		FakePlayer failed = new FakePlayer();
		FakeStack failedParked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		failed.offhand = failedParked;
		FakeStack failedBall = new FakeStack("snowball", QuickUseEngine.Kind.THROWABLE, 3);
		failed.slots[4] = failedBall;
		failed.nextUseConsumed = false;
		check(!engine.use(failed, 4), "failed use returns false");
		check(failed.observedOffhand == failedBall && failed.observedSlotDuringUse == failedParked,
				"failed use still borrowed synchronously");
		check(failed.slots[4] == failedBall && failedBall.count == 3 && failed.offhand == failedParked,
				"failed use restores original stack");
		check(failed.returned.isEmpty() && failed.dropped.isEmpty(), "failed use adds nothing");
		FakePlayer broken = new FakePlayer();
		FakeStack brokenParked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		broken.offhand = brokenParked;
		FakeStack brokenBall = new FakeStack("snowball", QuickUseEngine.Kind.THROWABLE, 3);
		broken.slots[6] = brokenBall;
		broken.throwOnUse = true;
		boolean thrown = false;
		try {
			engine.use(broken, 6);
		} catch (IllegalStateException exception) {
			thrown = true;
		}
		check(thrown, "use exception propagates");
		check(broken.slots[6] == brokenBall && brokenBall.count == 3 && broken.offhand == brokenParked,
				"finally restores after exception");
		check(broken.returned.isEmpty() && broken.dropped.isEmpty(), "exception leaves no extra stacks");
		check(!engine.active(broken), "exception leaves no session");
	}

	// 验证使用途中槽位被搬动或清空时不会补回旧栈
	private static void testThrowableInventoryChanged() {
		QuickUseEngine<FakePlayer, FakeStack> engine = createEngine(new FakeHost());
		FakePlayer replaced = new FakePlayer();
		replaced.fullInventory = true;
		FakeStack replacedParked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		replaced.offhand = replacedParked;
		FakeStack replacedBall = new FakeStack("snowball", QuickUseEngine.Kind.THROWABLE, 3);
		replaced.slots[2] = replacedBall;
		FakeStack apple = new FakeStack("apple", QuickUseEngine.Kind.FOOD, 1);
		replaced.replaceSlotDuringUse = apple;
		check(engine.use(replaced, 2), "use outcome reported consumed");
		check(replaced.slots[2] == apple, "external replacement in slot preserved");
		check(replaced.offhand == FakeStack.EMPTY, "offhand cleared after removing borrowed item");
		check(replaced.dropped.size() == 1 && replaced.dropped.get(0) == replacedBall
				&& replacedBall.count == 2, "outcome dropped when inventory full");
		check(replaced.returned.isEmpty(), "old parked offhand not added back");
		FakePlayer dead = new FakePlayer();
		FakeStack deadParked = new FakeStack("shield", QuickUseEngine.Kind.NONE, 1);
		dead.offhand = deadParked;
		FakeStack deadBall = new FakeStack("snowball", QuickUseEngine.Kind.THROWABLE, 3);
		dead.slots[5] = deadBall;
		dead.clearDuringUse = true;
		check(engine.use(dead, 5), "death during use still consumes outcome");
		check(dead.slots[5] == FakeStack.EMPTY && dead.offhand == FakeStack.EMPTY,
				"death-cleared inventory stays empty");
		check(dead.returned.isEmpty() && dead.dropped.isEmpty(), "death during use adds no old stack");
		check(deadParked.count == 1 && deadBall.count == 3, "detached stacks stay detached");
	}

	// 构造绑定引擎的测试宿主
	private static QuickUseEngine<FakePlayer, FakeStack> createEngine(FakeHost host) {
		QuickUseEngine<FakePlayer, FakeStack> engine = new QuickUseEngine<>(host);
		host.engine = engine;
		return engine;
	}

	private static class FakeStack {
		private static final FakeStack EMPTY = new FakeStack("empty", QuickUseEngine.Kind.NONE, 0);
		private final String name;
		private final QuickUseEngine.Kind kind;
		private String tag;
		private int count;
		private boolean canEat = true;
		private boolean bowlRemainder;

		// 保存测试用物品名称, 类型与数量
		private FakeStack(String name, QuickUseEngine.Kind kind, int count) {
			this(name, kind, count, "");
		}

		// 保存带标签的测试用物品
		private FakeStack(String name, QuickUseEngine.Kind kind, int count, String tag) {
			this.name = name;
			this.kind = kind;
			this.count = count;
			this.tag = tag;
		}
	}

	private static class FakePlayer {
		private final UUID id = UUID.randomUUID();
		private final FakeStack[] slots = new FakeStack[9];
		private final Set<String> cooldowns = new HashSet<>();
		private final List<FakeStack> returned = new ArrayList<>();
		private final List<FakeStack> dropped = new ArrayList<>();
		private final List<Integer> useTicks = new ArrayList<>();
		private FakeStack offhand = FakeStack.EMPTY;
		private FakeStack lastStopStack;
		private FakeStack observedOffhand;
		private FakeStack observedSlotDuringUse;
		private FakeStack finishResultOverride;
		private FakeStack replaceSlotDuringFinish;
		private FakeStack replaceSlotDuringUse;
		private FakeStack useOutcomeOverride;
		private boolean available = true;
		private boolean using;
		private boolean hungry = true;
		private boolean fullInventory;
		private boolean cancelBegin;
		private boolean startingDuringBegin;
		private boolean nextUseConsumed = true;
		private boolean throwOnUse;
		private boolean clearDuringUse;
		private int selected;
		private int beginDuration = 3;
		private int tickOverride = Integer.MIN_VALUE;
		private int beginCount;
		private int finishCount;
		private int stopCount;
		private int useTickCount;
		private int useOffhandCount;
		private int lastFinishRemaining;
		private int lastStopRemaining;
		private int syncs;

		// 初始化九格快捷栏与副手
		private FakePlayer() {
			for (int index = 0; index < slots.length; index++) {
				slots[index] = FakeStack.EMPTY;
			}
		}
	}

	private static class FakeHost implements QuickUseEngine.Host<FakePlayer, FakeStack> {
		private QuickUseEngine<FakePlayer, FakeStack> engine;
		private int lastSlotIndex = -1;

		@Override
		public UUID id(FakePlayer player) {
			return player.id;
		}

		@Override
		public boolean available(FakePlayer player) {
			return player.available;
		}

		@Override
		public boolean usingItem(FakePlayer player) {
			return player.using;
		}

		@Override
		public boolean onCooldown(FakePlayer player, FakeStack stack) {
			return player.cooldowns.contains(stack.name);
		}

		@Override
		public QuickUseEngine.Kind kind(FakePlayer player, FakeStack stack) {
			if (stack == null || stack == FakeStack.EMPTY || stack.count <= 0) {
				return QuickUseEngine.Kind.NONE;
			}
			return stack.kind;
		}

		@Override
		public boolean canEat(FakePlayer player, FakeStack stack) {
			return stack.canEat && player.hungry;
		}

		@Override
		public FakeStack slot(FakePlayer player, int index) {
			return player.slots[index];
		}

		@Override
		public FakeStack copy(FakeStack stack) {
			return stack == null ? FakeStack.EMPTY : new FakeStack(stack.name, stack.kind, stack.count, stack.tag);
		}

		@Override
		public int count(FakeStack stack) {
			return stack == null ? 0 : stack.count;
		}

		@Override
		public boolean sameStack(FakeStack left, FakeStack right) {
			if (left == null || right == null || left == FakeStack.EMPTY || right == FakeStack.EMPTY) {
				return false;
			}
			return left.name.equals(right.name) && left.tag.equals(right.tag);
		}

		@Override
		public boolean sameIdentity(FakeStack left, FakeStack right) {
			return left == right;
		}

		@Override
		public FakeStack empty() {
			return FakeStack.EMPTY;
		}

		@Override
		public void setSlot(FakePlayer player, int index, FakeStack stack) {
			player.slots[index] = normalize(stack);
			lastSlotIndex = index;
		}

		@Override
		public void setOffhand(FakePlayer player, FakeStack stack) {
			player.offhand = normalize(stack);
		}

		@Override
		public void sync(FakePlayer player) {
			player.syncs++;
		}

		@Override
		public void giveBack(FakePlayer player, FakeStack stack) {
			if (stack == null || stack == FakeStack.EMPTY || stack.count <= 0) {
				return;
			}
			if (player.fullInventory) {
				player.dropped.add(stack);
				return;
			}
			player.returned.add(stack);
		}

		@Override
		public int beginUse(FakePlayer player, FakeStack stack) {
			player.beginCount++;
			if (engine != null) {
				player.startingDuringBegin = engine.starting(player, stack);
			}
			if (player.cancelBegin) {
				return 0;
			}
			return player.beginDuration;
		}

		@Override
		public int tickUse(FakePlayer player, FakeStack stack, int remaining) {
			if (player.tickOverride != Integer.MIN_VALUE) {
				return player.tickOverride;
			}
			return remaining;
		}

		@Override
		public void useTick(FakePlayer player, FakeStack stack, int remaining) {
			player.useTickCount++;
			player.useTicks.add(remaining);
		}

		@Override
		public FakeStack finishUse(FakePlayer player, int slot, FakeStack stack, int remaining) {
			player.finishCount++;
			player.lastFinishRemaining = remaining;
			stack.count--;
			FakeStack result;
			if (player.finishResultOverride != null) {
				result = player.finishResultOverride;
			} else if (stack.bowlRemainder) {
				result = new FakeStack("bowl", QuickUseEngine.Kind.NONE, 1);
			} else if (stack.kind == QuickUseEngine.Kind.POTION) {
				if (stack.count <= 0) {
					result = new FakeStack("glass_bottle", QuickUseEngine.Kind.NONE, 1);
				} else {
					FakeStack bottle = new FakeStack("glass_bottle", QuickUseEngine.Kind.NONE, 1);
					if (player.fullInventory) {
						player.dropped.add(bottle);
					} else {
						player.returned.add(bottle);
					}
					result = stack;
				}
			} else {
				result = stack;
			}
			if (player.replaceSlotDuringFinish != null) {
				player.slots[slot] = player.replaceSlotDuringFinish;
			}
			return normalize(result);
		}

		@Override
		public void stopUse(FakePlayer player, FakeStack stack, int remaining) {
			player.stopCount++;
			player.lastStopStack = stack;
			player.lastStopRemaining = remaining;
		}

		@Override
		public FakeStack offhand(FakePlayer player) {
			return player.offhand;
		}

		@Override
		public QuickUseEngine.UseOutcome<FakeStack> useOffhand(FakePlayer player) {
			player.useOffhandCount++;
			player.observedOffhand = player.offhand;
			player.observedSlotDuringUse = lastSlotIndex < 0 ? FakeStack.EMPTY : player.slots[lastSlotIndex];
			if (player.throwOnUse) {
				throw new IllegalStateException("use failure");
			}
			if (player.clearDuringUse) {
				for (int index = 0; index < player.slots.length; index++) {
					player.slots[index] = FakeStack.EMPTY;
				}
				player.offhand = FakeStack.EMPTY;
				return new QuickUseEngine.UseOutcome<>(true, FakeStack.EMPTY);
			}
			if (player.replaceSlotDuringUse != null && lastSlotIndex >= 0) {
				player.slots[lastSlotIndex] = player.replaceSlotDuringUse;
			}
			if (!player.nextUseConsumed) {
				return new QuickUseEngine.UseOutcome<>(false, player.offhand);
			}
			if (player.useOutcomeOverride != null) {
				return new QuickUseEngine.UseOutcome<>(true, player.useOutcomeOverride);
			}
			FakeStack held = player.offhand;
			if (held.kind == QuickUseEngine.Kind.THROWABLE && held.count > 0) {
				held.count--;
			}
			return new QuickUseEngine.UseOutcome<>(true, held);
		}

		// 把空数量物品统一折叠为空栈
		private static FakeStack normalize(FakeStack stack) {
			if (stack == null || stack == FakeStack.EMPTY || stack.count <= 0) {
				return FakeStack.EMPTY;
			}
			return stack;
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
		checks++;
	}
}