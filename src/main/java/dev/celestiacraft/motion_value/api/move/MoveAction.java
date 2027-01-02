package dev.celestiacraft.motion_value.api.move;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.action.MotionControl;
import dev.celestiacraft.motion_value.api.reaction.ReactionWindow;
import dev.celestiacraft.motion_value.api.rule.Condition;
import lombok.Getter;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class MoveAction {
	@Getter
	private final int duration;
	@Getter
	private final List<Window> windows;
	@Getter
	private final List<ReactionWindow> reactionWindows;
	@Getter
	private final List<Branch> branches;
	@Getter
	private final Input input;
	@Getter
	private final @Nullable Charge charge;
	@Getter
	private final @Nullable Channel channel;
	private final JsonObject motion;
	private final JsonObject data;

	MoveAction(JsonObject data, MoveRules rules) {
		MoveJson.fields(data, "duration", "windows", "branches", "input", "charge", "channel", "motion", "events");
		duration = MoveJson.integer(data, "duration");
		if (duration <= 0) {
			throw new IllegalArgumentException("Action duration must be positive");
		}
		windows = windows(data, duration);
		List<ReactionWindow> parsedReactions = new ArrayList<>();
		for (JsonElement entry : MoveJson.array(data, "windows")) {
			ReactionWindow reaction = ReactionWindow.fromWindow(entry.getAsJsonObject(), duration, rules::condition);
			if (reaction != null) {
				parsedReactions.add(reaction);
			}
		}
		reactionWindows = List.copyOf(parsedReactions);
		List<Branch> parsed = new ArrayList<>();
		for (JsonElement entry : MoveJson.array(data, "branches")) {
			parsed.add(new Branch(MoveJson.object(entry, "branch"), duration, rules));
		}
		branches = List.copyOf(parsed);
		input = new Input(MoveJson.optionalObject(data, "input"));
		charge = data.has("charge") ? new Charge(MoveJson.object(data.get("charge"), "charge")) : null;
		channel = data.has("channel") ? new Channel(MoveJson.object(data.get("channel"), "channel")) : null;
		if (charge != null && channel != null) {
			throw new IllegalArgumentException("Action cannot declare both charge and channel");
		}
		motion = MoveJson.optionalObject(data, "motion").deepCopy();
		if (data.has("motion")) {
			MotionControl.validate(MoveJson.object(data.get("motion"), "motion").deepCopy(), duration);
		}
		for (JsonElement value : MoveJson.array(data, "events")) {
			JsonObject event = MoveJson.object(value, "action event");
			MoveJson.id(event, "type");
			int tick = MoveJson.integer(event, "tick");
			if (tick < 0 || tick > duration) {
				throw new IllegalArgumentException("Event outside action: " + tick);
			}
		}
		this.data = data.deepCopy();
	}

	static List<Window> windows(JsonObject data, int duration) {
		List<Window> result = new ArrayList<>();
		for (JsonElement entry : MoveJson.array(data, "windows")) {
			result.add(new Window(MoveJson.object(entry, "window"), duration));
		}
		return List.copyOf(result);
	}

	// 返回动作声明的移动数据副本
	public JsonObject getMotion() {
		return motion.deepCopy();
	}

	// 输入、蓄力、引导及动作事件由动作运行时读取
	public JsonObject getData() {
		return data.deepCopy();
	}

	public static class Input {
		@Getter
		private final int buffer;

		private Input(JsonObject data) {
			MoveJson.fields(data, "buffer");
			buffer = MoveJson.ticks(data, "buffer", 0);
		}
	}

	public static class Charge {
		@Getter
		private final List<Integer> levels;
		@Getter
		private final boolean hold;
		@Getter
		private final @Nullable ResourceLocation input;

		private Charge(JsonObject data) {
			MoveJson.fields(data, "levels", "hold", "input");
			List<Integer> parsed = new ArrayList<>();
			for (JsonElement entry : MoveJson.array(data, "levels")) {
				int level = MoveJson.integer(entry, "levels");
				if (level <= 0 || (!parsed.isEmpty() && level <= parsed.get(parsed.size() - 1))) {
					throw new IllegalArgumentException("Charge levels must be increasing positive ticks");
				}
				parsed.add(level);
			}
			if (parsed.isEmpty()) {
				throw new IllegalArgumentException("Charge requires at least one level");
			}
			levels = List.copyOf(parsed);
			hold = MoveJson.flag(data, "hold", true);
			input = MoveJson.optionalId(data, "input");
		}

		public int getMaxLevel() {
			return levels.size();
		}
	}

	public static class Channel {
		@Getter
		private final Map<ResourceLocation, Double> cost;
		@Getter
		private final int interval;
		@Getter
		private final @Nullable ResourceLocation input;

		private Channel(JsonObject data) {
			MoveJson.fields(data, "cost", "interval", "input");
			cost = MoveJson.amounts(data, "cost");
			interval = MoveJson.ticks(data, "interval", 1);
			if (interval <= 0) {
				throw new IllegalArgumentException("Channel interval must be positive");
			}
			input = MoveJson.optionalId(data, "input");
		}
	}

	public static class Window {
		@Getter
		private final int start;
		@Getter
		private final int end;

		private Window(JsonObject window, int duration) {
			start = MoveJson.integer(window, "start");
			end = MoveJson.integer(window, "end");
			if (start < 0 || start >= end || end > duration) {
				throw new IllegalArgumentException("Invalid action window [" + start + ", " + end + ")");
			}
		}
	}

	public static class Branch {
		@Getter
		private final ResourceLocation move;
		@Getter
		private final Window window;
		@Getter
		private final Condition condition;
		@Getter
		private final ResourceLocation input;
		@Getter
		private final boolean cancel;

		private Branch(JsonObject data, int duration, MoveRules rules) {
			MoveJson.fields(data, "move", "start", "end", "when", "input", "cancel");
			move = MoveJson.id(data, "move");
			window = new Window(data, duration);
			condition = data.has("when") ? rules.condition(data.get("when")) : Condition.ALWAYS;
			ResourceLocation declaredInput = MoveJson.optionalId(data, "input");
			input = declaredInput == null ? MotionValue.loadResource("attack") : declaredInput;
			cancel = MoveJson.flag(data, "cancel", false);
		}
	}
}