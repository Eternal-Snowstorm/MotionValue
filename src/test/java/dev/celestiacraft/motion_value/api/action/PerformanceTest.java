package dev.celestiacraft.motion_value.api.action;

import dev.celestiacraft.motion_value.api.resource.SequenceDefinition;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class PerformanceTest {
	private static int checks;

	public static void main(String[] args) {
		testTakeoverAndRejections();
		testTwoDosPerformance();
		testTwoDosVetoAndToggle();
		testTwoDosNoNoteBinding();
		testWorldPerformance();
		testCombinedPerformance();
		testWorldInputNote();
		testRegistryValidation();
		System.out.println("Performance checks passed: " + checks);
	}

	// 验证未绑定武器不接管, 已绑定武器拒绝时仍接管
	private static void testTakeoverAndRejections() {
		ResourceLocation unboundWeapon = id("unbound_weapon");
		FakePlayer unbound = new FakePlayer(unboundWeapon, id("unbound_attack"));
		FakeSequence unboundSequence = new FakeSequence(SequenceDefinition.PerformanceMode.TWO_DOS,
				Set.of(id("unbound_note")));
		FakeHost unboundHost = new FakeHost();
		unboundHost.sequences.put(id("unbound_resource"), unboundSequence);
		PerformanceEngine<FakePlayer> unboundEngine = new PerformanceEngine<>(unboundHost);
		check(!unboundEngine.perform(unbound), "unbound weapon releases special key");
		check(unbound.starts == 0 && !unboundEngine.performing(unbound), "unbound never starts");
		check(!unboundEngine.attack(unbound, false) && !unboundEngine.attack(unbound, true),
				"unbound attacks are never taken over");
		ResourceLocation failWeapon = id("fail_weapon");
		ResourceLocation failResource = id("fail_resource");
		ResourceLocation failMove = id("fail_perform");
		PerformanceRegistry.bindWeapon(failWeapon, failResource, failMove);
		FakePlayer failed = new FakePlayer(failWeapon, id("fail_attack"));
		failed.nextResult = ActionStartResult.ON_COOLDOWN;
		FakeHost failHost = new FakeHost();
		failHost.sequences.put(failResource, new FakeSequence(SequenceDefinition.PerformanceMode.TWO_DOS,
				Set.of(id("fail_note"))));
		PerformanceEngine<FakePlayer> failEngine = new PerformanceEngine<>(failHost);
		check(failEngine.perform(failed), "bound weapon takes over even when rejected");
		check(failed.starts == 1 && !failEngine.performing(failed), "rejected start leaves no session");
		check(!failEngine.attack(failed, false), "rejected performance does not take over attacks");
		ResourceLocation missingWeapon = id("missing_weapon");
		PerformanceRegistry.bindWeapon(missingWeapon, id("missing_resource"), id("missing_perform"));
		FakePlayer missing = new FakePlayer(missingWeapon, id("missing_attack"));
		PerformanceEngine<FakePlayer> missingEngine = new PerformanceEngine<>(new FakeHost());
		check(missingEngine.perform(missing), "missing sequence still taken over");
		check(missing.starts == 0 && !missingEngine.performing(missing), "missing sequence rejected");
		missing.available = false;
		check(!missingEngine.perform(missing), "inactive player is not taken over");
	}

	// 验证二dos模式左右键音符, 旋律出现直接完成演奏
	private static void testTwoDosPerformance() {
		ResourceLocation weapon = id("two_dos_weapon");
		ResourceLocation resource = id("two_dos_resource");
		ResourceLocation performMove = id("two_dos_perform");
		ResourceLocation attackMove = id("two_dos_attack");
		ResourceLocation leftNote = id("two_dos_left_note");
		ResourceLocation rightNote = id("two_dos_right_note");
		ResourceLocation melody = id("two_dos_melody");
		PerformanceRegistry.bindWeapon(weapon, resource, performMove);
		PerformanceRegistry.bindMoveNote(attackMove, leftNote);
		PerformanceRegistry.bindButtonNote(weapon, false, leftNote);
		PerformanceRegistry.bindButtonNote(weapon, true, rightNote);
		FakeSequence sequence = new FakeSequence(SequenceDefinition.PerformanceMode.TWO_DOS,
				Set.of(leftNote, rightNote));
		sequence.matchTriggers.put(rightNote, melody);
		FakeHost host = new FakeHost();
		host.sequences.put(resource, sequence);
		FakePlayer player = new FakePlayer(weapon, attackMove);
		PerformanceEngine<FakePlayer> engine = new PerformanceEngine<>(host);
		check(!engine.attack(player, false) && !engine.attack(player, true),
				"attacks not taken over outside performance");
		engine.actionStarted(player, attackMove, 1L);
		check(sequence.played.isEmpty(), "two dos normal attack does not record note");
		check(engine.perform(player), "two dos enters performance");
		check(player.starts == 1 && performMove.equals(player.actionMove), "perform move started");
		check(engine.performing(player), "two dos performing");
		check(engine.attack(player, false), "left attack taken over");
		check(sequence.inserted.equals(List.of(leftNote)), "left primary note inserted");
		check(engine.attack(player, false) && sequence.inserted.size() == 2, "left attack again taken over");
		check(player.cancels == 0 && engine.performing(player), "no melody still performing");
		check(engine.attack(player, true), "right attack taken over");
		check(sequence.inserted.size() == 3 && sequence.inserted.get(2).equals(rightNote),
				"right secondary note inserted");
		check(sequence.activateCount == 1 && sequence.activated.equals(List.of(melody)),
				"melody activated on appearance");
		check(player.cancels == 1 && !engine.performing(player), "two dos completes on melody");
		check(!engine.attack(player, false) && !engine.attack(player, true),
				"after completion ordinary attack resumes");
	}

	// 验证插入规则拒绝时仍接管, 以及再次按演奏键退出
	private static void testTwoDosVetoAndToggle() {
		ResourceLocation weapon = id("veto_weapon");
		ResourceLocation resource = id("veto_resource");
		ResourceLocation performMove = id("veto_perform");
		ResourceLocation leftNote = id("veto_left_note");
		ResourceLocation rightNote = id("veto_right_note");
		PerformanceRegistry.bindWeapon(weapon, resource, performMove);
		PerformanceRegistry.bindButtonNote(weapon, false, leftNote);
		PerformanceRegistry.bindButtonNote(weapon, true, rightNote);
		FakeSequence sequence = new FakeSequence(SequenceDefinition.PerformanceMode.TWO_DOS,
				Set.of(leftNote, rightNote));
		sequence.insertAllowed = false;
		FakeHost host = new FakeHost();
		host.sequences.put(resource, sequence);
		FakePlayer player = new FakePlayer(weapon, id("veto_attack"));
		PerformanceEngine<FakePlayer> engine = new PerformanceEngine<>(host);
		check(engine.perform(player), "veto performance starts");
		check(engine.attack(player, false) && engine.attack(player, true), "vetoed inserts still taken over");
		check(sequence.inserted.isEmpty() && sequence.activateCount == 0, "veto blocks notes and activation");
		check(engine.performing(player), "veto keeps performance active");
		check(engine.perform(player), "perform key exits two dos mode");
		check(player.cancels == 1 && !engine.performing(player), "perform key cancelled performance action");
		check(engine.perform(player) && player.starts == 2 && engine.performing(player),
				"perform key enters again");
		player.acting = false;
		check(!engine.attack(player, false), "stale action check after manual cancel");
		check(!engine.performing(player), "stale action cleared session");
	}

	// 验证没有配置音符时左右键仍阻止普通攻击
	private static void testTwoDosNoNoteBinding() {
		ResourceLocation weapon = id("nonote_weapon");
		ResourceLocation resource = id("nonote_resource");
		ResourceLocation performMove = id("nonote_perform");
		PerformanceRegistry.bindWeapon(weapon, resource, performMove);
		FakeSequence sequence = new FakeSequence(SequenceDefinition.PerformanceMode.TWO_DOS, Set.of());
		FakeHost host = new FakeHost();
		host.sequences.put(resource, sequence);
		FakePlayer player = new FakePlayer(weapon, id("nonote_attack"));
		PerformanceEngine<FakePlayer> engine = new PerformanceEngine<>(host);
		check(engine.perform(player) && engine.performing(player), "nonote performance starts");
		check(engine.attack(player, false) && engine.attack(player, true), "nonote buttons still taken over");
		check(sequence.inserted.isEmpty() && engine.performing(player), "nonote keeps performance");
		engine.actionInterrupted(player, performMove, player.instance);
		check(!engine.performing(player), "action interrupt clears performance");
		check(!engine.attack(player, true), "after interrupt normal attack resumes");
	}

	// 验证世界模式记音符, 演奏与奏击及结束清理
	private static void testWorldPerformance() {
		ResourceLocation weapon = id("world_weapon");
		ResourceLocation resource = id("world_resource");
		ResourceLocation performMove = id("world_perform");
		ResourceLocation attackMove = id("world_attack");
		ResourceLocation rightMove = id("world_right_move");
		ResourceLocation leftNote = id("world_left_note");
		ResourceLocation rightNote = id("world_right_note");
		ResourceLocation melodyOne = id("world_melody_one");
		ResourceLocation melodyTwo = id("world_melody_two");
		PerformanceRegistry.bindWeapon(weapon, resource, performMove);
		PerformanceRegistry.bindMoveNote(attackMove, leftNote);
		PerformanceRegistry.bindMoveNote(rightMove, rightNote);
		PerformanceRegistry.bindButtonNote(weapon, false, leftNote);
		PerformanceRegistry.bindButtonNote(weapon, true, rightNote);
		FakeSequence sequence = new FakeSequence(SequenceDefinition.PerformanceMode.WORLD,
				Set.of(leftNote, rightNote));
		sequence.matchTriggers.put(leftNote, melodyOne);
		sequence.matchTriggers.put(rightNote, melodyTwo);
		FakeHost host = new FakeHost();
		host.sequences.put(resource, sequence);
		FakePlayer player = new FakePlayer(weapon, attackMove);
		PerformanceEngine<FakePlayer> engine = new PerformanceEngine<>(host);
		check(engine.perform(player), "world perform still taken over without melody");
		check(player.starts == 0 && !engine.performing(player), "world rejects empty performance");
		engine.actionStarted(player, attackMove, 10L);
		check(sequence.played.equals(List.of(leftNote)), "world normal attack records note");
		engine.actionStarted(player, id("world_unbound_move"), 11L);
		check(sequence.played.size() == 1, "unbound move records nothing");
		check(engine.perform(player), "world starts with matched melody");
		check(player.starts == 1 && engine.performing(player), "world performing");
		check(sequence.activateCount == 1 && sequence.activated.equals(List.of(melodyOne)),
				"world perform activates matched melody");
		int played = sequence.played.size();
		engine.actionStarted(player, performMove, player.instance);
		check(sequence.played.size() == played, "performance move start records no note");
		check(engine.attack(player, false), "world counter left taken over");
		check(sequence.inserted.equals(List.of(leftNote)), "world counter inserts left note");
		check(sequence.activateCount == 1, "existing matched melody not refreshed without new match");
		check(engine.attack(player, true), "world counter right taken over");
		check(sequence.inserted.size() == 2 && sequence.inserted.get(1).equals(rightNote),
				"world counter right note distinct");
		check(sequence.activateCount == 2 && sequence.activated.contains(melodyTwo),
				"new melody activated during performance");
		check(engine.attack(player, false) && sequence.activateCount == 2,
				"no new match does not refresh again");
		long instance = player.instance;
		engine.actionEnded(player, performMove, instance + 7L);
		check(engine.performing(player), "wrong instance end ignored");
		engine.actionEnded(player, performMove, instance);
		check(!engine.performing(player), "action end clears performance");
		check(!engine.attack(player, false), "normal attack after action end");
		check(engine.perform(player), "world performs again");
		long second = player.instance;
		engine.actionInterrupted(player, performMove, second);
		check(!engine.performing(player), "action interrupt clears world performance");
		check(engine.perform(player), "world performs third time");
		player.weaponId = id("world_other_weapon");
		check(!engine.attack(player, true), "changed weapon cancels performance takeover");
		check(!engine.performing(player), "changed weapon clears session");
	}

	// 验证组合键在两种模式下只插入一次音符并接管攻击
	private static void testCombinedPerformance() {
		ResourceLocation weapon = id("combined_two_dos_weapon");
		ResourceLocation resource = id("combined_two_dos_resource");
		ResourceLocation performMove = id("combined_two_dos_perform");
		ResourceLocation attackMove = id("combined_two_dos_attack");
		ResourceLocation leftNote = id("combined_two_dos_left");
		ResourceLocation rightNote = id("combined_two_dos_right");
		ResourceLocation combinedNote = id("combined_two_dos_note");
		ResourceLocation melody = id("combined_two_dos_melody");
		PerformanceRegistry.bindWeapon(weapon, resource, performMove);
		PerformanceRegistry.bindMoveNote(attackMove, leftNote);
		PerformanceRegistry.bindButtonNote(weapon, false, leftNote);
		PerformanceRegistry.bindButtonNote(weapon, true, rightNote);
		PerformanceRegistry.bindCombinedNote(weapon, combinedNote);
		FakeSequence sequence = new FakeSequence(SequenceDefinition.PerformanceMode.TWO_DOS,
				Set.of(leftNote, rightNote, combinedNote));
		FakeHost host = new FakeHost();
		host.sequences.put(resource, sequence);
		FakePlayer player = new FakePlayer(weapon, attackMove);
		PerformanceEngine<FakePlayer> engine = new PerformanceEngine<>(host);
		check(!engine.attackCombined(player), "combined outside performance false");
		check(engine.perform(player), "combined two dos starts performance");
		check(engine.attackCombined(player), "combined two dos taken over");
		check(sequence.inserted.equals(List.of(combinedNote)), "combined inserts only the combined note");
		check(sequence.activateCount == 0 && engine.performing(player), "combined without melody keeps performing");
		sequence.matchTriggers.put(combinedNote, melody);
		check(engine.attackCombined(player), "combined again taken over");
		check(sequence.inserted.size() == 2 && sequence.inserted.get(1).equals(combinedNote),
				"combined repeats a single combined note");
		check(sequence.activateCount == 1 && sequence.activated.equals(List.of(melody)),
				"combined melody activated");
		check(player.cancels == 1 && !engine.performing(player), "combined two dos completes on melody");
		check(!engine.attackCombined(player), "combined after completion returns false");
		ResourceLocation worldWeapon = id("combined_world_weapon");
		ResourceLocation worldResource = id("combined_world_resource");
		ResourceLocation worldPerform = id("combined_world_perform");
		ResourceLocation worldAttack = id("combined_world_attack");
		ResourceLocation worldLeft = id("combined_world_left");
		ResourceLocation worldCombined = id("combined_world_note");
		ResourceLocation melodyOne = id("combined_world_melody_one");
		ResourceLocation melodyTwo = id("combined_world_melody_two");
		PerformanceRegistry.bindWeapon(worldWeapon, worldResource, worldPerform);
		PerformanceRegistry.bindMoveNote(worldAttack, worldLeft);
		PerformanceRegistry.bindCombinedNote(worldWeapon, worldCombined);
		FakeSequence worldSequence = new FakeSequence(SequenceDefinition.PerformanceMode.WORLD,
				Set.of(worldLeft, worldCombined));
		worldSequence.matchTriggers.put(worldLeft, melodyOne);
		worldSequence.matchTriggers.put(worldCombined, melodyTwo);
		FakeHost worldHost = new FakeHost();
		worldHost.sequences.put(worldResource, worldSequence);
		FakePlayer worldPlayer = new FakePlayer(worldWeapon, worldAttack);
		PerformanceEngine<FakePlayer> worldEngine = new PerformanceEngine<>(worldHost);
		worldEngine.actionStarted(worldPlayer, worldAttack, 1L, null);
		check(worldEngine.perform(worldPlayer) && worldEngine.performing(worldPlayer),
				"world combined starts performance");
		check(worldSequence.activateCount == 1, "world first melody activated before combined");
		check(worldEngine.attackCombined(worldPlayer), "world combined taken over");
		check(worldSequence.inserted.equals(List.of(worldCombined)), "world combined inserts one note");
		check(worldSequence.activateCount == 2 && worldSequence.activated.contains(melodyTwo),
				"world combined activates newly matched melody");
		check(worldEngine.performing(worldPlayer), "world combined keeps performing");
		worldEngine.actionEnded(worldPlayer, worldPerform, worldPlayer.instance);
		check(!worldEngine.attackCombined(worldPlayer), "combined outside performing action false");
	}

	// 验证世界模式按动作输入 id 优先记录音符
	private static void testWorldInputNote() {
		ResourceLocation weapon = id("input_note_weapon");
		ResourceLocation resource = id("input_note_resource");
		ResourceLocation performMove = id("input_note_perform");
		ResourceLocation attackMove = id("input_note_attack");
		ResourceLocation moveNote = id("input_note_move");
		ResourceLocation inputNote = id("input_note_input");
		ResourceLocation inputId = id("input_note_secondary");
		PerformanceRegistry.bindWeapon(weapon, resource, performMove);
		PerformanceRegistry.bindMoveNote(attackMove, moveNote);
		PerformanceRegistry.bindInputNote(weapon, inputId, inputNote);
		FakeSequence sequence = new FakeSequence(SequenceDefinition.PerformanceMode.WORLD,
				Set.of(moveNote, inputNote));
		FakeHost host = new FakeHost();
		host.sequences.put(resource, sequence);
		FakePlayer player = new FakePlayer(weapon, attackMove);
		PerformanceEngine<FakePlayer> engine = new PerformanceEngine<>(host);
		engine.actionStarted(player, attackMove, 1L, inputId);
		check(sequence.played.equals(List.of(inputNote)), "input id note takes precedence");
		engine.actionStarted(player, attackMove, 2L, id("input_note_unknown"));
		check(sequence.played.size() == 2 && sequence.played.get(1).equals(moveNote),
				"unknown input falls back to move note");
		engine.actionStarted(player, attackMove, 3L, null);
		check(sequence.played.size() == 3 && sequence.played.get(2).equals(moveNote),
				"null input falls back to move note");
	}

	// 验证注册表的查询与重复绑定拒绝
	private static void testRegistryValidation() {
		ResourceLocation weapon = id("registry_weapon");
		ResourceLocation resource = id("registry_resource");
		ResourceLocation move = id("registry_perform");
		ResourceLocation note = id("registry_note");
		ResourceLocation noteTwo = id("registry_note_two");
		ResourceLocation attackMove = id("registry_attack");
		PerformanceRegistry.bindWeapon(weapon, resource, move);
		check(PerformanceRegistry.isBound(weapon), "weapon bound");
		check(resource.equals(PerformanceRegistry.getResource(weapon)), "resource lookup");
		check(move.equals(PerformanceRegistry.getPerformMove(weapon)), "perform move lookup");
		check(!PerformanceRegistry.isBound(id("registry_unknown")), "unknown weapon unbound");
		check(PerformanceRegistry.getResource(null) == null && PerformanceRegistry.getMoveNote(null) == null,
				"null lookups safe");
		expectDuplicate(new Runnable() {
			@Override
			public void run() {
				PerformanceRegistry.bindWeapon(weapon, resource, move);
			}
		});
		PerformanceRegistry.bindButtonNote(weapon, false, note);
		PerformanceRegistry.bindButtonNote(weapon, true, noteTwo);
		check(note.equals(PerformanceRegistry.getButtonNote(weapon, false)), "primary note lookup");
		check(noteTwo.equals(PerformanceRegistry.getButtonNote(weapon, true)), "secondary note lookup");
		check(PerformanceRegistry.getButtonNote(weapon, false) != null, "primary note retained");
		expectDuplicate(new Runnable() {
			@Override
			public void run() {
				PerformanceRegistry.bindButtonNote(weapon, false, noteTwo);
			}
		});
		expectDuplicate(new Runnable() {
			@Override
			public void run() {
				PerformanceRegistry.bindButtonNote(weapon, true, note);
			}
		});
		ResourceLocation combinedNote = id("registry_combined_note");
		PerformanceRegistry.bindCombinedNote(weapon, combinedNote);
		check(combinedNote.equals(PerformanceRegistry.getCombinedNote(weapon)), "combined note lookup");
		expectDuplicate(new Runnable() {
			@Override
			public void run() {
				PerformanceRegistry.bindCombinedNote(weapon, note);
			}
		});
		ResourceLocation inputId = id("registry_input");
		PerformanceRegistry.bindInputNote(weapon, inputId, note);
		check(note.equals(PerformanceRegistry.getInputNote(weapon, inputId)), "input note lookup");
		check(PerformanceRegistry.getInputNote(weapon, null) == null, "null input note safe");
		expectDuplicate(new Runnable() {
			@Override
			public void run() {
				PerformanceRegistry.bindInputNote(weapon, inputId, noteTwo);
			}
		});
		PerformanceRegistry.bindMoveNote(attackMove, note);
		check(note.equals(PerformanceRegistry.getMoveNote(attackMove)), "move note lookup");
		expectDuplicate(new Runnable() {
			@Override
			public void run() {
				PerformanceRegistry.bindMoveNote(attackMove, noteTwo);
			}
		});
		check(PerformanceRegistry.getButtonNote(id("registry_empty"), false) == null,
				"missing button notes null");
	}

	private static void expectDuplicate(Runnable action) {
		boolean thrown = false;
		try {
			action.run();
		} catch (IllegalArgumentException exception) {
			thrown = true;
		}
		check(thrown, "duplicate registration throws");
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("performance_test", path);
	}

	private static class FakeSequence implements PerformanceEngine.PerformanceSequence {
		private final SequenceDefinition.PerformanceMode mode;
		private final Set<ResourceLocation> notes;
		private final List<ResourceLocation> played = new ArrayList<>();
		private final List<ResourceLocation> inserted = new ArrayList<>();
		private final List<ResourceLocation> matched = new ArrayList<>();
		private final List<ResourceLocation> activated = new ArrayList<>();
		private final Map<ResourceLocation, ResourceLocation> matchTriggers = new HashMap<>();
		private final List<ResourceLocation> sequence = new ArrayList<>();
		private boolean insertAllowed = true;
		private int activateCount;

		// 保存测试用演奏模式与可用音符
		private FakeSequence(SequenceDefinition.PerformanceMode mode, Set<ResourceLocation> notes) {
			this.mode = mode;
			this.notes = new HashSet<>(notes);
		}

		@Override
		public SequenceDefinition.PerformanceMode getMode() {
			return mode;
		}

		@Override
		public List<ResourceLocation> getMatchedMelodies() {
			return List.copyOf(matched);
		}

		@Override
		public boolean hasNote(ResourceLocation noteId) {
			return notes.contains(noteId);
		}

		@Override
		public boolean playNote(ResourceLocation noteId) {
			played.add(noteId);
			record(noteId);
			return true;
		}

		@Override
		public boolean insertNote(ResourceLocation noteId) {
			if (!insertAllowed) {
				return false;
			}
			inserted.add(noteId);
			record(noteId);
			return true;
		}

		@Override
		public List<ResourceLocation> activateMatched() {
			activateCount++;
			activated.addAll(matched);
			return List.copyOf(matched);
		}

		// 按预设音符触发旋律匹配
		private void record(ResourceLocation noteId) {
			sequence.add(noteId);
			ResourceLocation melody = matchTriggers.get(noteId);
			if (melody != null && !matched.contains(melody)) {
				matched.add(melody);
			}
		}
	}

	private static class FakePlayer {
		private final UUID id = UUID.randomUUID();
		private boolean available = true;
		private ResourceLocation weaponId;
		private ResourceLocation attackMove;
		private ResourceLocation actionMove;
		private long instance;
		private long nextInstance;
		private boolean acting;
		private ActionStartResult nextResult = ActionStartResult.SUCCESS;
		private int starts;
		private int cancels;

		// 保存测试玩家当前武器与动作状态
		private FakePlayer(ResourceLocation weaponId, ResourceLocation attackMove) {
			this.weaponId = weaponId;
			this.attackMove = attackMove;
		}
	}

	private static class FakeHost implements PerformanceEngine.Host<FakePlayer> {
		private final Map<ResourceLocation, FakeSequence> sequences = new HashMap<>();

		@Override
		public UUID id(FakePlayer player) {
			return player.id;
		}

		@Override
		public boolean available(FakePlayer player) {
			return player.available;
		}

		@Override
		public ResourceLocation weaponId(FakePlayer player) {
			return player.weaponId;
		}

		@Override
		public PerformanceEngine.PerformanceSequence sequence(FakePlayer player, ResourceLocation resourceId) {
			return sequences.get(resourceId);
		}

		@Override
		public ActionStartResult start(FakePlayer player, ResourceLocation moveId) {
			player.starts++;
			if (player.nextResult == null || !player.nextResult.isSuccess()) {
				player.acting = false;
				return player.nextResult == null ? ActionStartResult.CANCELLED : player.nextResult;
			}
			player.acting = true;
			player.actionMove = moveId;
			player.instance = ++player.nextInstance;
			return player.nextResult;
		}

		@Override
		public long currentInstanceId(FakePlayer player) {
			return player.acting ? player.instance : 0L;
		}

		@Override
		public boolean currentAction(FakePlayer player, ResourceLocation moveId, long instanceId) {
			return player.acting && instanceId > 0L && moveId.equals(player.actionMove)
					&& player.instance == instanceId;
		}

		@Override
		public boolean cancel(FakePlayer player) {
			player.cancels++;
			boolean was = player.acting;
			player.acting = false;
			player.actionMove = null;
			return was;
		}

		@Override
		public ResourceLocation attackMove(FakePlayer player, ResourceLocation weaponId) {
			return player.attackMove;
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
		checks++;
	}
}