package dev.celestiacraft.motion_value.client;

import dev.celestiacraft.motion_value.api.attack.AttackDamage;
import dev.celestiacraft.motion_value.api.feedback.HitFeedback;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.List;
import java.util.Set;

public class FeedbackQueueTest {
	private static final ResourceLocation CHANNEL = ResourceLocation.fromNamespaceAndPath("test", "cut");
	private static int checks;

	public static void main(String[] args) {
		orderAndExpiry();
		visualGrouping();
		layoutAndStyle();
		System.out.println("Feedback queue checks passed: " + checks);
	}

	private static HitFeedback hit(long epoch, long sequence, float amount, boolean weak, ResourceLocation critical) {
		return new HitFeedback(epoch, sequence, 1, null, -1, Vec3.ZERO, amount, critical, weak, null,
				List.of(new HitFeedback.Channel(CHANNEL, 3)), Set.of());
	}

	private static void orderAndExpiry() {
		FeedbackQueue queue = new FeedbackQueue();
		HitFeedback zero = hit(4, 1, 0.0F, true, AttackDamage.NORMAL);
		check(queue.accept(zero, true));
		check(!queue.accept(zero, true));
		check(queue.groups(false, false, 0.0F).size() == 1);
		check(queue.groups(false, true, 0.0F).isEmpty());
		check(queue.snapshot().equals(List.of(zero)));
		check(queue.accept(hit(4, 3, 0.5F, true, AttackDamage.NORMAL), false));
		check(!queue.accept(hit(4, 2, 1.0F, true, AttackDamage.NORMAL), true));
		check(queue.snapshot().size() == 1);
		check(queue.accept(hit(5, 1, 1.0F, true, AttackDamage.NORMAL), true));
		check(queue.snapshot().size() == 1);
		check(!queue.accept(hit(4, 20, 0.0F, true, AttackDamage.NORMAL), true));
		queue.clear(false);
		check(!queue.accept(zero, true));
		queue.clear(true);
		check(queue.accept(zero, true));
		for (int index = 2; index <= FeedbackQueue.LIMIT + 1; index++) {
			queue.accept(hit(4, index, 4.0F, false, AttackDamage.NORMAL), true);
		}
		check(queue.snapshot().size() == FeedbackQueue.LIMIT);
		check(queue.snapshot().get(0).getSequence() == 2);
		for (int tick = 1; tick < FeedbackQueue.LIFETIME; tick++) {
			queue.tick();
		}
		check(queue.snapshot().size() == FeedbackQueue.LIMIT);
		queue.tick();
		check(queue.snapshot().isEmpty());
	}

	private static void visualGrouping() {
		FeedbackQueue queue = new FeedbackQueue();
		HitFeedback first = hit(1, 1, 1.25F, true, AttackDamage.BOOSTED);
		queue.accept(first, true);
		queue.accept(hit(1, 2, 0.1F, true, AttackDamage.BOOSTED), true);
		queue.accept(hit(1, 3, 4.0F, false, AttackDamage.BOOSTED), true);
		queue.accept(hit(1, 4, 7.0F, true, AttackDamage.NEGATIVE), true);
		List<FeedbackQueue.Group> grouped = queue.groups(true, false, 0.5F);
		check(grouped.size() == 3);
		check(grouped.get(0).count() == 2);
		check(grouped.get(0).total().toPlainString().equals("1.35"));
		check(grouped.get(0).channels().get(CHANNEL) == 6L);
		check(grouped.get(0).hit() == first && first.getFinalDamage() == 1.25F);
		check(queue.snapshot().size() == 4);
		check(queue.groups(false, false, 0.0F).size() == 4);
		for (FeedbackConfig.Display display : FeedbackConfig.Display.values()) {
			HitFeedbackStyleRegistry.Frame frame = new HitFeedbackStyleRegistry.Frame(grouped.get(0), display, 34, 12);
			check(frame.getDisplay() == display && frame.getHit().isWeakPoint());
			check(frame.getHit().getCriticalKind().equals(AttackDamage.BOOSTED));
			check(frame.getX() == 34 && frame.getY() == 12);
		}
		for (int i = 0; i < 5; i++) {
			queue.tick();
		}
		queue.accept(hit(1, 5, 2.0F, true, AttackDamage.BOOSTED), true);
		check(queue.groups(true, false, 0.0F).size() == 4);
	}

	private static void layoutAndStyle() {
		Matrix4f view = new Matrix4f();
		Vector4f middle = FeedbackOverlay.project(view, Vec3.ZERO, 640, 360);
		check(middle != null && middle.x == 320.0F && middle.y == 180.0F);
		check(FeedbackOverlay.project(view, new Vec3(1.1D, 0.0D, 0.0D), 640, 360) == null);
		check(FeedbackOverlay.project(view, new Vec3(0.0D, 0.0D, -2.0D), 640, 360) == null);
		check(FeedbackOverlay.project(view.m33(-1.0F), Vec3.ZERO, 640, 360) == null);
		check(FeedbackOverlay.opacity(0.1F) == 255 && FeedbackOverlay.opacity(1.0F) == 0);
		check(FeedbackOverlay.rise(0.5F) > FeedbackOverlay.rise(0.0F));
		HitFeedbackStyleRegistry.Style style = (graphics, frame) -> {
		};
		check(HitFeedbackStyleRegistry.find(null) == null);
		HitFeedbackStyleRegistry.register(CHANNEL, style);
		check(HitFeedbackStyleRegistry.find(CHANNEL) == style);
		try {
			HitFeedbackStyleRegistry.register(CHANNEL, style);
			throw new AssertionError("duplicate style");
		} catch (IllegalArgumentException expected) {
			check(HitFeedbackStyleRegistry.find(CHANNEL) == style);
		}
	}

	private static void check(boolean condition) {
		checks++;
		if (!condition) {
			throw new AssertionError("feedback check " + checks);
		}
	}
}