package dev.celestiacraft.motion_value.client;

import dev.celestiacraft.motion_value.api.feedback.HitFeedback;
import lombok.Getter;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

public class HitFeedbackStyleRegistry {
	private static final Map<ResourceLocation, Style> STYLES = new ConcurrentHashMap<>();

	private HitFeedbackStyleRegistry() {
	}

	@FunctionalInterface
	public interface Style {
		void draw(GuiGraphics graphics, Frame frame);
	}

	// 坐标为 GUI 像素，合并时保留第一条语义及各通道合计
	@Getter
	public static class Frame {
		private final HitFeedback hit;
		private final FeedbackConfig.Display display;
		private final int x;
		private final int y;
		private final float progress;
		private final int count;
		private final BigDecimal total;
		private final Map<ResourceLocation, Long> channels;

		Frame(FeedbackQueue.Group group, FeedbackConfig.Display display, int x, int y) {
			this.hit = group.hit();
			this.display = display;
			this.x = x;
			this.y = y;
			this.progress = group.progress();
			this.count = group.count();
			this.total = group.total();
			this.channels = group.channels();
		}
	}

	public static void register(ResourceLocation id, Style style) {
		if (STYLES.putIfAbsent(id, Objects.requireNonNull(style, "style")) != null) {
			throw new IllegalArgumentException("Duplicate hit feedback style: " + id);
		}
	}

	@Nullable
	public static Style find(@Nullable ResourceLocation id) {
		return id == null ? null : STYLES.get(id);
	}
}