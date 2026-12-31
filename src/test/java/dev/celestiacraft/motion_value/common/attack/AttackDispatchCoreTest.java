package dev.celestiacraft.motion_value.common.attack;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.celestiacraft.motion_value.api.attack.AttackSegmentHandle;
import dev.celestiacraft.motion_value.api.attack.AttackSegmentRuntime;
import dev.celestiacraft.motion_value.api.attack.AttackSettings;
import dev.celestiacraft.motion_value.api.attack.DamageInput;
import dev.celestiacraft.motion_value.api.attack.HitStopPolicy;
import dev.celestiacraft.motion_value.api.attack.PartSelectionStrategy;
import dev.celestiacraft.motion_value.api.attack.SharpnessTier;
import dev.celestiacraft.motion_value.api.attack.WorldVolume;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.move.MoveRegistry;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import top.matcha.somatics.api.damage.AttackForm;
import top.matcha.somatics.api.damage.HitReceipt;
import top.matcha.somatics.api.damage.ResolutionOutcome;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public class AttackDispatchCoreTest {
	private static final ResourceLocation WEAPON = id("blade");
	private static final ResourceLocation MOVE = id("combo");
	private static final ResourceLocation OVERLAP_MOVE = id("overlap");
	private static int checks;
	private static final String OWNER = "{\"kind\":\"weapon\",\"attack\":100,\"multiplier\":1}";
	private static final String COMBO = """
			{"attacker":"test:blade","type":"test:slash","action":{"duration":12},"segments":[
			{"group":"first","windows":[{"start":2,"end":4},{"start":6,"end":7}],"hit_stop":3,
			"volumes":[{"shape":"sphere","radius":1}],
			"damage":{"motion_value":25,"channels":[{"id":"motion_value:slash","damage_type":"test:cut"}]}},
			{"group":"second","windows":[{"start":8,"end":10}],"hit_stop":5,
			"volumes":[{"shape":"sphere","radius":1}],
			"damage":{"motion_value":30,"channels":[{"id":"motion_value:slash","damage_type":"test:cut"}]}}]}
			""";
	private static final String OVERLAP = """
			{"attacker":"test:blade","type":"test:slash","action":{"duration":6},"segments":[
			{"group":"a","windows":[{"start":2,"end":4}],"volumes":[{"shape":"sphere","radius":1}],
			"damage":{"channels":[{"id":"motion_value:slash","damage_type":"test:cut"}]}},
			{"group":"b","windows":[{"start":2,"end":4}],"volumes":[{"shape":"sphere","radius":1}],
			"damage":{"channels":[{"id":"motion_value:slash","damage_type":"test:cut"}]}}]}
			""";

	public static void main(String[] args) {
		testSignatures();
		testSchedulingAndRecords();
		testOverlappingStarts();
		testSettlement();
		testStaleHandleAndInterrupt();
		testTeleportAndPose();
		testSettingsDefaults();
		testHostCandidates();
		testCacheClearing();
		System.out.println("Attack dispatch core checks passed: " + checks);
	}

	private static void testSignatures() {
		try {
			Method tick = AttackDispatcher.class.getMethod("tick", LivingEntity.class, MoveDefinition.class,
					AttackSegmentRuntime.class, int.class, RuleValues.class);
			check(tick.getReturnType() == int.class && Modifier.isStatic(tick.getModifiers())
					&& Modifier.isPublic(tick.getModifiers()), "tick contract signature");
			Method end = AttackDispatcher.class.getMethod("end", AttackSegmentRuntime.class);
			check(end.getReturnType() == void.class && Modifier.isStatic(end.getModifiers())
					&& Modifier.isPublic(end.getModifiers()), "end contract signature");
			Method levelTick = AttackCacheEvents.class.getMethod("onLevelTick", TickEvent.LevelTickEvent.class);
			check(Modifier.isStatic(levelTick.getModifiers()), "level tick cache listener");
			Method stopping = AttackCacheEvents.class.getMethod("onServerStopping", ServerStoppingEvent.class);
			check(Modifier.isStatic(stopping.getModifiers()), "server stopping cache listener");
		} catch (NoSuchMethodException exception) {
			throw new AssertionError("Required dispatcher contract method missing", exception);
		}
	}

	private static void testSchedulingAndRecords() {
		MoveDefinition move = load(COMBO);
		UUID attacker = UUID.randomUUID();
		AttackSegmentRuntime runtime = new AttackSegmentRuntime(attacker, move);
		AttackRuntimeState state = new AttackRuntimeState(runtime, move.getId());
		check(state.acceptTick(0), "accept tick 0");
		check(!state.acceptTick(0), "duplicate tick ignored");
		check(state.plan(move, 0).isEmpty(), "pre-window tick 0");
		check(state.acceptTick(1), "accept tick 1");
		check(state.plan(move, 1).isEmpty(), "pre-window tick 1");
		check(state.acceptTick(2), "accept tick 2");
		List<SegmentPlan> plans = state.plan(move, 2);
		check(plans.size() == 1 && plans.get(0).isNewSegment() && plans.get(0).getSegmentIndex() == 0, "segment 0 starts at tick 2");
		AttackSegmentHandle first = state.startSegment(0);
		check(runtime.getActiveSegment().isPresent()
				&& runtime.getActiveSegment().get().getSegmentToken() == first.getSegmentToken(), "active handle matches");
		UUID target = UUID.randomUUID();
		Optional<HitReceipt> settled = Optional.of(receipt(ResolutionOutcome.SETTLED, false));
		check(AttackSettlement.classify(runtime, first, target, false, settled) == AttackSettlement.Classification.RESOLVED,
				"settled hit resolves target");
		check(runtime.isTargetResolved(first, target), "resolved target recorded");
		check(!state.acceptTick(2), "duplicate tick 2 ignored");
		check(state.acceptTick(3), "accept tick 3");
		plans = state.plan(move, 3);
		check(plans.size() == 1 && !plans.get(0).isNewSegment() && plans.get(0).getSegmentIndex() == 0, "same segment keeps running");
		check(state.getActiveHandle().getSegmentToken() == first.getSegmentToken(), "token shared across ticks");
		check(runtime.isTargetResolved(first, target), "record shared across ticks");
		state.commitPose(new Vec3(0.0D, 0.0D, 0.0D), null,
				List.of(WorldVolume.sphere(Vec3.ZERO, 1.0D)));
		check(state.getPreviousVolumes() != null, "pose committed for sweep");
		check(state.acceptTick(4), "accept gap tick 4");
		check(state.plan(move, 4).isEmpty(), "tick 4 outside windows");
		state.clearPrevious();
		check(state.getPreviousVolumes() == null && state.getPreviousAnchor() == null
				&& state.getPreviousDimension() == null, "empty frame clears previous pose");
		check(runtime.isTargetResolved(first, target), "empty frame keeps segment record");
		check(state.getActiveHandle().getSegmentToken() == first.getSegmentToken(), "empty frame keeps active handle");
		check(state.acceptTick(5), "accept gap tick 5");
		check(state.plan(move, 5).isEmpty(), "tick 5 outside windows");
		check(state.acceptTick(6), "accept tick 6");
		plans = state.plan(move, 6);
		check(plans.size() == 1 && !plans.get(0).isNewSegment() && plans.get(0).getSegmentIndex() == 0, "second window shares segment");
		check(state.getActiveHandle().getSegmentToken() == first.getSegmentToken(), "second window keeps token");
		check(state.getPreviousVolumes() == null, "second window starts without stale pose");
		check(runtime.isTargetResolved(first, target), "second window keeps record");
		check(state.acceptTick(7), "accept gap tick 7");
		check(state.plan(move, 7).isEmpty(), "tick 7 outside windows");
		check(state.acceptTick(8), "accept tick 8");
		plans = state.plan(move, 8);
		check(plans.size() == 1 && plans.get(0).isNewSegment() && plans.get(0).getSegmentIndex() == 1, "next segment starts");
		AttackSegmentHandle second = state.startSegment(1);
		check(second.getSegmentToken() != first.getSegmentToken(), "next segment gets new token");
		check(!runtime.isActive(first), "old handle inactive");
		check(!runtime.isTargetResolved(first, target), "old segment record hidden");
		check(!runtime.isTargetResolved(second, target), "next segment records reset");
		check(runtime.isActive(second), "second segment active");
		check(AttackSettlement.classify(runtime, second, target, false, settled) == AttackSettlement.Classification.RESOLVED
				&& runtime.isTargetResolved(second, target), "reset allows same target again");
		check(AttackRuntimeState.hasWindow(move.getSegments().get(0), 2) && !AttackRuntimeState.hasWindow(move.getSegments().get(0), 4)
				&& AttackRuntimeState.hasWindow(move.getSegments().get(0), 6), "half-open windows");
		check(AttackRuntimeState.firstStart(move.getSegments().get(0)) == 2
				&& AttackRuntimeState.firstStart(move.getSegments().get(1)) == 8, "first start per segment");
		runtime.endSegment(state.getActiveHandle());
		check(runtime.getActiveSegment().isEmpty(), "ending active segment removes it");
	}

	private static void testOverlappingStarts() {
		MoveDefinition move = load(OVERLAP);
		AttackSegmentRuntime runtime = new AttackSegmentRuntime(UUID.randomUUID(), move);
		AttackRuntimeState state = new AttackRuntimeState(runtime, move.getId());
		state.acceptTick(2);
		List<SegmentPlan> plans = state.plan(move, 2);
		check(plans.size() == 2 && plans.get(0).getSegmentIndex() == 0 && plans.get(1).getSegmentIndex() == 1,
				"overlapping segments planned in index order");
		check(plans.get(0).isNewSegment() && plans.get(1).isNewSegment(), "both overlapping segments are new");
		AttackSegmentHandle first = state.startSegment(0);
		AttackSegmentHandle second = state.startSegment(1);
		check(first.getSegmentToken() != second.getSegmentToken() && runtime.isActive(second) && !runtime.isActive(first),
				"later segment supersedes earlier handle");
		check(state.hasStarted(0) && state.hasStarted(1), "started segments tracked");
	}

	private static void testSettlement() {
		MoveDefinition move = load(COMBO);
		AttackSegmentRuntime runtime = new AttackSegmentRuntime(UUID.randomUUID(), move);
		AttackRuntimeState state = new AttackRuntimeState(runtime, move.getId());
		state.acceptTick(2);
		AttackSegmentHandle handle = state.startSegment(0);
		UUID blocked = UUID.randomUUID();
		check(AttackSettlement.markBlocked(runtime, handle, blocked), "blocked recorded through callback");
		check(AttackSettlement.classify(runtime, handle, blocked, true, Optional.of(receipt(ResolutionOutcome.SETTLED, false)))
				== AttackSettlement.Classification.BLOCKED, "chip block receipt stays blocked");
		check(runtime.isTargetBlocked(handle, blocked) && !runtime.isTargetResolved(handle, blocked),
				"chip block is never marked resolved");
		UUID missedByEvade = UUID.randomUUID();
		check(AttackSettlement.classify(runtime, handle, missedByEvade, false, Optional.empty())
				== AttackSettlement.Classification.NONE, "evaded or cancelled is none");
		check(!runtime.isTargetBlocked(handle, missedByEvade) && !runtime.isTargetResolved(handle, missedByEvade),
				"evaded is not recorded");
		UUID consumed = UUID.randomUUID();
		AttackSettlement.markBlocked(runtime, handle, consumed);
		check(AttackSettlement.classify(runtime, handle, consumed, true, Optional.empty())
				== AttackSettlement.Classification.BLOCKED, "consumed without receipt is blocked");
		check(!runtime.isTargetResolved(handle, consumed), "consumed is not resolved");
		ResolutionOutcome[] ineffective = {ResolutionOutcome.PREVIEW, ResolutionOutcome.CANCELLED,
				ResolutionOutcome.DUPLICATE, ResolutionOutcome.TARGET_UNAVAILABLE, ResolutionOutcome.INVALIDATED};
		for (ResolutionOutcome outcome : ineffective) {
			UUID target = UUID.randomUUID();
			check(AttackSettlement.classify(runtime, handle, target, false, Optional.of(receipt(outcome, false)))
					== AttackSettlement.Classification.NONE, "ineffective outcome " + outcome);
			check(!runtime.isTargetResolved(handle, target), "ineffective not resolved " + outcome);
		}
		UUID invalidated = UUID.randomUUID();
		check(AttackSettlement.classify(runtime, handle, invalidated, false,
				Optional.of(receipt(ResolutionOutcome.SETTLED, true))) == AttackSettlement.Classification.NONE,
				"invalidated settled receipt is not effective");
		check(!runtime.isTargetResolved(handle, invalidated), "invalidated is not resolved");
		UUID effective = UUID.randomUUID();
		check(AttackSettlement.isEffective(receipt(ResolutionOutcome.SETTLED, false)), "settled receipt effective");
		check(AttackSettlement.classify(runtime, handle, effective, false, Optional.of(receipt(ResolutionOutcome.SETTLED, false)))
				== AttackSettlement.Classification.RESOLVED && runtime.isTargetResolved(handle, effective),
				"unblocked settled receipt resolves");
	}

	private static void testStaleHandleAndInterrupt() {
		MoveDefinition move = load(COMBO);
		AttackSegmentRuntime runtime = new AttackSegmentRuntime(UUID.randomUUID(), move);
		AttackRuntimeState state = new AttackRuntimeState(runtime, move.getId());
		state.acceptTick(2);
		AttackSegmentHandle stale = state.startSegment(0);
		runtime.endSegment(stale);
		UUID target = UUID.randomUUID();
		check(!AttackSettlement.markBlocked(runtime, stale, target), "stale onBlocked write ignored");
		check(AttackSettlement.classify(runtime, stale, target, false, Optional.of(receipt(ResolutionOutcome.SETTLED, false)))
				== AttackSettlement.Classification.NONE, "stale classification does not write");
		check(AttackSettlement.classify(runtime, stale, target, true, Optional.of(receipt(ResolutionOutcome.SETTLED, false)))
				== AttackSettlement.Classification.NONE, "stale blocked callback does not classify");
		check(!runtime.isTargetBlocked(stale, target) && !runtime.isTargetResolved(stale, target),
				"stale handle holds no records");
		AttackSegmentRuntime supersededRuntime = new AttackSegmentRuntime(UUID.randomUUID(), move);
		AttackRuntimeState supersededState = new AttackRuntimeState(supersededRuntime, move.getId());
		supersededState.acceptTick(2);
		AttackSegmentHandle oldHandle = supersededState.startSegment(0);
		AttackSegmentHandle newHandle = supersededRuntime.beginNextSegment(1);
		UUID supersededTarget = UUID.randomUUID();
		check(!AttackSettlement.markBlocked(supersededRuntime, oldHandle, supersededTarget),
				"superseded onBlocked write ignored");
		check(AttackSettlement.classify(supersededRuntime, oldHandle, supersededTarget, false,
				Optional.of(receipt(ResolutionOutcome.SETTLED, false))) == AttackSettlement.Classification.NONE,
				"superseded classification does not write");
		check(!supersededRuntime.isTargetBlocked(newHandle, supersededTarget)
				&& !supersededRuntime.isTargetResolved(newHandle, supersededTarget), "new segment untouched by stale write");
	}

	private static void testTeleportAndPose() {
		AttackSettings settings = AttackSettings.defaults();
		check(!settings.getTeleportDetector().isDiscontinuous(null, Vec3.ZERO, new Vec3(8.0D, 0.0D, 0.0D),
				null, null), "within teleport threshold");
		check(settings.getTeleportDetector().isDiscontinuous(null, Vec3.ZERO, new Vec3(8.01D, 0.0D, 0.0D),
				null, null), "beyond teleport threshold");
		settings.setTeleportDistance(2.0D);
		check(settings.getTeleportDetector().isDiscontinuous(null, Vec3.ZERO, new Vec3(3.0D, 0.0D, 0.0D),
				null, null), "custom teleport distance");
		settings.setTeleportDetector((actor, previous, current, previousDimension, currentDimension) -> {
			return true;
		});
		check(settings.getTeleportDetector().isDiscontinuous(null, Vec3.ZERO, Vec3.ZERO, null, null),
				"custom teleport detector overrides");
		MoveDefinition move = load(COMBO);
		AttackSegmentRuntime runtime = new AttackSegmentRuntime(UUID.randomUUID(), move);
		AttackRuntimeState state = new AttackRuntimeState(runtime, move.getId());
		state.commitPose(Vec3.ZERO, null, List.of(WorldVolume.sphere(Vec3.ZERO, 1.0D)));
		check(state.getPreviousVolumes().size() == 1 && state.getPreviousAnchor() == Vec3.ZERO
				&& state.getPreviousDimension() == null, "pose stored with anchor and dimension");
		state.acceptTick(2);
		state.plan(move, 2);
		state.startSegment(0);
		check(state.getPreviousVolumes() == null, "new segment discards previous pose");
		UUID target = UUID.randomUUID();
		check(AttackSettlement.classify(runtime, state.getActiveHandle(), target, false,
				Optional.of(receipt(ResolutionOutcome.SETTLED, false))) == AttackSettlement.Classification.RESOLVED,
				"record before teleport");
		state.commitPose(Vec3.ZERO, null, List.of(WorldVolume.sphere(Vec3.ZERO, 1.0D)));
		state.clearPrevious();
		check(state.getPreviousVolumes() == null && runtime.isTargetResolved(state.getActiveHandle(), target),
				"teleport discards pose but keeps segment records");
	}

	private static void testSettingsDefaults() {
		AttackSettings settings = AttackSettings.defaults();
		check(settings.getPartSelectionStrategy() == PartSelectionStrategy.WEAKNESS_FIRST, "default strategy");
		check(settings.getHitStopPolicy() == HitStopPolicy.MAX, "default hit stop policy");
		check(settings.getModifierSources().size() == 2
				&& settings.getModifierSources().contains(AttackSettings.WEAPON_ENHANCEMENT)
				&& settings.getModifierSources().contains(AttackSettings.PASSIVE_SKILLS),
				"default modifier sources include 09 enhancement and 14A skills");
		settings.setPartSelectionStrategy(PartSelectionStrategy.DISTANCE_FIRST);
		check(settings.getPartSelectionStrategy() == PartSelectionStrategy.DISTANCE_FIRST, "strategy configurable");
		settings.setHitStopPolicy(HitStopPolicy.SUM);
		check(settings.getHitStopPolicy() == HitStopPolicy.SUM, "hit stop policy configurable");
		settings.setDefaultDamage(SharpnessTier.BLUE, AttackForm.MELEE, Set.of(id("trait")), Set.of(id("cut")),
				45, 30.0D);
		check(settings.getDefaultSharpness() == SharpnessTier.BLUE && settings.getDefaultForm() == AttackForm.MELEE,
				"default damage fields configurable");
		AttackSettings.DamageInputProvider provider = (hit) -> {
			return new DamageInput(SharpnessTier.RED, AttackForm.PROJECTILE, Set.of());
		};
		settings.setDamageInputProvider(provider);
		check(settings.getDamageInputProvider() == provider, "damage input provider replaceable");
		AttackSettings.ModifierSource extra = (hit) -> {
			return new ArrayList<>();
		};
		settings.addModifierSource(extra);
		check(settings.getModifierSources().size() == 3 && settings.getModifierSources().contains(extra),
				"extra modifier source appended for later modules");
		settings.setModifierSources(List.of(extra));
		check(settings.getModifierSources().size() == 1 && settings.getModifierSources().contains(extra),
				"modifier sources replaceable");
		check(settings.getHitStopPredicate().shouldPause(true, false, false), "blocked pauses by default");
		check(settings.getHitStopPredicate().shouldPause(false, true, false), "effective hit pauses by default");
		check(!settings.getHitStopPredicate().shouldPause(false, false, true), "ineffective receipt no pause");
		expectIllegal(() -> { settings.setPartTieEpsilon(-1.0D); }, "negative part epsilon");
		expectIllegal(() -> { settings.setTeleportDistance(0.0D); }, "non-positive teleport distance");
	}

	private static void testHostCandidates() {
		check(AttackHostCandidates.merge(List.of(5, 2, 5), List.of(2, 9)).equals(List.of(2, 5, 9)),
				"direct and part hosts merge dedupe sorted");
		check(AttackHostCandidates.merge(List.of(), List.of(7)).equals(List.of(7)),
				"part-only host included even when host box misses query");
		check(AttackHostCandidates.merge(List.of(3), List.of()).equals(List.of(3)), "direct host kept");
		check(AttackHostCandidates.merge(List.of(3, 3), List.of(3)).equals(List.of(3)), "host and its parts dedupe");
		check(AttackHostCandidates.merge(List.of(-1), List.of()).isEmpty(), "invalid ids ignored");
		check(AttackHostCandidates.merge(List.of(), List.of()).isEmpty(), "empty merge");
	}

	@SuppressWarnings("unchecked")
	private static void testCacheClearing() {
		try {
			Field field = AttackDispatcher.class.getDeclaredField("ENTITY_CACHE");
			field.setAccessible(true);
			Map<Object, Object> cache = (Map<Object, Object>) field.get(null);
			cache.put(new Object(), new Object());
			AttackDispatcher.clearEntityCache();
			check(cache.isEmpty(), "clearEntityCache releases retained levels and entities");
		} catch (ReflectiveOperationException exception) {
			throw new AssertionError("Entity cache field missing", exception);
		}
	}

	private static HitReceipt receipt(ResolutionOutcome outcome, boolean invalidated) {
		return new HitReceipt(outcome, 0.0F, 0.0F, invalidated, null, -1, Set.of(), -1, -1, false, false,
				false, null, Map.of(), null, null, false, false, null, false, 0.0D, 0.0D, 0.0D, false,
				Map.of(), Set.of(), Set.of());
	}

	private static MoveDefinition load(String definition) {
		ResourceLocation id = definition.equals(COMBO) ? MOVE : OVERLAP_MOVE;
		MoveRegistry.INSTANCE.reload(Map.of(WEAPON, json(OWNER)), Map.of(id, json(definition)), (message) -> {
			throw new AssertionError(message);
		});
		return MoveRegistry.INSTANCE.snapshot().move(id).orElseThrow();
	}

	private static JsonObject json(String value) {
		return JsonParser.parseString(value).getAsJsonObject();
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("test", path);
	}

	private static void expectIllegal(Runnable action, String label) {
		try {
			action.run();
		} catch (IllegalArgumentException exception) {
			checks++;
			return;
		}
		throw new AssertionError("Expected IllegalArgumentException: " + label);
	}

	private static void check(boolean ok, String label) {
		if (!ok) {
			throw new AssertionError(label);
		}
		checks++;
	}
}