package dev.celestiacraft.motion_value.api.reaction;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.move.MoveJson;
import dev.celestiacraft.motion_value.api.rule.Condition;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;

public class ReactionWindow {
	public enum ConsumePolicy {
		NEVER,
		ON_TRIGGER,
		ON_SUCCESS;

		// 解析窗口消耗策略名称
		static ConsumePolicy parse(String value) {
			String normalized = value.toLowerCase(Locale.ROOT);
			if (normalized.equals("never") || normalized.equals("none")) {
				return NEVER;
			}
			if (normalized.equals("trigger") || normalized.equals("on_trigger")) {
				return ON_TRIGGER;
			}
			if (normalized.equals("success") || normalized.equals("on_success")) {
				return ON_SUCCESS;
			}
			throw new IllegalArgumentException("Unknown consume policy: " + value);
		}
	}

	private final int start;
	private final int end;
	private final int priority;
	private final ResourceLocation type;
	private final @Nullable Double angle;
	private final Condition condition;
	private final ConsumePolicy consume;
	private final @Nullable ReactionOutcome outcome;
	private final boolean requireShield;
	private final JsonObject arguments;

	private ReactionWindow(Builder builder) {
		start = builder.start;
		end = builder.end;
		priority = builder.priority;
		type = builder.type;
		angle = builder.angle;
		condition = builder.condition;
		consume = builder.consume;
		outcome = builder.outcome;
		requireShield = builder.requireShield;
		arguments = builder.arguments.deepCopy();
	}

	// 创建可配置窗口构造器
	public static Builder builder() {
		return new Builder();
	}

	// 从招式动作窗口读取可选反应配置
	@Nullable
	public static ReactionWindow fromWindow(JsonObject window, int duration, Function<JsonElement, Condition> condition) {
		int start = MoveJson.integer(window, "start");
		int end = MoveJson.integer(window, "end");
		if (start < 0 || start >= end || end > duration) {
			throw new IllegalArgumentException("Invalid action window [" + start + ", " + end + ")");
		}
		JsonObject config;
		if (window.has("reaction")) {
			config = MoveJson.object(window.get("reaction"), "reaction");
			MoveJson.fields(config, "type", "priority", "angle", "condition", "when", "consume",
					"outcome", "shield", "args");
		} else if (window.has("type")) {
			config = window;
		} else {
			return null;
		}
		if (!config.has("type")) {
			throw new IllegalArgumentException("Reaction window requires type");
		}
		Builder builder = builder();
		builder.start = start;
		builder.end = end;
		builder.priority = config.has("priority") ? MoveJson.integer(config, "priority") : 0;
		String type = MoveJson.string(config.get("type"), "type");
		builder.type = type.contains(":") ? ResourceLocation.parse(type) : MotionValue.loadResource(type.toLowerCase(Locale.ROOT));
		if (config.has("angle") && !config.get("angle").isJsonNull()) {
			builder.angle = MoveJson.number(config.get("angle"), "angle");
		}
		if (config.has("condition") && config.has("when")) {
			throw new IllegalArgumentException("Use either condition or when");
		}
		if (config.has("condition")) {
			builder.condition = condition.apply(config.get("condition"));
		} else if (config.has("when")) {
			builder.condition = condition.apply(config.get("when"));
		}
		if (config.has("consume")) {
			builder.consume = ConsumePolicy.parse(MoveJson.string(config.get("consume"), "consume"));
		}
		if (config.has("outcome") && !config.get("outcome").isJsonNull()) {
			builder.outcome = ReactionOutcome.valueOf(
					MoveJson.string(config.get("outcome"), "outcome").toUpperCase(Locale.ROOT));
		}
		if (config.has("shield")) {
			builder.requireShield = MoveJson.flag(config, "shield", false);
		}
		if (config.has("args")) {
			builder.arguments = MoveJson.object(config.get("args"), "args").deepCopy();
		}
		ReactionWindow result = builder.build();
		ReactionHandlers.require(result.getType());
		return result;
	}
	public int getStart() {
		return start;
	}

	public int getEnd() {
		return end;
	}

	public int getDuration() {
		return end - start;
	}

	public int getPriority() {
		return priority;
	}

	public ResourceLocation getType() {
		return type;
	}

	@Nullable
	public Double getAngle() {
		return angle;
	}

	public Condition getCondition() {
		return condition;
	}

	public ConsumePolicy getConsume() {
		return consume;
	}

	@Nullable
	public ReactionOutcome getOutcome() {
		return outcome;
	}

	public boolean isShieldRequired() {
		return requireShield;
	}

	public JsonObject getArguments() {
		return arguments.deepCopy();
	}

	public static class Builder {
		private int start;
		private int end = 1;
		private int priority;
		private ResourceLocation type;
		private @Nullable Double angle;
		private Condition condition = Condition.ALWAYS;
		private ConsumePolicy consume = ConsumePolicy.NEVER;
		private @Nullable ReactionOutcome outcome;
		private boolean requireShield;
		private JsonObject arguments = new JsonObject();

		// 设置窗口所在动作时间区间
		public Builder window(int start, int end) {
			this.start = start;
			this.end = end;
			return this;
		}

		public Builder priority(int priority) {
			this.priority = priority;
			return this;
		}

		public Builder type(ResourceLocation type) {
			this.type = Objects.requireNonNull(type, "type");
			return this;
		}

		// 设置水平夹角上限，空值表示不限制角度
		public Builder angle(@Nullable Double angle) {
			this.angle = angle;
			return this;
		}

		public Builder condition(Condition condition) {
			this.condition = Objects.requireNonNull(condition, "condition");
			return this;
		}

		public Builder consume(ConsumePolicy consume) {
			this.consume = Objects.requireNonNull(consume, "consume");
			return this;
		}

		public Builder outcome(@Nullable ReactionOutcome outcome) {
			this.outcome = outcome;
			return this;
		}

		public Builder requireShield(boolean requireShield) {
			this.requireShield = requireShield;
			return this;
		}

		public Builder arguments(JsonObject arguments) {
			this.arguments = Objects.requireNonNull(arguments, "arguments").deepCopy();
			return this;
		}

		// 校验窗口并生成不可变定义
		public ReactionWindow build() {
			if (start < 0 || start >= end) {
				throw new IllegalArgumentException("Invalid window range [" + start + ", " + end + ")");
			}
			if (type == null) {
				throw new IllegalArgumentException("Reaction window requires type");
			}
			if (angle != null && (!Double.isFinite(angle) || angle < 0.0D || angle > 360.0D)) {
				throw new IllegalArgumentException("Angle must be in [0, 360]");
			}
			return new ReactionWindow(this);
		}
	}
}