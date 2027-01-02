package dev.celestiacraft.motion_value.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.attack.AttackDamage;
import dev.celestiacraft.motion_value.client.HitFeedbackStyleRegistry.Frame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Mod.EventBusSubscriber(modid = MotionValue.MODID, value = Dist.CLIENT)
public class FeedbackOverlay {
	private static final Matrix4f VIEW = new Matrix4f();
	private static Vec3 camera;
	private static float partial;

	private FeedbackOverlay() {
	}

	@SubscribeEvent
	public static void tick(TickEvent.ClientTickEvent event) {
		if (event.phase == TickEvent.Phase.END && !Minecraft.getInstance().isPaused()) {
			HitFeedbackClient.QUEUE.tick();
		}
	}

	@SubscribeEvent
	public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
		HitFeedbackClient.QUEUE.clear(true);
		camera = null;
	}

	@SubscribeEvent
	public static void unload(LevelEvent.Unload event) {
		if (event.getLevel().isClientSide()) {
			HitFeedbackClient.QUEUE.clear(false);
			camera = null;
		}
	}

	// 捕获实际渲染视图，保留第一与第三人称的投影差异
	@SubscribeEvent
	public static void view(RenderLevelStageEvent event) {
		if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
			VIEW.set(event.getProjectionMatrix()).mul(event.getPoseStack().last().pose());
			camera = event.getCamera().getPosition();
			partial = event.getPartialTick();
		}
	}

	// 裁掉相机背后、近远裁剪面之外及屏幕外的命中点
	@Nullable
	static Vector4f project(Matrix4f transform, Vec3 relative, int width, int height) {
		Vector4f point = new Vector4f((float) relative.x, (float) relative.y, (float) relative.z, 1.0F);
		transform.transform(point);
		if (!point.isFinite() || point.w <= 0.0F || Math.abs(point.x) > point.w
				|| Math.abs(point.y) > point.w || Math.abs(point.z) > point.w) {
			return null;
		}
		point.x = (1.0F + point.x / point.w) * width * 0.5F;
		point.y = (1.0F - point.y / point.w) * height * 0.5F;
		return point;
	}

	@SubscribeEvent
	public static void render(RenderGuiEvent.Post event) {
		Minecraft minecraft = Minecraft.getInstance();
		if (camera == null || minecraft.level == null || minecraft.options.hideGui || !FeedbackConfig.ENABLED.get()) {
			return;
		}
		GuiGraphics graphics = event.getGuiGraphics();
		FeedbackConfig.Display display = FeedbackConfig.DISPLAY.get();
		List<Frame> frames = new ArrayList<>();
		for (FeedbackQueue.Group group : HitFeedbackClient.QUEUE.groups(FeedbackConfig.MERGE.get(),
				FeedbackConfig.HIDE_ZERO.get(), partial)) {
			Vector4f point = project(VIEW, group.hit().getHitPosition().subtract(camera),
					graphics.guiWidth(), graphics.guiHeight());
			if (point == null) {
				continue;
			}
			int x = Math.round(point.x);
			int y = Math.round(point.y - 12.0F - rise(group.progress()));
			for (Frame previous : frames) {
				if (Math.abs(previous.getX() - x) < 48 && Math.abs(previous.getY() - y) < height(previous)) {
					y = previous.getY() - height(previous);
				}
			}
			Frame frame = new Frame(group, display, x, y);
			frames.add(frame);
			HitFeedbackStyleRegistry.Style style = HitFeedbackStyleRegistry.find(frame.getHit().getStyleId());
			graphics.pose().pushPose();
			try {
				if (style == null) {
					drawDefault(graphics, frame);
				} else {
					style.draw(graphics, frame);
				}
			} finally {
				graphics.pose().popPose();
			}
		}
	}

	private static int height(Frame frame) {
		return frame.getDisplay() == FeedbackConfig.Display.TOTAL ? 16 : 16 + frame.getChannels().size() * 9;
	}

	static float rise(float age) {
		return 19.0F * age * (2.0F - age);
	}

	static int opacity(float age) {
		return Math.round(255.0F * Math.min(1.0F, Math.max(0.0F, (1.0F - age) * 4.0F)));
	}

	// 弱点高亮数字，会心使用单独的标记和入场动画
	public static void drawDefault(GuiGraphics graphics, Frame frame) {
		Font font = Minecraft.getInstance().font;
		ResourceLocation critical = frame.getHit().getCriticalKind();
		boolean weak = frame.getHit().isWeakPoint();
		boolean boosted = AttackDamage.BOOSTED.equals(critical);
		boolean negative = AttackDamage.NEGATIVE.equals(critical);
		int alpha = opacity(frame.getProgress());
		if (alpha < 5) {
			return;
		}
		int color = (alpha << 24) | (weak ? 0xFFCF54 : 0xFFF9EF);
		int accent = (alpha << 24) | (negative ? 0x97C8FF : boosted ? 0xFF72C6 : 0xFF7657);
		String mark = AttackDamage.NORMAL.equals(critical) ? "" : negative ? "-" : boosted ? "!!" : "!";
		float pulse = Math.max(0.0F, 1.0F - frame.getProgress() * 5.0F);
		float size = 1.0F + pulse * pulse * (boosted ? 0.6F : 0.32F);
		PoseStack pose = graphics.pose();
		pose.translate(frame.getX(), frame.getY(), 0.0F);
		pose.scale(size, size, 1.0F);
		int row = 0;
		boolean total = frame.getDisplay() != FeedbackConfig.Display.CHANNELS || frame.getChannels().isEmpty();
		if (total) {
			String number = frame.getTotal().stripTrailingZeros().toPlainString();
			int left = -font.width(number) / 2;
			graphics.drawString(font, number, left, 0, color, true);
			if (!mark.isEmpty()) {
				graphics.drawString(font, mark, left + font.width(number) + 2, -2, accent, true);
			}
			row = 11;
		}
		if (frame.getDisplay() != FeedbackConfig.Display.TOTAL) {
			for (Map.Entry<ResourceLocation, Long> entry : frame.getChannels().entrySet()) {
				String line = entry.getKey().getPath() + " " + entry.getValue();
				int left = -font.width(line) / 2;
				graphics.drawString(font, line, left, row, color, true);
				if (row == 0 && !mark.isEmpty()) {
					graphics.drawString(font, mark, left + font.width(line) + 2, -2, accent, true);
				}
				row += 9;
			}
		}
	}
}