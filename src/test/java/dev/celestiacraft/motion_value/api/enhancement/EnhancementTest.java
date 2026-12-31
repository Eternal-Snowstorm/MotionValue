package dev.celestiacraft.motion_value.api.enhancement;

import dev.celestiacraft.motion_value.api.modifier.ModifierApi;
import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.modifier.ModifierSnapshot;
import dev.celestiacraft.motion_value.api.modifier.ModifierStage;
import dev.celestiacraft.motion_value.api.rule.Condition;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public class EnhancementTest {
	private static final ResourceLocation RESOURCE_GATE = id("resource_gate");
	private static final ResourceLocation ECHO = id("echo");
	private static final ResourceLocation ALWAYS_LEVEL = id("always_level");
	private static final ResourceLocation FOCUS_LEVEL = id("focus_level");
	private static final ResourceLocation FLAG_RESET = id("flag_reset");
	private static final ResourceLocation FLAG_KEEP = id("flag_keep");
	private static final ResourceLocation FLAG_EXTEND = id("flag_extend");
	private static final ResourceLocation FLAG_KEEPLIT = id("flag_keeplit");
	private static final ResourceLocation FLAG_PERMANENT = id("flag_permanent");
	private static final ResourceLocation FLAG_CANCEL = id("flag_cancel");
	private static final List<ResourceLocation> ALL_IDS = List.of(ECHO, ALWAYS_LEVEL, FOCUS_LEVEL,
			FLAG_RESET, FLAG_KEEP, FLAG_EXTEND, FLAG_KEEPLIT, FLAG_PERMANENT, FLAG_CANCEL);
	private static int checks;

	private static Method conditionMatches;
	private static RuleContext lastConditionContext;

	private static final EnhancementSession.ConditionTester TESTER = new EnhancementSession.ConditionTester() {
		@Override
		public boolean test(Condition condition, RuleContext context) {
			lastConditionContext = context;
			try {
				return ((Boolean) conditionMatches.invoke(condition, context)).booleanValue();
			} catch (ReflectiveOperationException exception) {
				throw new IllegalStateException(exception);
			}
		}
	};

	private static class Recorder implements Consumer<WeaponEnhancementEvents.EnhancementEvent> {
		private final List<WeaponEnhancementEvents.EnhancementEvent> events = new ArrayList<>();
		private Consumer<WeaponEnhancementEvents.EnhancementEvent> hook;

		@Override
		public void accept(WeaponEnhancementEvents.EnhancementEvent event) {
			events.add(event);
			if (hook != null) {
				hook.accept(event);
			}
		}

		private int count(Class<?> type) {
			int count = 0;
			for (WeaponEnhancementEvents.EnhancementEvent event : events) {
				if (type.isInstance(event)) {
					count++;
				}
			}
			return count;
		}

		private WeaponEnhancementEvents.EnhancementEvent last(Class<?> type) {
			for (int index = events.size() - 1; index >= 0; index--) {
				WeaponEnhancementEvents.EnhancementEvent event = events.get(index);
				if (type.isInstance(event)) {
					return event;
				}
			}
			return null;
		}

		private void clear() {
			events.clear();
		}
	}

	private static class SyncCounter implements Runnable {
		private int count;

		@Override
		public void run() {
			count++;
		}
	}

	private static class SessionFixture {
		private final EnhancementSession session;
		private final Recorder recorder;
		private final SyncCounter sync;

		// 保存测试会话及其事件与同步记录
		private SessionFixture(EnhancementSession session, Recorder recorder, SyncCounter sync) {
			this.session = session;
			this.recorder = recorder;
			this.sync = sync;
		}
	}

	public static void main(String[] args) throws Exception {
		conditionMatches = Condition.class.getDeclaredMethod("matches", RuleContext.class);
		conditionMatches.setAccessible(true);
		registerDefinitions();
		testDefinitionsAndRegistry();
		testConditionEntry();
		testLevelTransitionsAndEvents();
		testLevelCancelAndRewrite();
		testModifiersSnapshotAndExitRemoval();
		testFlagRefreshPoliciesAndExpiry();
		testFlagCancelAndEvents();
		testFocusMode();
		testTickWithoutTimedFlags();
		testSerializationMirror();
		System.out.println("Enhancement checks passed: " + checks);
	}

	private static void registerDefinitions() {
		WeaponEnhancementRegistry.register(LevelEnhancementDefinition.builder(ECHO, 3)
				.enterCondition(Condition.resource(RESOURCE_GATE, Condition.Comparison.GT, 10.0D))
				.focusMode(true)
				.levelModifiers(1,
						new ModifierEntry("attack", ModifierStage.FLAT, 10.0D, 0),
						new ModifierEntry("attack", ModifierStage.PERCENT, 0.10D, 0),
						new ModifierEntry("defense", ModifierStage.FINAL_MULTIPLIER, 2.0D, 0))
				.levelModifiers(2,
						new ModifierEntry("attack", ModifierStage.FLAT, 20.0D, 0),
						new ModifierEntry("attack", ModifierStage.PERCENT, 0.20D, 0))
				.levelModifiers(3,
						new ModifierEntry("attack", ModifierStage.FLAT, 30.0D, 0),
						new ModifierEntry("attack", ModifierStage.PERCENT, 0.30D, 0),
						new ModifierEntry("attack", ModifierStage.FLAT, Double.NaN, 0))
				.build());
		WeaponEnhancementRegistry.register(LevelEnhancementDefinition.builder(ALWAYS_LEVEL, 2)
				.levelModifiers(1, new ModifierEntry("attack", ModifierStage.FLAT, 5.0D, 0))
				.levelModifiers(2, new ModifierEntry("attack", ModifierStage.FLAT, 9.0D, 0))
				.build());
		WeaponEnhancementRegistry.register(LevelEnhancementDefinition.builder(FOCUS_LEVEL, 1)
				.focusMode(true)
				.levelModifiers(1, new ModifierEntry("power", ModifierStage.PERCENT, 0.50D, 0))
				.build());
		WeaponEnhancementRegistry.register(FlagEnhancementDefinition.builder(FLAG_RESET)
				.enterCondition(Condition.resource(RESOURCE_GATE, Condition.Comparison.GT, 5.0D))
				.focusMode(true)
				.duration(100)
				.refreshPolicy(FlagEnhancementDefinition.RefreshPolicy.RESET)
				.expireBehavior(FlagEnhancementDefinition.ExpireBehavior.EXTINGUISH)
				.build());
		WeaponEnhancementRegistry.register(FlagEnhancementDefinition.builder(FLAG_KEEP)
				.duration(100)
				.refreshPolicy(FlagEnhancementDefinition.RefreshPolicy.KEEP_REMAINING)
				.build());
		WeaponEnhancementRegistry.register(FlagEnhancementDefinition.builder(FLAG_EXTEND)
				.focusMode(true)
				.duration(100)
				.maxDuration(250)
				.refreshPolicy(FlagEnhancementDefinition.RefreshPolicy.EXTEND_TO_CAP)
				.expireBehavior(FlagEnhancementDefinition.ExpireBehavior.EXTINGUISH)
				.build());
		WeaponEnhancementRegistry.register(FlagEnhancementDefinition.builder(FLAG_KEEPLIT)
				.focusMode(true)
				.duration(10)
				.expireBehavior(FlagEnhancementDefinition.ExpireBehavior.KEEP_LIT)
				.build());
		WeaponEnhancementRegistry.register(FlagEnhancementDefinition.builder(FLAG_PERMANENT)
				.duration(0)
				.build());
		WeaponEnhancementRegistry.register(FlagEnhancementDefinition.builder(FLAG_CANCEL)
				.duration(50)
				.build());
	}

	private static void testDefinitionsAndRegistry() {
		check(WeaponEnhancementRegistry.getDefinition(ECHO) instanceof LevelEnhancementDefinition, "level definition lookup");
		check(WeaponEnhancementRegistry.getDefinition(FLAG_RESET) instanceof FlagEnhancementDefinition, "flag definition lookup");
		check(WeaponEnhancementRegistry.getDefinition(id("missing")) == null, "unknown definition lookup");
		expect(IllegalArgumentException.class, () -> {
			WeaponEnhancementRegistry.register(LevelEnhancementDefinition.builder(ECHO, 1).build());
		}, "duplicate definition");
		expect(IllegalArgumentException.class, () -> {
			LevelEnhancementDefinition.builder(id("bad_level"), 0);
		}, "non-positive max level");
		expect(IllegalArgumentException.class, () -> {
			LevelEnhancementDefinition.builder(id("bad_level"), 2).levelModifiers(3,
					new ModifierEntry("attack", ModifierStage.FLAT, 1.0D, 0));
		}, "modifier level out of range");
		LevelEnhancementDefinition emptyLevels = LevelEnhancementDefinition.builder(id("empty_levels"), 2).build();
		check(emptyLevels.getModifiers(0).isEmpty(), "zero level has no modifiers");
		check(emptyLevels.getModifiers(1).isEmpty(), "unspecified level has no modifiers");
		expect(IllegalArgumentException.class, () -> {
			emptyLevels.getModifiers(3);
		}, "modifier query out of range");
		expect(IllegalArgumentException.class, () -> {
			FlagEnhancementDefinition.builder(id("bad_flag")).duration(100).maxDuration(50).build();
		}, "flag max duration below duration");
		FlagEnhancementDefinition defaults = FlagEnhancementDefinition.builder(id("default_flag")).duration(40).build();
		check(defaults.getMaxDurationTicks() == 40, "flag default max equals duration");
		check(defaults.getRefreshPolicy() == FlagEnhancementDefinition.RefreshPolicy.RESET, "flag default refresh policy");
		check(defaults.getExpireBehavior() == FlagEnhancementDefinition.ExpireBehavior.EXTINGUISH, "flag default expire behavior");
		FlagEnhancementDefinition noTimer = FlagEnhancementDefinition.builder(id("no_timer")).duration(-5).build();
		check(noTimer.getDurationTicks() == -5 && noTimer.getMaxDurationTicks() == 0, "non-positive duration has no timer");
		check(WeaponEnhancementApi.supportsFocusMode(ECHO), "level focus capability");
		check(!WeaponEnhancementApi.supportsFocusMode(ALWAYS_LEVEL), "level without focus capability");
		check(!WeaponEnhancementApi.supportsFocusMode(id("missing")), "missing focus capability");
		check(WeaponEnhancementRegistry.getDefinition(ECHO).getType() == EnhancementDefinition.Type.LEVEL, "level type");
		check(WeaponEnhancementRegistry.getDefinition(FLAG_RESET).getType() == EnhancementDefinition.Type.FLAG, "flag type");
	}

	private static void testConditionEntry() {
		SessionFixture fixture = fixture(ECHO);
		EnhancementSession session = fixture.session;
		check(!session.isActive(ECHO), "initially inactive");
		check(!session.enterLevel(ECHO, 1, values(5.0D)), "condition below threshold rejects entry");
		check(!session.isActive(ECHO) && session.getLevel(ECHO) == 0, "rejected entry keeps state");
		check(fixture.sync.count == 0 && fixture.recorder.events.isEmpty(), "rejected entry has no events or sync");
		check(session.enterLevel(ECHO, 2, values(11.0D)), "condition satisfied enters");
		check(lastConditionContext.getValues().getResource(RESOURCE_GATE) == 11.0D, "rule values forwarded to condition");
		check(lastConditionContext.getCaster() == null && lastConditionContext.getTarget() == null, "rule context has no headless entities");
		check(session.getLevel(ECHO) == 2 && session.isActive(ECHO), "entered level applied");
		check(fixture.sync.count == 1, "entry marks sync once");
		check(fixture.recorder.count(WeaponEnhancementEvents.Entering.class) == 1, "Entering event posted");
		check(fixture.recorder.count(WeaponEnhancementEvents.Entered.class) == 1, "Entered event posted");
		check(fixture.recorder.count(WeaponEnhancementEvents.LevelChanging.class) == 1, "LevelChanging event posted");
		WeaponEnhancementEvents.Entering entering = (WeaponEnhancementEvents.Entering) fixture.recorder.last(WeaponEnhancementEvents.Entering.class);
		check(entering.getEnhancementId().equals(ECHO) && entering.getEnhancementType() == EnhancementDefinition.Type.LEVEL, "event metadata");
		check(entering.getContext().getPlayer() == null && entering.getContext().getWeapon() == null, "headless event context");
		check(session.setLevel(ECHO, 1), "active level change skips resource condition");
		check(session.getLevel(ECHO) == 1, "active level changed without rule values");
		SessionFixture fresh = fixture(ECHO);
		check(!fresh.session.setLevel(ECHO, 1), "setLevel from zero uses empty rule values and fails resource condition");
		check(fresh.sync.count == 0 && fresh.recorder.events.isEmpty(), "failed setLevel is silent");
		SessionFixture flagFixture = fixture(FLAG_RESET);
		check(!flagFixture.session.enterFlag(FLAG_RESET, values(5.0D)), "flag condition below threshold rejects lighting");
		check(flagFixture.sync.count == 0 && !flagFixture.session.isActive(FLAG_RESET), "rejected flag stays unlit");
		check(flagFixture.session.enterFlag(FLAG_RESET, values(6.0D)), "flag condition satisfied lights");
		check(flagFixture.session.getRemainingTicks(FLAG_RESET) == 100, "lit flag remaining set from duration");
		check(flagFixture.session.enterFlag(FLAG_RESET, RuleValues.EMPTY), "already lit flag refreshes without condition");
		check(flagFixture.recorder.count(WeaponEnhancementEvents.FlagRefreshed.class) == 1, "refresh event after relight");
		check(flagFixture.recorder.last(WeaponEnhancementEvents.FlagLit.class).getClass() == WeaponEnhancementEvents.FlagLit.class, "flag lit event");
	}

	private static void testLevelTransitionsAndEvents() {
		SessionFixture fixture = fixture(ALWAYS_LEVEL, FOCUS_LEVEL);
		EnhancementSession session = fixture.session;
		check(session.getActiveEnhancements().isEmpty(), "no active enhancements initially");
		check(session.enterLevel(ALWAYS_LEVEL, 1, RuleValues.EMPTY), "enter level one");
		check(session.getLevel(ALWAYS_LEVEL) == 1 && session.isActive(ALWAYS_LEVEL), "level one active");
		check(session.getActiveEnhancements().equals(List.of(ALWAYS_LEVEL)), "active list in binding order");
		check(fixture.sync.count == 1, "level entry sync count");
		WeaponEnhancementEvents.LevelChanged changed = (WeaponEnhancementEvents.LevelChanged) fixture.recorder.last(WeaponEnhancementEvents.LevelChanged.class);
		check(changed.getOldLevel() == 0 && changed.getNewLevel() == 1, "entry level change values");
		check(!session.enterLevel(ALWAYS_LEVEL, 1, RuleValues.EMPTY), "same level is no-op");
		check(fixture.sync.count == 1, "same level does not sync");
		fixture.recorder.clear();
		check(session.setLevel(ALWAYS_LEVEL, 2), "set level two");
		check(session.getLevel(ALWAYS_LEVEL) == 2, "level two stored");
		check(fixture.recorder.count(WeaponEnhancementEvents.Entered.class) == 0, "level change does not re-enter");
		check(fixture.recorder.count(WeaponEnhancementEvents.LevelChanged.class) == 1, "level change event posted");
		WeaponEnhancementEvents.LevelChanging changing = (WeaponEnhancementEvents.LevelChanging) fixture.recorder.last(WeaponEnhancementEvents.LevelChanging.class);
		check(changing.getOldLevel() == 1 && changing.getNewLevel() == 2, "level changing values");
		check(fixture.sync.count == 2, "level change sync count");
		fixture.recorder.clear();
		check(session.addLevel(ALWAYS_LEVEL, -5), "large negative delta exits through clamp");
		check(session.getLevel(ALWAYS_LEVEL) == 0 && !session.isActive(ALWAYS_LEVEL), "clamped to zero exits");
		check(fixture.recorder.count(WeaponEnhancementEvents.Exiting.class) == 1, "exit pre event posted");
		check(fixture.recorder.count(WeaponEnhancementEvents.Exited.class) == 1, "exit post event posted");
		check(fixture.recorder.count(WeaponEnhancementEvents.LevelChanged.class) == 1, "exit posts level changed");
		check(fixture.sync.count == 3, "exit sync count");
		check(session.addLevel(ALWAYS_LEVEL, 1), "add level from zero enters");
		check(session.addLevel(ALWAYS_LEVEL, 100), "add level clamps upward");
		check(session.getLevel(ALWAYS_LEVEL) == 2, "clamped to max level");
		check(!session.addLevel(ALWAYS_LEVEL, 0), "zero delta is no-op");
		check(session.setLevel(ALWAYS_LEVEL, -10), "negative set exits");
		check(session.getLevel(ALWAYS_LEVEL) == 0, "negative set clamped to zero");
		check(!session.exit(ALWAYS_LEVEL), "exit inactive is no-op");
		check(session.enterLevel(ALWAYS_LEVEL, 1, RuleValues.EMPTY), "re-enter for exit");
		check(session.exit(ALWAYS_LEVEL), "unified exit works for level type");
		check(!session.isActive(ALWAYS_LEVEL), "level exited by unified exit");
		expect(IllegalArgumentException.class, () -> {
			session.enterFlag(ALWAYS_LEVEL, RuleValues.EMPTY);
		}, "flag entry rejects level type");
		expect(IllegalArgumentException.class, () -> {
			session.enterLevel(FLAG_RESET, 1, RuleValues.EMPTY);
		}, "level entry rejects flag type");
		expect(IllegalArgumentException.class, () -> {
			session.enterLevel(id("missing"), 1, RuleValues.EMPTY);
		}, "unbound enhancement mutation rejected");
		check(!session.isActive(id("missing")) && session.getLevel(id("missing")) == 0, "missing queries default to inactive");
		expect(IllegalArgumentException.class, () -> {
			session.enterLevel(ALWAYS_LEVEL, 3, RuleValues.EMPTY);
		}, "level entry beyond max rejected");
	}

	private static void testLevelCancelAndRewrite() {
		SessionFixture fixture = fixture(ECHO);
		EnhancementSession session = fixture.session;
		fixture.recorder.hook = cancelOn(WeaponEnhancementEvents.Entering.class);
		check(!session.enterLevel(ECHO, 1, values(20.0D)), "cancelled Entering aborts");
		check(!session.isActive(ECHO) && fixture.sync.count == 0, "cancelled Entering leaves no state or sync");
		fixture.recorder.clear();
		fixture.recorder.hook = new Consumer<WeaponEnhancementEvents.EnhancementEvent>() {
			@Override
			public void accept(WeaponEnhancementEvents.EnhancementEvent event) {
				if (event instanceof WeaponEnhancementEvents.Entering entering) {
					entering.setLevel(2);
				}
			}
		};
		check(session.enterLevel(ECHO, 1, values(20.0D)), "rewritten Entering enters");
		check(session.getLevel(ECHO) == 2, "Entering level rewrite applied");
		WeaponEnhancementEvents.Entered entered = (WeaponEnhancementEvents.Entered) fixture.recorder.last(WeaponEnhancementEvents.Entered.class);
		check(entered.getLevel() == 2, "Entered event reports rewritten level");
		WeaponEnhancementEvents.LevelChanged changed = (WeaponEnhancementEvents.LevelChanged) fixture.recorder.last(WeaponEnhancementEvents.LevelChanged.class);
		check(changed.getNewLevel() == 2, "LevelChanged reports rewritten level");
		fixture.recorder.clear();
		fixture.recorder.hook = cancelOn(WeaponEnhancementEvents.LevelChanging.class);
		int syncBefore = fixture.sync.count;
		check(!session.setLevel(ECHO, 1), "cancelled LevelChanging aborts");
		check(session.getLevel(ECHO) == 2 && fixture.sync.count == syncBefore, "cancelled level change preserved");
		fixture.recorder.clear();
		fixture.recorder.hook = cancelOn(WeaponEnhancementEvents.Exiting.class);
		check(!session.exit(ECHO), "cancelled Exiting aborts");
		check(session.isActive(ECHO) && session.getLevel(ECHO) == 2, "cancelled exit preserved");
		check(fixture.sync.count == syncBefore, "cancelled exit does not sync");
		fixture.recorder.hook = null;
	}

	private static void testModifiersSnapshotAndExitRemoval() {
		SessionFixture fixture = fixture(ECHO, ALWAYS_LEVEL);
		EnhancementSession session = fixture.session;
		ModifierSnapshot empty = session.modifiers();
		check(empty.evaluate("attack", 100.0D) == 100.0D, "empty snapshot leaves base value");
		check(session.enterLevel(ECHO, 1, values(20.0D)), "enter ECHO level one");
		ModifierSnapshot levelOne = session.modifiers();
		check(close(levelOne.evaluate("attack", 100.0D), 121.0D), "level one flat and percent modifiers");
		check(close(levelOne.evaluate("defense", 10.0D), 20.0D), "level one final multiplier");
		check(session.enterLevel(ALWAYS_LEVEL, 1, RuleValues.EMPTY), "enter ALWAYS_LEVEL");
		ModifierSnapshot combined = session.modifiers();
		check(close(combined.evaluate("attack", 100.0D), 126.5D), "combined flat stages before percent");
		check(close(levelOne.evaluate("attack", 100.0D), 121.0D), "old snapshot remains stable after new activation");
		check(session.setLevel(ECHO, 2), "change ECHO to level two");
		ModifierSnapshot levelTwo = session.modifiers();
		check(close(levelTwo.evaluate("attack", 100.0D), 150.0D), "level two replaces level one modifiers");
		check(close(levelTwo.evaluate("defense", 10.0D), 10.0D), "level one final multiplier removed on level change");
		check(close(levelOne.evaluate("attack", 100.0D), 121.0D), "captured level one snapshot unchanged");
		check(session.exit(ALWAYS_LEVEL), "exit ALWAYS_LEVEL");
		ModifierSnapshot afterOneExit = session.modifiers();
		check(close(afterOneExit.evaluate("attack", 100.0D), 144.0D), "exiting one enhancement leaves remaining modifiers");
		check(session.exit(ECHO), "exit ECHO");
		ModifierSnapshot afterAllExit = session.modifiers();
		check(close(afterAllExit.evaluate("attack", 100.0D), 100.0D), "exiting removes all modifiers");
		check(close(levelTwo.evaluate("attack", 100.0D), 150.0D), "captured level two snapshot remains stable");
		SessionFixture levelThreeFixture = fixture(ECHO);
		check(levelThreeFixture.session.enterLevel(ECHO, 3, values(20.0D)), "enter ECHO level three");
		ModifierSnapshot levelThree = levelThreeFixture.session.modifiers();
		check(close(levelThree.evaluate("attack", 100.0D), 169.0D), "non-finite modifier entry ignored by snapshot");
		LevelEnhancementDefinition echoDefinition = (LevelEnhancementDefinition) WeaponEnhancementRegistry.getDefinition(ECHO);
		check(close(ModifierApi.evaluate(echoDefinition.getModifiers(1), "attack", 100.0D), 121.0D), "definition modifiers usable with ModifierApi");
		SessionFixture equipped = fixture(ECHO, FLAG_RESET);
		equipped.session.enterLevel(ECHO, 1, values(20.0D));
		equipped.session.enterFlag(FLAG_RESET, values(6.0D));
		equipped.session.setFocusModeEnabled(FLAG_RESET, true);
		check(close(ModifierApi.evaluate(equipped.session.entries(), "attack", 100.0D), 121.0D), "mergeable modifiers");
		equipped.session.clear();
		equipped.session.clear();
		check(equipped.session.entries().isEmpty() && !equipped.session.isFocusModeEnabled(FLAG_RESET), "remove modifiers and focus");
		check(equipped.recorder.count(WeaponEnhancementEvents.Exited.class) == 2, "one exit per active enhancement");
		check(equipped.recorder.count(WeaponEnhancementEvents.FlagExtinguished.class) == 1, "forced flag cleanup");
	}

	private static void testFlagRefreshPoliciesAndExpiry() {
		SessionFixture resetFixture = fixture(FLAG_RESET);
		EnhancementSession reset = resetFixture.session;
		check(reset.enterFlag(FLAG_RESET, values(6.0D)), "light reset flag");
		check(reset.getRemainingTicks(FLAG_RESET) == 100, "initial remaining");
		check(resetFixture.recorder.count(WeaponEnhancementEvents.FlagLit.class) == 1, "flag lit event count");
		check(resetFixture.recorder.count(WeaponEnhancementEvents.FlagExtinguished.class) == 0, "no extinguish yet");
		check(reset.setFocusModeEnabled(FLAG_RESET, true), "enable focus on lit flag");
		tick(reset, 30);
		check(reset.getRemainingTicks(FLAG_RESET) == 70, "tick decrements remaining");
		check(resetFixture.sync.count == 32, "countdown and focus mark sync");
		check(reset.isFocusModeEnabled(FLAG_RESET), "focus survives countdown");
		resetFixture.recorder.clear();
		int syncBefore = resetFixture.sync.count;
		check(reset.enterFlag(FLAG_RESET, RuleValues.EMPTY), "relight resets remaining");
		check(reset.getRemainingTicks(FLAG_RESET) == 100, "RESET policy restores duration");
		WeaponEnhancementEvents.FlagRefreshed refreshed = (WeaponEnhancementEvents.FlagRefreshed) resetFixture.recorder.last(WeaponEnhancementEvents.FlagRefreshed.class);
		check(refreshed.getOldRemainingTicks() == 70 && refreshed.getNewRemainingTicks() == 100, "refresh event reports old and new");
		check(resetFixture.sync.count == syncBefore + 1, "refresh sync count");
		check(reset.isFocusModeEnabled(FLAG_RESET), "refresh preserves focus");
		resetFixture.recorder.clear();
		resetFixture.recorder.hook = cancelOn(WeaponEnhancementEvents.FlagRefreshing.class);
		syncBefore = resetFixture.sync.count;
		check(!reset.refreshFlag(FLAG_RESET), "cancelled FlagRefreshing aborts");
		check(reset.getRemainingTicks(FLAG_RESET) == 100 && resetFixture.sync.count == syncBefore, "cancelled refresh leaves state");
		check(resetFixture.recorder.count(WeaponEnhancementEvents.FlagRefreshed.class) == 0, "cancelled refresh suppresses post event");
		resetFixture.recorder.hook = cancelOn(WeaponEnhancementEvents.Exiting.class);
		check(!reset.extinguishFlag(FLAG_RESET), "cancelled Exiting on flag aborts");
		check(reset.isActive(FLAG_RESET) && reset.isFocusModeEnabled(FLAG_RESET), "cancelled extinguish preserves flag");
		resetFixture.recorder.hook = null;
		resetFixture.recorder.clear();
		check(reset.extinguishFlag(FLAG_RESET), "manual extinguish");
		check(!reset.isActive(FLAG_RESET) && reset.getRemainingTicks(FLAG_RESET) == 0, "manual extinguish clears state");
		check(!reset.isFocusModeEnabled(FLAG_RESET), "manual extinguish clears focus");
		WeaponEnhancementEvents.FlagExtinguished extinguished = (WeaponEnhancementEvents.FlagExtinguished) resetFixture.recorder.last(WeaponEnhancementEvents.FlagExtinguished.class);
		check(extinguished.getReason() == WeaponEnhancementEvents.FlagExtinguished.Reason.MANUAL, "manual extinguish reason");
		check(resetFixture.recorder.count(WeaponEnhancementEvents.Exited.class) == 1, "manual extinguish posts Exited");
		check(!reset.extinguishFlag(FLAG_RESET), "extinguish unlit is no-op");

		SessionFixture keepFixture = fixture(FLAG_KEEP);
		EnhancementSession keep = keepFixture.session;
		check(keep.enterFlag(FLAG_KEEP, RuleValues.EMPTY), "light keep flag");
		tick(keep, 30);
		check(keep.getRemainingTicks(FLAG_KEEP) == 70, "keep flag countdown");
		keepFixture.recorder.clear();
		syncBefore = keepFixture.sync.count;
		check(keep.refreshFlag(FLAG_KEEP), "refresh keep flag");
		check(keep.getRemainingTicks(FLAG_KEEP) == 70, "KEEP_REMAINING preserves remaining");
		check(keepFixture.recorder.count(WeaponEnhancementEvents.FlagRefreshed.class) == 1, "keep refresh posts event");
		check(keepFixture.sync.count == syncBefore, "unchanged remaining does not sync");

		SessionFixture extendFixture = fixture(FLAG_EXTEND);
		EnhancementSession extend = extendFixture.session;
		check(extend.enterFlag(FLAG_EXTEND, RuleValues.EMPTY), "light extend flag");
		check(extend.setFocusModeEnabled(FLAG_EXTEND, true), "extend flag focus on");
		tick(extend, 30);
		check(extend.getRemainingTicks(FLAG_EXTEND) == 70, "extend flag partial countdown");
		check(extend.refreshFlag(FLAG_EXTEND), "first extend refresh");
		check(extend.getRemainingTicks(FLAG_EXTEND) == 170, "EXTEND_TO_CAP adds duration");
		check(extend.refreshFlag(FLAG_EXTEND), "second extend refresh");
		check(extend.getRemainingTicks(FLAG_EXTEND) == 250, "EXTEND_TO_CAP clamps to maximum");
		extendFixture.recorder.clear();
		syncBefore = extendFixture.sync.count;
		check(extend.refreshFlag(FLAG_EXTEND), "refresh at cap still performs");
		check(extend.getRemainingTicks(FLAG_EXTEND) == 250 && extendFixture.sync.count == syncBefore, "refresh at cap no state change");
		extendFixture.recorder.clear();
		tick(extend, 249);
		check(extend.isActive(FLAG_EXTEND) && extend.getRemainingTicks(FLAG_EXTEND) == 1, "one tick remaining still lit");
		check(extendFixture.recorder.count(WeaponEnhancementEvents.FlagExpired.class) == 0, "not expired before zero");
		tick(extend, 1);
		check(!extend.isActive(FLAG_EXTEND) && extend.getRemainingTicks(FLAG_EXTEND) == 0, "extinguish expiry clears flag");
		check(extendFixture.recorder.count(WeaponEnhancementEvents.FlagExpired.class) == 1, "expiry event posted once");
		check(extendFixture.recorder.count(WeaponEnhancementEvents.FlagExtinguished.class) == 1, "expiry extinguishes flag");
		check(extendFixture.recorder.count(WeaponEnhancementEvents.Exited.class) == 1, "expiry posts Exited");
		WeaponEnhancementEvents.FlagExtinguished expired = (WeaponEnhancementEvents.FlagExtinguished) extendFixture.recorder.last(WeaponEnhancementEvents.FlagExtinguished.class);
		check(expired.getReason() == WeaponEnhancementEvents.FlagExtinguished.Reason.EXPIRED, "expiry extinguish reason");
		check(!extend.isFocusModeEnabled(FLAG_EXTEND), "expiry clears focus");
		syncBefore = extendFixture.sync.count;
		tick(extend, 1);
		check(extendFixture.sync.count == syncBefore, "expired flag does not sync");

		SessionFixture keeplitFixture = fixture(FLAG_KEEPLIT);
		EnhancementSession keeplit = keeplitFixture.session;
		check(keeplit.enterFlag(FLAG_KEEPLIT, RuleValues.EMPTY), "light keep-lit flag");
		check(keeplit.setFocusModeEnabled(FLAG_KEEPLIT, true), "keep-lit focus enabled");
		tick(keeplit, 10);
		check(keeplit.isActive(FLAG_KEEPLIT) && keeplit.getRemainingTicks(FLAG_KEEPLIT) == 0, "KEEP_LIT remains active at zero");
		check(keeplitFixture.recorder.count(WeaponEnhancementEvents.FlagExpired.class) == 1, "keep-lit expiry event");
		check(keeplitFixture.recorder.count(WeaponEnhancementEvents.FlagExtinguished.class) == 0, "keep-lit does not extinguish");
		check(keeplitFixture.recorder.count(WeaponEnhancementEvents.Exited.class) == 0, "keep-lit does not exit");
		check(keeplit.isFocusModeEnabled(FLAG_KEEPLIT), "keep-lit keeps focus");
		syncBefore = keeplitFixture.sync.count;
		tick(keeplit, 5);
		check(keeplitFixture.sync.count == syncBefore, "zero timer flag does not sync");
		check(keeplitFixture.recorder.count(WeaponEnhancementEvents.FlagExpired.class) == 1, "expiry event not repeated at zero");
		keeplitFixture.recorder.clear();
		check(keeplit.refreshFlag(FLAG_KEEPLIT), "refresh expired but lit flag");
		check(keeplit.getRemainingTicks(FLAG_KEEPLIT) == 10, "reset refresh after KEEP_LIT expiry");
		check(keeplit.extinguishFlag(FLAG_KEEPLIT), "manual extinguish after keep-lit expiry");
		check(!keeplit.isActive(FLAG_KEEPLIT), "keep-lit manual extinguish clears flag");

		SessionFixture permanentFixture = fixture(FLAG_PERMANENT);
		EnhancementSession permanent = permanentFixture.session;
		check(permanent.enterFlag(FLAG_PERMANENT, RuleValues.EMPTY), "light permanent flag");
		check(permanent.getRemainingTicks(FLAG_PERMANENT) == 0, "permanent flag has no countdown");
		int permanentSync = permanentFixture.sync.count;
		tick(permanent, 100);
		check(permanent.isActive(FLAG_PERMANENT), "permanent flag survives ticks");
		check(permanentFixture.sync.count == permanentSync, "permanent flag tick does not sync");
		permanentFixture.recorder.clear();
		check(permanent.refreshFlag(FLAG_PERMANENT), "refresh permanent flag");
		check(permanentFixture.recorder.count(WeaponEnhancementEvents.FlagRefreshed.class) == 1, "permanent refresh event");
		check(permanentFixture.recorder.count(WeaponEnhancementEvents.FlagExpired.class) == 0, "permanent flag never expires");
	}

	private static void testFlagCancelAndEvents() {
		SessionFixture fixture = fixture(FLAG_CANCEL);
		EnhancementSession session = fixture.session;
		fixture.recorder.hook = cancelOn(WeaponEnhancementEvents.Entering.class);
		check(!session.enterFlag(FLAG_CANCEL, RuleValues.EMPTY), "cancelled flag Entering aborts");
		check(!session.isActive(FLAG_CANCEL) && fixture.sync.count == 0, "cancelled flag Entering leaves unlit");
		fixture.recorder.hook = null;
		check(session.enterFlag(FLAG_CANCEL, RuleValues.EMPTY), "light cancel test flag");
		check(fixture.recorder.count(WeaponEnhancementEvents.Entered.class) == 1, "entered after lighting");
		fixture.recorder.clear();
		tick(session, 10);
		check(session.getRemainingTicks(FLAG_CANCEL) == 40, "flag countdown before refresh");
		fixture.recorder.clear();
		fixture.recorder.hook = cancelOn(WeaponEnhancementEvents.FlagRefreshing.class);
		int syncBefore = fixture.sync.count;
		check(!session.refreshFlag(FLAG_CANCEL), "cancelled flag refresh aborts");
		check(session.getRemainingTicks(FLAG_CANCEL) == 40 && fixture.sync.count == syncBefore, "cancelled flag refresh preserved");
		check(fixture.recorder.count(WeaponEnhancementEvents.FlagRefreshed.class) == 0, "cancelled flag refresh has no post event");
		fixture.recorder.hook = cancelOn(WeaponEnhancementEvents.Exiting.class);
		check(!session.extinguishFlag(FLAG_CANCEL), "cancelled flag exit aborts");
		check(session.isActive(FLAG_CANCEL), "cancelled flag exit keeps lit");
		check(fixture.recorder.last(WeaponEnhancementEvents.FlagExtinguished.class) == null, "no extinguish after cancel");
	}

	private static void testFocusMode() {
		SessionFixture fixture = fixture(ECHO, ALWAYS_LEVEL, FLAG_RESET);
		EnhancementSession session = fixture.session;
		check(!session.isFocusModeEnabled(ECHO), "focus disabled while inactive");
		check(!session.setFocusModeEnabled(ECHO, true), "cannot enable focus while inactive");
		check(fixture.sync.count == 0, "inactive focus refusal no sync");
		check(session.enterLevel(ECHO, 1, values(20.0D)), "enter focus-capable ECHO");
		check(session.enterLevel(ALWAYS_LEVEL, 1, RuleValues.EMPTY), "enter non-focus level");
		int before = fixture.sync.count;
		check(!session.setFocusModeEnabled(ALWAYS_LEVEL, true), "unsupported level rejects focus");
		check(fixture.sync.count == before, "unsupported focus refusal no sync");
		check(session.setFocusModeEnabled(ECHO, true), "enable focus on active level");
		check(session.isFocusModeEnabled(ECHO) && fixture.sync.count == before + 1, "focus enabled and synced");
		check(!session.setFocusModeEnabled(ECHO, true), "re-enabling focus no-op");
		check(session.setFocusModeEnabled(ECHO, false), "disable focus");
		check(!session.isFocusModeEnabled(ECHO), "focus disabled");
		check(session.setFocusModeEnabled(ECHO, true), "re-enable focus before level change");
		check(session.setLevel(ECHO, 2), "level change while focused");
		check(session.isFocusModeEnabled(ECHO), "focus survives active level change");
		check(session.exit(ECHO), "exit focused level");
		check(!session.isFocusModeEnabled(ECHO), "exit clears focus");
		check(session.enterLevel(ECHO, 1, values(20.0D)), "re-enter focused level");
		check(!session.isFocusModeEnabled(ECHO), "focus not restored after re-entry");
		check(session.enterFlag(FLAG_RESET, values(6.0D)), "enter focus-capable flag");
		check(session.setFocusModeEnabled(FLAG_RESET, true), "enable flag focus");
		check(session.isFocusModeEnabled(FLAG_RESET), "flag focus query true");
		check(session.extinguishFlag(FLAG_RESET), "extinguish focused flag");
		check(!session.isFocusModeEnabled(FLAG_RESET), "flag extinguish clears focus");
		expect(IllegalArgumentException.class, () -> {
			session.setFocusModeEnabled(id("missing"), true);
		}, "focus on unbound enhancement rejected");
	}

	private static void testTickWithoutTimedFlags() {
		SessionFixture fixture = fixture(ECHO, FLAG_PERMANENT, FLAG_CANCEL);
		EnhancementSession session = fixture.session;
		tick(session, 20);
		check(fixture.sync.count == 0 && fixture.recorder.events.isEmpty(), "tick with all inactive is silent");
		check(session.enterLevel(ECHO, 1, values(20.0D)), "activate level before tick");
		int syncBefore = fixture.sync.count;
		tick(session, 10);
		check(fixture.sync.count == syncBefore, "level enhancement tick does not sync");
		check(session.enterFlag(FLAG_PERMANENT, RuleValues.EMPTY), "activate permanent flag before tick");
		syncBefore = fixture.sync.count;
		tick(session, 10);
		check(fixture.sync.count == syncBefore, "untimed flag tick does not sync");
	}

	private static void testSerializationMirror() {
		List<ResourceLocation> ids = List.of(ECHO, ALWAYS_LEVEL, FLAG_EXTEND, FLAG_KEEP, FLAG_RESET);
		SessionFixture fixture = fixture(ECHO, ALWAYS_LEVEL, FLAG_EXTEND, FLAG_KEEP, FLAG_RESET);
		EnhancementSession session = fixture.session;
		check(session.enterLevel(ECHO, 2, values(20.0D)), "serialize active ECHO level");
		check(session.setFocusModeEnabled(ECHO, true), "serialize active ECHO focus");
		check(session.enterLevel(ALWAYS_LEVEL, 1, RuleValues.EMPTY), "serialize active ALWAYS_LEVEL");
		check(session.enterFlag(FLAG_EXTEND, RuleValues.EMPTY), "serialize active extend flag");
		check(session.setFocusModeEnabled(FLAG_EXTEND, true), "serialize active extend focus");
		tick(session, 30);
		check(session.refreshFlag(FLAG_EXTEND), "serialize extend flag at 170");
		check(session.enterFlag(FLAG_RESET, values(20.0D)), "serialize reset flag");
		tick(session, 5);
		CompoundTag tag = session.toTag();
		check(tag.getInt("version") == 1, "serialization version");
		check(tag.contains("states", Tag.TAG_COMPOUND), "serialization states compound");
		CompoundTag states = tag.getCompound("states");
		check(states.contains(ECHO.toString(), Tag.TAG_COMPOUND), "active enhancement serialized");
		check(!states.contains(FLAG_KEEP.toString(), Tag.TAG_COMPOUND), "inactive enhancement omitted");
		check(!tag.toString().contains("motion_value"), "tag contains no item nbt reference");
		EnhancementSession mirror = new EnhancementSession(null, null, true, ids, null, null, null);
		mirror.applyTag(tag);
		check(mirror.isReadOnly(), "mirror is read-only");
		check(mirror.getLevel(ECHO) == 2 && mirror.isActive(ECHO), "mirror restores level");
		check(mirror.isFocusModeEnabled(ECHO), "mirror restores level focus");
		check(mirror.getLevel(ALWAYS_LEVEL) == 1, "mirror restores second level");
		check(mirror.getRemainingTicks(FLAG_EXTEND) == 165, "mirror restores flag remaining");
		check(mirror.isFocusModeEnabled(FLAG_EXTEND), "mirror restores flag focus");
		check(mirror.getRemainingTicks(FLAG_RESET) == 95, "mirror restores reset flag remaining");
		ModifierSnapshot mirrorSnapshot = mirror.modifiers();
		check(close(mirrorSnapshot.evaluate("attack", 100.0D), 150.0D), "mirror modifiers match active levels");
		expect(IllegalStateException.class, () -> {
			mirror.enterLevel(ALWAYS_LEVEL, 2, RuleValues.EMPTY);
		}, "mirror rejects level entry");
		expect(IllegalStateException.class, () -> {
			mirror.setLevel(ECHO, 1);
		}, "mirror rejects level set");
		expect(IllegalStateException.class, () -> {
			mirror.addLevel(ECHO, -1);
		}, "mirror rejects level add");
		expect(IllegalStateException.class, () -> {
			mirror.enterFlag(FLAG_KEEP, RuleValues.EMPTY);
		}, "mirror rejects flag entry");
		expect(IllegalStateException.class, () -> {
			mirror.refreshFlag(FLAG_EXTEND);
		}, "mirror rejects flag refresh");
		expect(IllegalStateException.class, () -> {
			mirror.extinguishFlag(FLAG_EXTEND);
		}, "mirror rejects flag extinguish");
		expect(IllegalStateException.class, () -> {
			mirror.exit(ECHO);
		}, "mirror rejects exit");
		expect(IllegalStateException.class, () -> {
			mirror.setFocusModeEnabled(ECHO, false);
		}, "mirror rejects focus change");
		mirror.tick();
		check(mirror.getRemainingTicks(FLAG_EXTEND) == 165, "mirror tick does not advance");

		CompoundTag malformedVersion = new CompoundTag();
		malformedVersion.putInt("version", 99);
		EnhancementSession wrongVersion = new EnhancementSession(null, null, true, ids, null, null, null);
		wrongVersion.applyTag(malformedVersion);
		check(wrongVersion.getActiveEnhancements().isEmpty(), "wrong version yields inactive mirror");

		CompoundTag crafted = new CompoundTag();
		crafted.putInt("version", 1);
		CompoundTag craftedStates = new CompoundTag();
		CompoundTag highLevel = new CompoundTag();
		highLevel.putInt("level", 99);
		highLevel.putBoolean("focus", true);
		craftedStates.put(ECHO.toString(), highLevel);
		CompoundTag unsupportedFocus = new CompoundTag();
		unsupportedFocus.putInt("level", 1);
		unsupportedFocus.putBoolean("focus", true);
		craftedStates.put(ALWAYS_LEVEL.toString(), unsupportedFocus);
		CompoundTag negativeLevel = new CompoundTag();
		negativeLevel.putInt("level", -4);
		negativeLevel.putBoolean("focus", true);
		craftedStates.put(FOCUS_LEVEL.toString(), negativeLevel);
		CompoundTag highRemaining = new CompoundTag();
		highRemaining.putBoolean("lit", true);
		highRemaining.putInt("remaining", 9999);
		highRemaining.putBoolean("focus", true);
		craftedStates.put(FLAG_EXTEND.toString(), highRemaining);
		CompoundTag unlitExtra = new CompoundTag();
		unlitExtra.putBoolean("lit", false);
		unlitExtra.putInt("remaining", 50);
		unlitExtra.putBoolean("focus", true);
		craftedStates.put(FLAG_RESET.toString(), unlitExtra);
		CompoundTag permanentRemaining = new CompoundTag();
		permanentRemaining.putBoolean("lit", true);
		permanentRemaining.putInt("remaining", 50);
		craftedStates.put(FLAG_PERMANENT.toString(), permanentRemaining);
		craftedStates.put(id("unknown").toString(), new CompoundTag());
		crafted.put("states", craftedStates);
		List<ResourceLocation> craftedIds = List.of(ECHO, ALWAYS_LEVEL, FOCUS_LEVEL, FLAG_EXTEND, FLAG_RESET, FLAG_PERMANENT);
		EnhancementSession filtered = new EnhancementSession(null, null, true, craftedIds, null, null, null);
		filtered.applyTag(crafted);
		check(filtered.getLevel(ECHO) == 3, "mirror clamps level to max");
		check(filtered.isFocusModeEnabled(ECHO), "mirror keeps supported focus");
		check(filtered.getLevel(ALWAYS_LEVEL) == 1 && !filtered.isFocusModeEnabled(ALWAYS_LEVEL), "mirror drops unsupported focus");
		check(!filtered.isActive(FOCUS_LEVEL) && !filtered.isFocusModeEnabled(FOCUS_LEVEL), "mirror clamps negative level and clears focus");
		check(filtered.getRemainingTicks(FLAG_EXTEND) == 250, "mirror clamps remaining to flag max");
		check(!filtered.isActive(FLAG_RESET) && filtered.getRemainingTicks(FLAG_RESET) == 0, "mirror drops unlit flag state");
		check(filtered.isActive(FLAG_PERMANENT) && filtered.getRemainingTicks(FLAG_PERMANENT) == 0, "mirror clears remaining for untimed flag");
		check(filtered.getActiveEnhancements().equals(List.of(ECHO, ALWAYS_LEVEL, FLAG_EXTEND, FLAG_PERMANENT)), "mirror filters by binding order");
		EnhancementSession emptyMirror = new EnhancementSession(null, null, true, ids, null, null, null);
		emptyMirror.applyTag(new CompoundTag());
		check(emptyMirror.getActiveEnhancements().isEmpty(), "empty tag yields empty mirror");
	}

	private static SessionFixture fixture(ResourceLocation... ids) {
		Recorder recorder = new Recorder();
		SyncCounter sync = new SyncCounter();
		EnhancementSession session = new EnhancementSession(null, null, false, List.of(ids), recorder, sync, TESTER);
		return new SessionFixture(session, recorder, sync);
	}

	private static RuleValues values(double resourceValue) {
		Map<ResourceLocation, Double> resources = new HashMap<>();
		resources.put(RESOURCE_GATE, resourceValue);
		return new RuleValues(null, 0, resources, Map.of(), Map.of());
	}

	private static Consumer<WeaponEnhancementEvents.EnhancementEvent> cancelOn(Class<?> type) {
		return new Consumer<WeaponEnhancementEvents.EnhancementEvent>() {
			@Override
			public void accept(WeaponEnhancementEvents.EnhancementEvent event) {
				if (type.isInstance(event)) {
					event.setCanceled(true);
				}
			}
		};
	}

	private static void tick(EnhancementSession session, int times) {
		for (int index = 0; index < times; index++) {
			session.tick();
		}
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("test_enhancement", path);
	}

	private static boolean close(double actual, double expected) {
		return Math.abs(actual - expected) < 0.000001D;
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError("Enhancement check failed: " + message);
		}
	}

	private static void expect(Class<? extends RuntimeException> type, Runnable action, String message) {
		checks++;
		try {
			action.run();
		} catch (RuntimeException exception) {
			if (type.isInstance(exception)) {
				return;
			}
			throw new AssertionError("Unexpected exception type for " + message + ": " + exception.getClass().getName(), exception);
		}
		throw new AssertionError("Expected exception not thrown: " + message);
	}
}