package dev.celestiacraft.motion_value.api.action;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.celestiacraft.motion_value.api.attack.AttackSegmentRuntime;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.move.MoveRegistry;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class CameraSnapshotTest {
	private static final ResourceLocation WEAPON = id("blade");
	private static final ResourceLocation CAMERA_MOVE = id("camera_move");
	private static final ResourceLocation PLAIN_MOVE = id("plain_move");
	private static final ResourceLocation TRACK = id("track");
	private static final ResourceLocation VARIANT_TRACK = id("variant_track");
	private static final ResourceLocation TAG_A = id("tag_a");
	private static final ResourceLocation TAG_B = id("tag_b");
	private static final ResourceLocation TAG_V = id("tag_v");
	private static final String ATTACKER = "{\"kind\":\"weapon\",\"attack\":100}";
	private static final String CAMERA_DEFINITION = """
			{"attacker":"test_camera:blade","type":"test_camera:slash","action":{"duration":4},
			"presentation":{"animation":"test_camera:swing","camera":"test_camera:track"},
			"camera_strength":0.75,"camera_tags":["test_camera:tag_a","test_camera:tag_b"],
			"variants":[{"when":{"type":"chance","value":1},
			"override":{"camera_strength":0.5,"camera_tags":["test_camera:tag_v"],
			"presentation":{"camera":"test_camera:variant_track"}}}]}
			""";
	private static final String PLAIN_DEFINITION = """
			{"attacker":"test_camera:blade","type":"test_camera:slash","action":{"duration":2}}
			""";
	private static int checks;

	public static void main(String[] args) {
		testDefinitionsAndVariants();
		testDefinitionValidation();
		testSnapshotConstructors();
		testActionCorePropagation();
		System.out.println("Camera snapshot checks passed: " + checks);
	}

	private static void testDefinitionsAndVariants() {
		List<String> errors = load(CAMERA_DEFINITION, PLAIN_DEFINITION);
		check(errors.isEmpty(), "camera definitions load: " + errors);
		MoveDefinition base = MoveRegistry.INSTANCE.snapshot().move(CAMERA_MOVE).orElseThrow();
		check(TRACK.equals(base.getPresentation().get("camera")), "presentation camera reused");
		check(base.getCameraStrength() == 0.75D, "camera strength parsed");
		check(base.getCameraTags().equals(Set.of(TAG_A, TAG_B)), "camera tags parsed");
		MoveDefinition selected = variantOf(base);
		check(selected != base, "variant selected");
		check(VARIANT_TRACK.equals(selected.getPresentation().get("camera")), "variant camera track");
		check(selected.getPresentation().get("animation").equals(id("swing")), "presentation merge keeps animation");
		check(selected.getCameraStrength() == 0.5D, "variant camera strength");
		check(selected.getCameraTags().equals(Set.of(TAG_V)), "variant camera tags");
		check(base.getCameraStrength() == 0.75D && base.getCameraTags().equals(Set.of(TAG_A, TAG_B)),
				"variant does not mutate base");
		MoveDefinition plain = MoveRegistry.INSTANCE.snapshot().move(PLAIN_MOVE).orElseThrow();
		check(plain.getCameraStrength() == 1.0D && plain.getCameraTags().isEmpty(), "camera defaults");
		check(plain.getPresentation().get("camera") == null, "no camera track by default");
	}

	private static void testDefinitionValidation() {
		List<String> errors = new ArrayList<>();
		MoveRegistry.INSTANCE.reload(Map.of(WEAPON, json(ATTACKER)), Map.of(id("bad_strength"),
				json("{\"attacker\":\"test_camera:blade\",\"type\":\"test_camera:slash\",\"action\":{\"duration\":1},\"camera_strength\":\"loud\"}"),
				id("bad_duplicate"),
				json("{\"attacker\":\"test_camera:blade\",\"type\":\"test_camera:slash\",\"action\":{\"duration\":1},\"camera_tags\":[\"test_camera:a\",\"test_camera:a\"]}"),
				id("bad_variant"),
				json("{\"attacker\":\"test_camera:blade\",\"type\":\"test_camera:slash\",\"action\":{\"duration\":1},\"variants\":[{\"when\":{\"type\":\"chance\",\"value\":1},\"override\":{\"camera_strength\":false}}]}")),
				errors::add);
		check(errors.size() == 3, "invalid camera fields rejected: " + errors);
		check(errors.stream().anyMatch((message) -> {
			return message.contains("camera_strength");
		}), "invalid strength reported");
		check(errors.stream().anyMatch((message) -> {
			return message.contains("Duplicate camera_tags");
		}), "duplicate tags reported");
		check(errors.stream().anyMatch((message) -> {
			return message.contains("bad_variant") && message.contains("camera_strength");
		}), "variant invalid strength reported");
		load(CAMERA_DEFINITION, PLAIN_DEFINITION);
	}

	private static void testSnapshotConstructors() {
		check(ActionSnapshot.NONE.getCameraTrack() == null && ActionSnapshot.NONE.getCameraStrength() == 1.0D
				&& ActionSnapshot.NONE.getCameraTags().isEmpty(), "NONE camera defaults");
		ActionSnapshot idle = ActionSnapshot.idle(3, null);
		check(idle.getCameraTrack() == null && idle.getCameraStrength() == 1.0D && idle.getCameraTags().isEmpty(),
				"idle camera defaults");
		ActionSnapshot basic = new ActionSnapshot(true, 1, null, PLAIN_MOVE, 2L, 0, 4, 0, ActionPhase.ACTIVE);
		check(basic.getCameraTrack() == null && basic.getCameraStrength() == 1.0D && basic.getCameraTags().isEmpty(),
				"legacy constructor defaults");
		ActionSnapshot aiming = new ActionSnapshot(true, 1, null, PLAIN_MOVE, 2L, 0, 4, 0, ActionPhase.ACTIVE,
				null, 0, 0, 0, false, false, null, null, true);
		check(aiming.isAiming() && aiming.getCameraStrength() == 1.0D && aiming.getCameraTags().isEmpty(),
				"aiming constructor defaults");
		Set<ResourceLocation> mutable = new HashSet<>();
		mutable.add(TAG_A);
		ActionSnapshot full = new ActionSnapshot(true, 2, UUID.randomUUID(), CAMERA_MOVE, 9L, 1, 4, 0,
				ActionPhase.ACTIVE, null, 0, 0, 0, false, false, null, null, true, TRACK, 0.4D, mutable);
		mutable.add(TAG_B);
		check(TRACK.equals(full.getCameraTrack()) && full.getCameraStrength() == 0.4D, "full camera fields");
		check(full.getCameraTags().equals(Set.of(TAG_A)), "camera tags defensive copy");
		ActionSnapshot untracked = new ActionSnapshot(true, 2, null, CAMERA_MOVE, 9L, 1, 4, 0, ActionPhase.ACTIVE,
				null, 0, 0, 0, false, false, null, null, false, null, 2.0D, Set.of());
		check(untracked.getCameraTrack() == null && untracked.getCameraTags().isEmpty(), "nullable track and empty tags");
		expectIllegal(() -> {
			new ActionSnapshot(true, 2, null, CAMERA_MOVE, 9L, 1, 4, 0, ActionPhase.ACTIVE, null, 0, 0, 0,
					false, false, null, null, false, TRACK, Double.NaN, Set.of());
		}, "nan strength");
		expectIllegal(() -> {
			new ActionSnapshot(true, 2, null, CAMERA_MOVE, 9L, 1, 4, 0, ActionPhase.ACTIVE, null, 0, 0, 0,
					false, false, null, null, false, TRACK, Double.POSITIVE_INFINITY, Set.of());
		}, "infinite strength");
		try {
			new ActionSnapshot(true, 2, null, CAMERA_MOVE, 9L, 1, 4, 0, ActionPhase.ACTIVE, null, 0, 0, 0,
					false, false, null, null, false, TRACK, 1.0D, null);
			throw new AssertionError("expected null camera tags rejection");
		} catch (NullPointerException expected) {
			checks++;
		}
	}

	private static void testActionCorePropagation() {
		SmallHooks hooks = new SmallHooks();
		ActionCore core = new ActionCore(hooks);
		FakeActor actor = new FakeActor(new UUID(5L, 6L), 21);
		ActionStartResult result = core.start(actor, CAMERA_MOVE, null);
		check(result == ActionStartResult.SUCCESS, "camera move starts: " + result);
		check(!hooks.preStarts.isEmpty() && !hooks.started.isEmpty(), "start hooks called");
		assertCamera(hooks.preStarts.get(0), "planned snapshot");
		assertCamera(hooks.started.get(0), "started snapshot");
		assertCamera(core.snapshot(actor), "live snapshot");
		check(core.interrupt(actor, ActionInterruptReason.CANCELLED), "action interrupted");
		check(!hooks.interrupted.isEmpty(), "interrupted snapshot sent");
		ActionSnapshot ended = hooks.interrupted.get(0);
		check(!ended.isActive() && ended.getCameraTrack() == null && ended.getCameraStrength() == 1.0D
				&& ended.getCameraTags().isEmpty(), "ended snapshot clears camera reference");
		ActionSnapshot idle = core.snapshot(actor);
		check(!idle.isActive() && idle.getCameraStrength() == 1.0D && idle.getCameraTags().isEmpty(),
				"idle after interrupt");
	}

	private static void assertCamera(ActionSnapshot snapshot, String label) {
		check(snapshot.isActive(), label + " active");
		check(VARIANT_TRACK.equals(snapshot.getCameraTrack()), label + " variant camera track");
		check(snapshot.getCameraStrength() == 0.5D, label + " variant camera strength");
		check(snapshot.getCameraTags().equals(Set.of(TAG_V)), label + " variant camera tags");
	}

	private static List<String> load(String camera, String plain) {
		List<String> errors = new ArrayList<>();
		MoveRegistry.INSTANCE.reload(Map.of(WEAPON, json(ATTACKER)),
				Map.of(CAMERA_MOVE, json(camera), PLAIN_MOVE, json(plain)), errors::add);
		return errors;
	}

	// 通过反射读取首个变体定义, 避免依赖服务端线程校验
	private static MoveDefinition variantOf(MoveDefinition base) {
		try {
			Field variantsField = MoveDefinition.class.getDeclaredField("variants");
			variantsField.setAccessible(true);
			List<?> variants = (List<?>) variantsField.get(base);
			Object variant = variants.get(0);
			Field definitionField = variant.getClass().getDeclaredField("definition");
			definitionField.setAccessible(true);
			return (MoveDefinition) definitionField.get(variant);
		} catch (ReflectiveOperationException exception) {
			throw new AssertionError("variant definition is not accessible", exception);
		}
	}

	private static JsonObject json(String value) {
		return JsonParser.parseString(value).getAsJsonObject();
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("test_camera", path);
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

	private static class FakeActor implements ActionCore.ActorHandle {
		private final UUID uuid;
		private final int entityId;
		private final List<ActionSnapshot> syncs = new ArrayList<>();

		// 创建无实体的测试持有者
		private FakeActor(UUID uuid, int entityId) {
			this.uuid = uuid;
			this.entityId = entityId;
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
			return true;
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
			return WEAPON;
		}

		@Override
		@Nullable
		public ActionStartResult startFailure() {
			return null;
		}

		@Override
		@Nullable
		public ActionInterruptReason invalidationReason(@Nullable ItemStack weapon) {
			return null;
		}

		@Override
		public Object levelKey() {
			return "level";
		}

		@Override
		public void sync(ActionSnapshot snapshot) {
			syncs.add(snapshot);
		}
	}

	private static class SmallHooks implements ActionCore.Hooks {
		private final List<ActionSnapshot> preStarts = new ArrayList<>();
		private final List<ActionSnapshot> started = new ArrayList<>();
		private final List<ActionSnapshot> interrupted = new ArrayList<>();

		@Override
		@Nullable
		public MoveDefinition findMove(ResourceLocation id) {
			return MoveRegistry.INSTANCE.snapshot().move(id).orElse(null);
		}

		@Override
		public MoveDefinition selectVariant(MoveDefinition move, RuleContext context) {
			return variantOf(move);
		}

		@Override
		public void updateWindows(ActionCore.ActorHandle actor, MoveDefinition move, int tick) {
		}

		@Override
		public void clearWindows(ActionCore.ActorHandle actor) {
		}

		@Override
		public int tickAttack(ActionCore.ActorHandle actor, MoveDefinition move, AttackSegmentRuntime runtime,
				int tick, RuleValues values) {
			return 0;
		}

		@Override
		public void endAttack(AttackSegmentRuntime runtime) {
		}

		@Override
		public boolean preStart(ActionContext context, ActionSnapshot snapshot) {
			preStarts.add(snapshot);
			return true;
		}

		@Override
		public void started(ActionContext context, ActionSnapshot snapshot) {
			started.add(snapshot);
		}

		@Override
		public void phaseChanged(ActionContext context, ActionPhase previous, ActionPhase phase, ActionSnapshot snapshot) {
		}

		@Override
		public void ended(ActionContext context, ActionSnapshot snapshot) {
		}

		@Override
		public void interrupted(ActionContext context, ActionInterruptReason reason, ActionSnapshot snapshot) {
			interrupted.add(snapshot);
		}
	}
}