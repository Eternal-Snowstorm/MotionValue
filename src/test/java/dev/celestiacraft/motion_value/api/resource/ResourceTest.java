package dev.celestiacraft.motion_value.api.resource;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public class ResourceTest {
	private static final List<MelodyEffectContext> EFFECTS = new ArrayList<>();
	private static final List<SequenceInsertRule.Context> INSERTS = new ArrayList<>();
	private static final ResourceLocation EFFECT_A = id("effect_a");
	private static final ResourceLocation EFFECT_B = id("effect_b");
	private static final ResourceLocation INSERT_RULE = id("insert_rule");
	private static boolean insertAllowed = true;
	private static int checks;

	public static void main(String[] args) {
		registerEffects();
		testRegistry();
		testMeter();
		testLoadout();
		testSequence();
		testSerializationAndMirror();
		System.out.println("Weapon resource checks passed: " + checks);
	}

	private static void registerEffects() {
		WeaponResourceRegistry.registerMelodyEffect(EFFECT_A, new MelodyEffect() {
			@Override
			public void apply(MelodyEffectContext context) {
				EFFECTS.add(context);
			}
		});
		WeaponResourceRegistry.registerMelodyEffect(EFFECT_B, new MelodyEffect() {
			@Override
			public void apply(MelodyEffectContext context) {
				EFFECTS.add(context);
			}
		});
		WeaponResourceRegistry.registerInsertRule(INSERT_RULE, new SequenceInsertRule() {
			@Override
			public boolean test(Context context) {
				INSERTS.add(context);
				return insertAllowed;
			}
		});
	}

	private static void testRegistry() {
		ResourceLocation dependency = id("registry_dependency");
		ResourceLocation child = id("registry_child");
		MeterDefinition meter = MeterDefinition.builder(0, 100).initial(20).thresholds(50, 80).build();
		WeaponResourceRegistry.register(WeaponResourceDefinition.builder(dependency).meter(meter).build());
		WeaponResourceRegistry.register(WeaponResourceDefinition.builder(child).meter(meter)
				.dependsOn(dependency).build());
		expect(IllegalArgumentException.class, new Runnable() {
			@Override
			public void run() {
				WeaponResourceRegistry.register(WeaponResourceDefinition.builder(dependency).meter(meter).build());
			}
		});
		expect(IllegalArgumentException.class, new Runnable() {
			@Override
			public void run() {
				WeaponResourceRegistry.register(WeaponResourceDefinition.builder(id("registry_missing_dep"))
						.meter(meter).dependsOn(id("registry_absent")).build());
			}
		});
		expect(IllegalArgumentException.class, new Runnable() {
			@Override
			public void run() {
				MelodyDefinition melody = MelodyDefinition.builder(id("registry_bad_effect_melody"))
						.note(id("registry_bad_note")).effect(id("registry_missing_effect")).build();
				SequenceDefinition sequence = SequenceDefinition.builder()
						.note(id("registry_bad_note")).melody(melody).build();
				WeaponResourceRegistry.register(WeaponResourceDefinition.builder(id("registry_bad_effect"))
						.sequence(sequence).build());
			}
		});
		expect(IllegalArgumentException.class, new Runnable() {
			@Override
			public void run() {
				SequenceDefinition sequence = SequenceDefinition.builder()
						.note(id("registry_bad_rule_note")).insertRule(id("registry_missing_rule")).build();
				WeaponResourceRegistry.register(WeaponResourceDefinition.builder(id("registry_bad_rule"))
						.sequence(sequence).build());
			}
		});
		expect(IllegalArgumentException.class, new Runnable() {
			@Override
			public void run() {
				WeaponResourceDefinition.builder(id("registry_no_view")).build();
			}
		});
		expect(IllegalArgumentException.class, new Runnable() {
			@Override
			public void run() {
				WeaponResourceDefinition.builder(id("registry_self_dep")).meter(meter)
						.dependsOn(id("registry_self_dep")).build();
			}
		});
		ResourceLocation weaponOne = id("registry_weapon_one");
		expect(IllegalArgumentException.class, new Runnable() {
			@Override
			public void run() {
				WeaponResourceProfile.builder(weaponOne).resource(child).build();
			}
		});
		expect(IllegalArgumentException.class, new Runnable() {
			@Override
			public void run() {
				WeaponResourceProfile.builder(weaponOne).resource(id("registry_unknown")).build();
			}
		});
		expect(IllegalArgumentException.class, new Runnable() {
			@Override
			public void run() {
				WeaponResourceProfile.builder(weaponOne).meterInitial(dependency, 101).build();
			}
		});
		WeaponResourceProfile profile = WeaponResourceProfile.builder(weaponOne)
				.meterInitial(child, 50).meterInitial(dependency, 10).resource(dependency).build();
		check(profile.getBindings().get(0).getResourceId().equals(dependency), "dependency initialized first");
		check(profile.getBindings().get(1).getResourceId().equals(child), "dependent initialized second");
		WeaponResourceRegistry.bind(weaponOne, profile);
		check(WeaponResourceRegistry.getProfile(weaponOne) == profile, "profile lookup");
		expect(IllegalArgumentException.class, new Runnable() {
			@Override
			public void run() {
				WeaponResourceRegistry.bind(weaponOne, profile);
			}
		});
		expect(IllegalArgumentException.class, new Runnable() {
			@Override
			public void run() {
				WeaponResourceRegistry.bind(id("registry_wrong_weapon"), profile);
			}
		});
	}

	private static void testMeter() {
		ResourceLocation resource = id("meter_fuel");
		ResourceLocation weapon = id("meter_weapon");
		MeterDefinition definition = MeterDefinition.builder(0, 100).initial(20).thresholds(50, 80).build();
		WeaponResourceRegistry.register(WeaponResourceDefinition.builder(resource).meter(definition).build());
		WeaponResourceProfile profile = WeaponResourceProfile.builder(weapon)
				.meterInitial(resource, 30).build();
		WeaponResourceRegistry.bind(weapon, profile);
		Recorder recorder = new Recorder();
		ResourceSession session = new ResourceSession(profile, null, null, true, recorder, recorder);
		ResourceSession.Slot slot = session.getSlot(resource);
		MeterView view = new MeterView(session, slot);
		check(view.get() == 30, "meter profile initial");
		check(view.getMin() == 0 && view.getMax() == 100, "meter bounds");
		check(view.getStage() == 0 && view.getStageCount() == 3, "meter stages");
		check(view.canConsume(30) && !view.canConsume(31), "meter can consume");
		view.set(55);
		check(view.get() == 55 && view.getStage() == 1, "meter set clamp and stage");
		check(recorder.count(WeaponResourceEvents.MeterBeforeChange.class) == 1, "meter before event");
		check(recorder.count(WeaponResourceEvents.MeterChanged.class) == 1, "meter changed event");
		check(recorder.count(WeaponResourceEvents.MeterStageChanged.class) == 1, "meter stage event");
		WeaponResourceEvents.MeterChanged changed = recorder.last(WeaponResourceEvents.MeterChanged.class);
		check(changed.getOldValue() == 30 && changed.getNewValue() == 55, "meter changed values");
		check(changed.getOldStage() == 0 && changed.getNewStage() == 1, "meter changed stages");
		check(changed.getOperation() == WeaponResourceEvents.MeterOperation.SET, "meter set operation");
		check(recorder.syncs == 1, "meter sync on change");
		int before = recorder.events.size();
		view.set(55);
		check(recorder.events.size() == before && recorder.syncs == 1, "meter no-op without events");
		view.set(200);
		check(view.get() == 100 && view.getStage() == 2, "meter upper clamp");
		check(view.add(-60) == 40 && view.getStage() == 0, "meter add negative");
		check(view.add(Integer.MAX_VALUE) == 100, "meter add overflow clamp");
		check(view.add(Integer.MIN_VALUE) == 0, "meter add underflow clamp");
		view.set(70);
		check(view.consume(30) == 30 && view.get() == 40, "meter consume partial");
		check(view.consume(1000) == 40 && view.get() == 0, "meter consume saturates");
		check(recorder.last(WeaponResourceEvents.MeterChanged.class).getOperation()
				== WeaponResourceEvents.MeterOperation.CONSUME, "meter consume operation");
		expect(IllegalArgumentException.class, new Runnable() {
			@Override
			public void run() {
				view.consume(-1);
			}
		});
		int syncBeforeZero = recorder.syncs;
		check(view.consume(0) == 0 && recorder.syncs == syncBeforeZero, "meter zero consume");
		view.set(90);
		view.reset();
		check(view.get() == 30, "meter reset to profile initial");
		check(recorder.last(WeaponResourceEvents.MeterChanged.class).getOperation()
				== WeaponResourceEvents.MeterOperation.RESET, "meter reset operation");
		Recorder cancel = new Recorder();
		cancel.cancelTypes.add(WeaponResourceEvents.MeterBeforeChange.class);
		ResourceSession blocked = new ResourceSession(profile, null, null, true, cancel, cancel);
		MeterView blockedView = new MeterView(blocked, blocked.getSlot(resource));
		blockedView.set(80);
		check(blockedView.get() == 30 && cancel.syncs == 0, "meter pre cancel");
		CompoundTag tag = session.toTag();
		Recorder mirrorRecorder = new Recorder();
		ResourceSession mirror = ResourceSession.fromTag(profile, null, null, tag, mirrorRecorder, mirrorRecorder);
		MeterView mirrorView = new MeterView(mirror, mirror.getSlot(resource));
		check(mirrorView.get() == 30 && mirrorRecorder.syncs == 0, "meter mirror read");
		expect(IllegalStateException.class, new Runnable() {
			@Override
			public void run() {
				mirrorView.set(10);
			}
		});
		expect(IllegalStateException.class, new Runnable() {
			@Override
			public void run() {
				mirrorView.reset();
			}
		});
		session.detach();
		expect(IllegalStateException.class, new Runnable() {
			@Override
			public void run() {
				view.get();
			}
		});
	}

	private static void testLoadout() {
		ResourceLocation resource = id("loadout_ammo");
		ResourceLocation category = id("loadout_bullet");
		ResourceLocation first = id("loadout_first");
		ResourceLocation second = id("loadout_second");
		ResourceLocation third = id("loadout_third");
		CompoundTag mapping = new CompoundTag();
		mapping.putString("kind", "fire");
		LoadoutDefinition definition = LoadoutDefinition.builder(category)
				.option(first, 5, id("loadout_first_item"), mapping)
				.option(second, 10)
				.option(third, 3).build();
		mapping.putString("kind", "changed");
		check(definition.getOption(first).getCategory().equals(category), "loadout option category");
		check(definition.getOption(first).getItemId().equals(id("loadout_first_item")), "loadout item mapping");
		check("fire".equals(definition.getOption(first).getNbt().getString("kind")), "loadout nbt copy");
		WeaponResourceRegistry.register(WeaponResourceDefinition.builder(resource).loadout(definition).build());
		ResourceLocation weapon = id("loadout_weapon");
		WeaponResourceProfile profile = WeaponResourceProfile.builder(weapon)
				.loadout(resource, WeaponResourceProfile.LoadoutProfile.builder()
						.option(first, 8).option(second, 4).initial(first, 4).build()).build();
		WeaponResourceRegistry.bind(weapon, profile);
		Recorder recorder = new Recorder();
		ResourceSession session = new ResourceSession(profile, null, null, true, recorder, recorder);
		LoadoutView view = new LoadoutView(session, session.getSlot(resource));
		check(view.getCategory().equals(category), "loadout view category");
		check(view.getAvailableOptions().equals(List.of(first, second)), "loadout subset options");
		check(view.getOptions().size() == 2 && view.getOption(third) == null, "loadout option lookup");
		check(view.getSelected().equals(first) && view.getLoaded() == 4 && view.getCapacity() == 8, "loadout initial");
		check(view.load(2) == 2 && view.getLoaded() == 6, "loadout partial load");
		check(recorder.last(WeaponResourceEvents.LoadoutChanged.class).getOperation()
				== WeaponResourceEvents.LoadoutOperation.LOAD, "loadout load operation");
		check(view.load(100) == 2 && view.getLoaded() == 8, "loadout load cap");
		int sync = recorder.syncs;
		check(view.load(0) == 0 && view.reload() == 0 && recorder.syncs == sync, "loadout full reload no-op");
		check(view.unload() == 8 && view.getLoaded() == 0, "loadout unload");
		check(!view.select(first) && view.getSelected().equals(first), "loadout same select");
		sync = recorder.syncs;
		check(view.select(second) && view.getLoaded() == 0 && view.getCapacity() == 4, "loadout switch");
		check(recorder.syncs == sync + 1, "loadout switch sync");
		check(recorder.last(WeaponResourceEvents.LoadoutChanged.class).getOldSelected().equals(first)
				&& recorder.last(WeaponResourceEvents.LoadoutChanged.class).getNewSelected().equals(second),
				"loadout switch event");
		check(view.load(3) == 3, "loadout load second");
		view.setLoaded(100);
		check(view.getLoaded() == 4, "loadout set loaded clamp");
		expect(IllegalArgumentException.class, new Runnable() {
			@Override
			public void run() {
				view.setLoaded(-1);
			}
		});
		check(view.canConsume(4) && !view.canConsume(5), "loadout can consume");
		check(view.consume(2) == 2 && view.getLoaded() == 2, "loadout consume partial");
		check(recorder.last(WeaponResourceEvents.LoadoutChanged.class).getOperation()
				== WeaponResourceEvents.LoadoutOperation.CONSUME, "loadout consume operation");
		check(view.consume(100) == 2 && view.getLoaded() == 0, "loadout consume saturates");
		check(view.consume(0) == 0, "loadout zero consume");
		expect(IllegalArgumentException.class, new Runnable() {
			@Override
			public void run() {
				view.select(third);
			}
		});
		view.setLoaded(2);
		view.reset();
		check(view.getSelected().equals(first) && view.getLoaded() == 4, "loadout reset");
		check(recorder.last(WeaponResourceEvents.LoadoutChanged.class).getOperation()
				== WeaponResourceEvents.LoadoutOperation.RESET, "loadout reset operation");
		Recorder cancel = new Recorder();
		cancel.cancelTypes.add(WeaponResourceEvents.LoadoutBeforeChange.class);
		ResourceSession blocked = new ResourceSession(profile, null, null, true, cancel, cancel);
		LoadoutView blockedView = new LoadoutView(blocked, blocked.getSlot(resource));
		check(blockedView.unload() == 0 && blockedView.getLoaded() == 4 && cancel.syncs == 0, "loadout pre cancel");
		ResourceLocation defaultWeapon = id("loadout_default_weapon");
		WeaponResourceProfile defaults = WeaponResourceProfile.builder(defaultWeapon).resource(resource).build();
		Recorder defaultsRecorder = new Recorder();
		ResourceSession defaultSession = new ResourceSession(defaults, null, null, true,
				defaultsRecorder, defaultsRecorder);
		LoadoutView defaultView = new LoadoutView(defaultSession, defaultSession.getSlot(resource));
		check(defaultView.getAvailableOptions().equals(List.of(first, second, third)), "loadout default options");
		check(defaultView.getSelected() == null && defaultView.getLoaded() == 0, "loadout no default selection");
		check(defaultView.load(5) == 0 && defaultView.reload() == 0, "loadout unselected load no-op");
		defaultView.setLoaded(0);
		expect(IllegalStateException.class, new Runnable() {
			@Override
			public void run() {
				defaultView.setLoaded(1);
			}
		});
		check(defaultView.select(second) && defaultView.getCapacity() == 10, "loadout select default capacity");
		check(defaultView.load(100) == 10, "loadout default capacity load");
		ResourceSession mirror = ResourceSession.fromTag(profile, null, null, session.toTag(), cancel, cancel);
		LoadoutView mirrorView = new LoadoutView(mirror, mirror.getSlot(resource));
		expect(IllegalStateException.class, new Runnable() {
			@Override
			public void run() {
				mirrorView.consume(1);
			}
		});
	}

	private static void testSequence() {
		ResourceLocation resource = id("sequence_horn");
		ResourceLocation noteOne = id("sequence_note_one");
		ResourceLocation noteTwo = id("sequence_note_two");
		ResourceLocation specialNote = id("sequence_note_special");
		ResourceLocation melodyPair = id("sequence_pair");
		ResourceLocation melodyRepeat = id("sequence_repeat");
		ResourceLocation melodyHidden = id("sequence_hidden");
		MelodyDefinition pair = MelodyDefinition.builder(melodyPair).note(noteOne).note(noteTwo)
				.duration(10).maxDuration(25).refresh(MelodyDefinition.RefreshMode.REFRESH)
				.scope(MelodyDefinition.Scope.PARTY).encore(5).effect(EFFECT_A).build();
		MelodyDefinition repeat = MelodyDefinition.builder(melodyRepeat).note(noteOne).note(noteTwo)
				.repeat(2).duration(8).maxDuration(20).refresh(MelodyDefinition.RefreshMode.EXTEND)
				.scope(MelodyDefinition.Scope.AREA).counter(true).encore(5).effect(EFFECT_B).build();
		MelodyDefinition hidden = MelodyDefinition.builder(melodyHidden).note(noteOne)
				.duration(5).maxDuration(5).build();
		SequenceDefinition definition = SequenceDefinition.builder()
				.note(noteOne).note(noteTwo).note(specialNote, true)
				.melody(pair).melody(repeat).melody(hidden).insertRule(INSERT_RULE).build();
		WeaponResourceRegistry.register(WeaponResourceDefinition.builder(resource).sequence(definition).build());
		ResourceLocation weapon = id("sequence_weapon");
		WeaponResourceProfile profile = WeaponResourceProfile.builder(weapon)
				.sequence(resource, WeaponResourceProfile.SequenceProfile.builder()
						.availableNotes(List.of(noteOne, noteTwo))
						.availableMelodies(List.of(melodyPair, melodyRepeat))
						.mode(SequenceDefinition.PerformanceMode.TWO_DOS)
						.matchWindow(10).queueLimit(4).encoreQueueLimit(2).build()).build();
		WeaponResourceRegistry.bind(weapon, profile);
		ResourceLocation worldWeapon = id("sequence_world_weapon");
		WeaponResourceProfile worldProfile = WeaponResourceProfile.builder(worldWeapon)
				.sequence(resource, WeaponResourceProfile.SequenceProfile.builder()
						.mode(SequenceDefinition.PerformanceMode.WORLD)
						.matchWindow(20).queueLimit(8).encoreQueueLimit(1).build()).build();
		WeaponResourceRegistry.bind(worldWeapon, worldProfile);
		expect(IllegalArgumentException.class, new Runnable() {
			@Override
			public void run() {
				WeaponResourceProfile.builder(id("sequence_bad_queue"))
						.sequence(resource, WeaponResourceProfile.SequenceProfile.builder()
								.queueLimit(1).build()).build();
			}
		});
		ResourceSession worldSession = new ResourceSession(worldProfile, null, null, true, new Recorder(), new Recorder());
		SequenceView worldView = new SequenceView(worldSession, worldSession.getSlot(resource));
		check(worldView.getMode() == SequenceDefinition.PerformanceMode.WORLD, "sequence world mode");
		check(worldView.getMatchWindowTicks() == 20 && worldView.getQueueLimit() == 8
				&& worldView.getEncoreQueueLimit() == 1, "sequence world config");
		check(worldView.getAvailableNotes().size() == 3 && worldView.getAvailableMelodies().size() == 3,
				"sequence default available lists");

		EFFECTS.clear();
		INSERTS.clear();
		Recorder recorder = new Recorder();
		ResourceSession session = new ResourceSession(profile, null, null, true, recorder, recorder);
		ResourceSession.Slot slot = session.getSlot(resource);
		SequenceView view = new SequenceView(session, slot);
		check(view.getMode() == SequenceDefinition.PerformanceMode.TWO_DOS, "sequence two dos mode");
		check(view.getAvailableNotes().equals(List.of(noteOne, noteTwo)), "sequence available notes subset");
		check(view.getAvailableMelodies().equals(List.of(melodyPair, melodyRepeat)), "sequence melodies subset");
		check(view.getMatchWindowTicks() == 10 && view.getQueueLimit() == 4 && view.getEncoreQueueLimit() == 2,
				"sequence config values");
		check(view.getNote(noteOne) != null && !view.getNote(noteOne).isSpecial(), "sequence normal note");
		check(view.getNote(specialNote) != null && view.getNote(specialNote).isSpecial(), "sequence special note");
		check(view.getMelody(melodyHidden) == null, "sequence unavailable melody hidden");
		check(view.getMelody(melodyPair) == pair, "sequence melody definition lookup");
		expect(IllegalArgumentException.class, new Runnable() {
			@Override
			public void run() {
				view.playNote(specialNote);
			}
		});
		expect(IllegalArgumentException.class, new Runnable() {
			@Override
			public void run() {
				view.playNote(id("sequence_unknown_note"));
			}
		});
		expect(IllegalArgumentException.class, new Runnable() {
			@Override
			public void run() {
				view.activate(melodyHidden);
			}
		});
		check(!view.activate(melodyPair), "sequence activate unmatched");
		int sync = recorder.syncs;
		check(view.playNote(noteOne) && view.getSequence().equals(List.of(noteOne)), "sequence first note");
		check(recorder.syncs == sync + 1, "sequence note sync");
		WeaponResourceEvents.NotePlayed notePlayed = recorder.last(WeaponResourceEvents.NotePlayed.class);
		check(notePlayed.getNoteId().equals(noteOne) && notePlayed.getSequence().equals(List.of(noteOne)),
				"sequence note event");
		check(view.playNote(noteTwo) && view.getMatchedMelodies().equals(List.of(melodyPair)), "sequence pair matched");
		check(recorder.last(WeaponResourceEvents.MelodyMatched.class).getMelodyId().equals(melodyPair),
				"sequence matched event");
		check(!view.activate(melodyRepeat), "sequence only matched melody activates");
		check(view.activate(melodyPair) && view.isActive(melodyPair) && view.getRemainingTicks(melodyPair) == 10,
				"sequence activate");
		check(recorder.last(WeaponResourceEvents.MelodyActivated.class).getRemainingTicks() == 10,
				"sequence activate event");
		check(EFFECTS.size() == 1 && EFFECTS.get(0).getPhase() == MelodyEffectContext.Phase.ACTIVATE,
				"sequence activate effect");
		check(EFFECTS.get(0).getMelody().getScope() == MelodyDefinition.Scope.PARTY, "sequence effect scope");
		session.tick();
		check(view.getRemainingTicks(melodyPair) == 9, "sequence tick countdown");
		check(EFFECTS.size() == 2 && EFFECTS.get(1).getPhase() == MelodyEffectContext.Phase.TICK
				&& EFFECTS.get(1).getRemainingTicks() == 9, "sequence tick effect");
		check(view.activate(melodyPair) && view.getRemainingTicks(melodyPair) == 10, "sequence refresh reset");
		check(recorder.last(WeaponResourceEvents.MelodyRefreshed.class).isEncore() == false, "sequence refresh event");
		check(EFFECTS.get(EFFECTS.size() - 1).getPhase() == MelodyEffectContext.Phase.REFRESH, "sequence refresh effect");
		check(view.playNote(noteOne), "sequence third note");
		check(view.playNote(noteTwo), "sequence fourth note");
		check(view.getMatchedMelodies().equals(List.of(melodyPair, melodyRepeat)), "sequence multiple matched");
		List<ResourceLocation> activated = view.activateMatched();
		check(activated.equals(List.of(melodyPair, melodyRepeat)), "sequence activate matched list");
		check(view.getActiveMelodies().equals(List.of(melodyPair, melodyRepeat)), "sequence multiple active");
		check(view.getRemainingTicks(melodyRepeat) == 8, "sequence repeat melody duration");
		MelodyEffectContext repeatEffect = EFFECTS.get(EFFECTS.size() - 1);
		check(repeatEffect.getPhase() == MelodyEffectContext.Phase.ACTIVATE
				&& repeatEffect.getMelody().isCounter(), "sequence counter melody metadata");
		check(repeatEffect.getMelody().getScope() == MelodyDefinition.Scope.AREA, "sequence area scope");
		session.tick();
		check(view.getRemainingTicks(melodyPair) == 9 && view.getRemainingTicks(melodyRepeat) == 7,
				"sequence multiple countdown");
		check(view.activate(melodyRepeat) && view.getRemainingTicks(melodyRepeat) == 15, "sequence extend refresh");
		check(view.activate(melodyRepeat) && view.getRemainingTicks(melodyRepeat) == 20, "sequence extend cap");
		check(view.queueEncore(melodyRepeat), "sequence queue encore");
		check(view.queueEncore(melodyRepeat), "sequence queue encore again");
		check(!view.queueEncore(melodyRepeat), "sequence encore queue limit");
		check(view.getEncoreQueue().equals(List.of(melodyRepeat, melodyRepeat)), "sequence encore queue contents");
		session.tick();
		check(view.getRemainingTicks(melodyRepeat) == 19 && view.getRemainingTicks(melodyPair) == 8,
				"sequence countdown before encore");
		sync = recorder.syncs;
		check(view.performEncore().equals(melodyRepeat) && view.getRemainingTicks(melodyRepeat) == 20,
				"sequence encore extends to cap");
		check(recorder.last(WeaponResourceEvents.MelodyRefreshed.class).isEncore(), "sequence encore event");
		check(EFFECTS.get(EFFECTS.size() - 1).getPhase() == MelodyEffectContext.Phase.ENCORE,
				"sequence encore effect");
		check(recorder.syncs > sync, "sequence encore sync");
		check(view.performEncore().equals(melodyRepeat) && view.getEncoreQueue().isEmpty(), "sequence encore at cap");
		check(view.performEncore() == null, "sequence encore empty");
		view.clearSequence();
		check(view.getSequence().isEmpty() && view.getMatchedMelodies().isEmpty(), "sequence clear notes");
		check(view.getActiveMelodies().equals(List.of(melodyPair, melodyRepeat)), "sequence clear keeps active");
		view.clearActiveMelodies();
		check(view.getActiveMelodies().isEmpty() && view.getEncoreQueue().isEmpty(), "sequence clear active");
		check(recorder.count(WeaponResourceEvents.MelodyEnded.class) == 2
				&& recorder.last(WeaponResourceEvents.MelodyEnded.class).getReason()
						== WeaponResourceEvents.MelodyEndReason.CLEARED, "sequence clear end event");
		check(EFFECTS.get(EFFECTS.size() - 1).getPhase() == MelodyEffectContext.Phase.END, "sequence end effect");

		EFFECTS.clear();
		check(view.playNote(noteOne) && view.playNote(noteTwo), "sequence window prepare");
		check(view.activate(melodyPair), "sequence window activate");
		for (int index = 0; index < 9; index++) {
			session.tick();
		}
		check(view.getSequence().equals(List.of(noteOne, noteTwo)) && view.isMatched(melodyPair)
				&& view.getRemainingTicks(melodyPair) == 1, "sequence inside match window");
		session.tick();
		check(view.getSequence().isEmpty() && view.getMatchedMelodies().isEmpty()
				&& view.getActiveMelodies().isEmpty(), "sequence window expiry and melody end");
		check(recorder.last(WeaponResourceEvents.MelodyEnded.class).getReason()
				== WeaponResourceEvents.MelodyEndReason.EXPIRED, "sequence expired event");
		check(EFFECTS.get(EFFECTS.size() - 1).getPhase() == MelodyEffectContext.Phase.END, "sequence expired effect");

		Recorder limitRecorder = new Recorder();
		ResourceSession limitSession = new ResourceSession(profile, null, null, true, limitRecorder, limitRecorder);
		SequenceView limitView = new SequenceView(limitSession, limitSession.getSlot(resource));
		limitView.playNote(noteOne);
		limitView.playNote(noteTwo);
		limitView.playNote(noteOne);
		limitView.playNote(noteTwo);
		check(limitView.getSequence().size() == 4 && limitView.isMatched(melodyRepeat), "sequence queue full matched");
		limitView.playNote(noteOne);
		check(limitView.getSequence().equals(List.of(noteTwo, noteOne, noteTwo, noteOne))
				&& limitView.getMatchedMelodies().isEmpty(), "sequence queue limit trim");

		EFFECTS.clear();
		INSERTS.clear();
		insertAllowed = true;
		Recorder insertRecorder = new Recorder();
		ResourceSession insertSession = new ResourceSession(profile, null, null, true, insertRecorder, insertRecorder);
		SequenceView insertView = new SequenceView(insertSession, insertSession.getSlot(resource));
		check(insertView.canInsertNote(noteOne), "sequence insert rule allow");
		check(INSERTS.size() == 1 && INSERTS.get(0).getNoteId().equals(noteOne)
				&& INSERTS.get(0).getSequence().isEmpty() && INSERTS.get(0).getMode()
						== SequenceDefinition.PerformanceMode.TWO_DOS, "sequence insert context");
		check(insertView.insertNote(noteOne) && insertView.getSequence().equals(List.of(noteOne)),
				"sequence insert note");
		check(insertView.insertNote(noteTwo) && insertView.isMatched(melodyPair), "sequence insert matches");
		insertAllowed = false;
		sync = insertRecorder.syncs;
		int eventCount = insertRecorder.events.size();
		check(!insertView.canInsertNote(noteOne) && !insertView.insertNote(noteOne), "sequence insert rule veto");
		check(insertRecorder.syncs == sync && insertRecorder.events.size() == eventCount,
				"sequence insert veto no change");
		insertAllowed = true;

		Recorder noteCancel = new Recorder();
		noteCancel.cancelTypes.add(WeaponResourceEvents.NoteBeforePlayed.class);
		ResourceSession cancelledSession = new ResourceSession(profile, null, null, true, noteCancel, noteCancel);
		SequenceView cancelledView = new SequenceView(cancelledSession, cancelledSession.getSlot(resource));
		check(!cancelledView.playNote(noteOne) && cancelledView.getSequence().isEmpty()
				&& noteCancel.syncs == 0, "sequence note pre cancel");

		EFFECTS.clear();
		Recorder resetRecorder = new Recorder();
		ResourceSession resetSession = new ResourceSession(profile, null, null, true, resetRecorder, resetRecorder);
		SequenceView resetView = new SequenceView(resetSession, resetSession.getSlot(resource));
		resetView.playNote(noteOne);
		resetView.playNote(noteTwo);
		resetView.activate(melodyPair);
		resetView.queueEncore(melodyPair);
		resetSession.tick();
		resetView.clearSequence();
		resetView.playNote(noteOne);
		resetView.reset();
		check(resetView.getSequence().isEmpty() && resetView.getMatchedMelodies().isEmpty()
				&& resetView.getActiveMelodies().isEmpty() && resetView.getEncoreQueue().isEmpty(),
				"sequence reset clears all");
		check(resetRecorder.last(WeaponResourceEvents.MelodyEnded.class).getReason()
				== WeaponResourceEvents.MelodyEndReason.RESET, "sequence reset end event");
		check(EFFECTS.get(EFFECTS.size() - 1).getPhase() == MelodyEffectContext.Phase.END, "sequence reset effect");
		resetView.playNote(noteOne);
		resetView.playNote(noteTwo);
		resetView.activate(melodyPair);
		resetSession.detach();
		int ended = EFFECTS.size();
		check(resetRecorder.last(WeaponResourceEvents.MelodyEnded.class).getReason()
				== WeaponResourceEvents.MelodyEndReason.CLEARED, "weapon removal ends melody");
		check(EFFECTS.get(ended - 1).getPhase() == MelodyEffectContext.Phase.END, "weapon removal ends effect");
		resetSession.detach();
		check(EFFECTS.size() == ended, "weapon cleanup is idempotent");
	}

	private static void testSerializationAndMirror() {
		ResourceLocation resource = id("combined_resource");
		ResourceLocation noteOne = id("combined_note_one");
		ResourceLocation noteTwo = id("combined_note_two");
		ResourceLocation melody = id("combined_melody");
		ResourceLocation optionOne = id("combined_option_one");
		ResourceLocation optionTwo = id("combined_option_two");
		MeterDefinition meter = MeterDefinition.builder(0, 100).initial(10).thresholds(50).build();
		LoadoutDefinition loadout = LoadoutDefinition.builder(id("combined_category"))
				.option(optionOne, 5).option(optionTwo, 6).build();
		MelodyDefinition melodyDefinition = MelodyDefinition.builder(melody).note(noteOne).note(noteTwo)
				.duration(12).maxDuration(30).refresh(MelodyDefinition.RefreshMode.EXTEND)
				.scope(MelodyDefinition.Scope.PARTY).encore(4).effect(EFFECT_A).build();
		SequenceDefinition sequence = SequenceDefinition.builder()
				.note(noteOne).note(noteTwo).melody(melodyDefinition).insertRule(INSERT_RULE).build();
		WeaponResourceRegistry.register(WeaponResourceDefinition.builder(resource)
				.meter(meter).loadout(loadout).sequence(sequence).build());
		ResourceLocation weapon = id("combined_weapon");
		WeaponResourceProfile profile = WeaponResourceProfile.builder(weapon)
				.meterInitial(resource, 25)
				.loadout(resource, WeaponResourceProfile.LoadoutProfile.builder()
						.option(optionOne, 4).option(optionTwo, 6).initial(optionOne, 2).build())
				.sequence(resource, WeaponResourceProfile.SequenceProfile.builder()
						.availableNotes(List.of(noteOne, noteTwo)).availableMelodies(List.of(melody))
						.mode(SequenceDefinition.PerformanceMode.WORLD)
						.matchWindow(50).queueLimit(8).encoreQueueLimit(3).build()).build();
		WeaponResourceRegistry.bind(weapon, profile);
		Recorder recorder = new Recorder();
		ResourceSession session = new ResourceSession(profile, null, null, true, recorder, recorder);
		ResourceSession.Slot slot = session.getSlot(resource);
		MeterView meterView = new MeterView(session, slot);
		LoadoutView loadoutView = new LoadoutView(session, slot);
		SequenceView sequenceView = new SequenceView(session, slot);
		meterView.set(80);
		loadoutView.load(2);
		sequenceView.playNote(noteOne);
		sequenceView.playNote(noteTwo);
		sequenceView.activate(melody);
		sequenceView.queueEncore(melody);
		session.tick();
		CompoundTag tag = session.toTag();
		check(tag.getInt("version") == 1, "resource tag version");
		check(tag.getString("weapon").equals(weapon.toString()), "resource tag weapon");
		CompoundTag resources = tag.getCompound("resources");
		check(resources.contains(resource.toString()), "resource tag entry");
		Recorder mirrorRecorder = new Recorder();
		ResourceSession mirror = ResourceSession.fromTag(profile, null, null, tag, mirrorRecorder, mirrorRecorder);
		MeterView mirrorMeter = new MeterView(mirror, mirror.getSlot(resource));
		LoadoutView mirrorLoadout = new LoadoutView(mirror, mirror.getSlot(resource));
		SequenceView mirrorSequence = new SequenceView(mirror, mirror.getSlot(resource));
		check(mirrorMeter.get() == 80, "combined mirror meter");
		check(mirrorLoadout.getSelected().equals(optionOne) && mirrorLoadout.getLoaded() == 4,
				"combined mirror loadout");
		check(mirrorSequence.getSequence().equals(List.of(noteOne, noteTwo)), "combined mirror notes");
		check(mirrorSequence.getMatchedMelodies().equals(List.of(melody)), "combined mirror matched");
		check(mirrorSequence.getActiveMelodies().equals(List.of(melody))
				&& mirrorSequence.getRemainingTicks(melody) == 11, "combined mirror active");
		check(mirrorSequence.getEncoreQueue().equals(List.of(melody)), "combined mirror encore");
		check(mirrorRecorder.syncs == 0 && mirrorRecorder.events.isEmpty(), "combined mirror silent");
		expect(IllegalStateException.class, new Runnable() {
			@Override
			public void run() {
				mirrorMeter.add(1);
			}
		});
		expect(IllegalStateException.class, new Runnable() {
			@Override
			public void run() {
				mirrorLoadout.select(optionTwo);
			}
		});
		expect(IllegalStateException.class, new Runnable() {
			@Override
			public void run() {
				mirrorSequence.playNote(noteOne);
			}
		});
		expect(IllegalStateException.class, new Runnable() {
			@Override
			public void run() {
				mirrorSequence.activate(melody);
			}
		});
		expect(IllegalStateException.class, new Runnable() {
			@Override
			public void run() {
				mirrorSequence.queueEncore(melody);
			}
		});
		expect(IllegalStateException.class, new Runnable() {
			@Override
			public void run() {
				mirrorSequence.performEncore();
			}
		});
		expect(IllegalStateException.class, new Runnable() {
			@Override
			public void run() {
				mirrorSequence.clearSequence();
			}
		});
		expect(IllegalStateException.class, new Runnable() {
			@Override
			public void run() {
				mirrorSequence.reset();
			}
		});
		expect(IllegalStateException.class, new Runnable() {
			@Override
			public void run() {
				mirrorLoadout.reset();
			}
		});
		expect(IllegalStateException.class, new Runnable() {
			@Override
			public void run() {
				mirrorMeter.reset();
			}
		});

		CompoundTag bad = new CompoundTag();
		bad.putInt("version", 1);
		CompoundTag badResources = new CompoundTag();
		CompoundTag badData = new CompoundTag();
		badData.putInt("meter", 9999);
		badData.putString("selected", id("combined_unknown_option").toString());
		badData.putInt("loaded", 5);
		ListTag badNotes = new ListTag();
		badNotes.add(StringTag.valueOf(id("combined_unknown_note").toString()));
		badNotes.add(StringTag.valueOf(noteOne.toString()));
		badNotes.add(StringTag.valueOf(noteTwo.toString()));
		badData.put("notes", badNotes);
		ListTag badActive = new ListTag();
		CompoundTag activeOne = new CompoundTag();
		activeOne.putString("id", melody.toString());
		activeOne.putInt("remaining", 999);
		badActive.add(activeOne);
		CompoundTag activeUnknown = new CompoundTag();
		activeUnknown.putString("id", id("combined_unknown_melody").toString());
		activeUnknown.putInt("remaining", 5);
		badActive.add(activeUnknown);
		CompoundTag activeNegative = new CompoundTag();
		activeNegative.putString("id", melody.toString());
		activeNegative.putInt("remaining", -3);
		badActive.add(activeNegative);
		badData.put("active", badActive);
		ListTag badEncore = new ListTag();
		badEncore.add(StringTag.valueOf(id("combined_unknown_melody").toString()));
		badEncore.add(StringTag.valueOf(melody.toString()));
		badData.put("encore", badEncore);
		badResources.put(resource.toString(), badData);
		bad.put("resources", badResources);
		Recorder badRecorder = new Recorder();
		ResourceSession badMirror = ResourceSession.fromTag(profile, null, null, bad, badRecorder, badRecorder);
		MeterView badMeter = new MeterView(badMirror, badMirror.getSlot(resource));
		LoadoutView badLoadout = new LoadoutView(badMirror, badMirror.getSlot(resource));
		SequenceView badSequence = new SequenceView(badMirror, badMirror.getSlot(resource));
		check(badMeter.get() == 100, "mirror clamps meter");
		check(badLoadout.getSelected() == null && badLoadout.getLoaded() == 0, "mirror drops unknown option");
		check(badSequence.getSequence().equals(List.of(noteOne, noteTwo)) && badSequence.isMatched(melody),
				"mirror filters notes and recomputes matched");
		check(badSequence.getActiveMelodies().equals(List.of(melody))
				&& badSequence.getRemainingTicks(melody) == 30, "mirror filters active and clamps duration");
		check(badSequence.getEncoreQueue().equals(List.of(melody)), "mirror filters encore");
		check(badRecorder.syncs == 0 && badRecorder.events.isEmpty(), "bad mirror silent");
		session.detach();
		expect(IllegalStateException.class, new Runnable() {
			@Override
			public void run() {
				sequenceView.getSequence();
			}
		});
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("test_resource", path);
	}

	private static void expect(Class<? extends RuntimeException> type, Runnable test) {
		try {
			test.run();
		} catch (RuntimeException exception) {
			check(type.isInstance(exception), "expected " + type.getSimpleName() + " got " + exception);
			return;
		}
		throw new AssertionError("Expected " + type.getName());
	}

	private static void check(boolean value, String description) {
		if (!value) {
			throw new AssertionError(description);
		}
		checks++;
	}

	private static class Recorder implements Consumer<WeaponResourceEvents.WeaponResourceEvent>, Runnable {
		final List<WeaponResourceEvents.WeaponResourceEvent> events = new ArrayList<>();
		final List<Class<?>> cancelTypes = new ArrayList<>();
		int syncs;

		@Override
		public void accept(WeaponResourceEvents.WeaponResourceEvent event) {
			events.add(event);
			for (Class<?> type : cancelTypes) {
				if (type.isInstance(event)) {
					event.setCanceled(true);
				}
			}
		}

		@Override
		public void run() {
			syncs++;
		}

		int count(Class<?> type) {
			int count = 0;
			for (WeaponResourceEvents.WeaponResourceEvent event : events) {
				if (type.isInstance(event)) {
					count++;
				}
			}
			return count;
		}

		<T extends WeaponResourceEvents.WeaponResourceEvent> T last(Class<T> type) {
			for (int index = events.size() - 1; index >= 0; index--) {
				if (type.isInstance(events.get(index))) {
					return type.cast(events.get(index));
				}
			}
			throw new AssertionError("Missing event " + type.getSimpleName());
		}
	}
}