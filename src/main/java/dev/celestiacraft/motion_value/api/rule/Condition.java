package dev.celestiacraft.motion_value.api.rule;

import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.function.Predicate;

public class Condition {
	public static final Condition ALWAYS = new Condition((context) -> {
		return true;
	});

	private final Predicate<RuleContext> predicate;

	Condition(Predicate<RuleContext> predicate) {
		this.predicate = Objects.requireNonNull(predicate, "predicate");
	}

	public boolean test(RuleContext context) {
		context.requireServer();
		return matches(context);
	}

	boolean matches(RuleContext context) {
		return predicate.test(context);
	}

	// 组合节点保留声明顺序并短路，避免额外消耗概率判定
	public static Condition all(List<Condition> children) {
		List<Condition> nodes = List.copyOf(children);
		return new Condition((context) -> {
			for (Condition node : nodes) {
				if (!node.matches(context)) {
					return false;
				}
			}
			return true;
		});
	}

	public static Condition any(List<Condition> children) {
		List<Condition> nodes = List.copyOf(children);
		return new Condition((context) -> {
			for (Condition node : nodes) {
				if (node.matches(context)) {
					return true;
				}
			}
			return false;
		});
	}

	public Condition not() {
		return new Condition(predicate.negate());
	}

	public static Condition mode(ResourceLocation mode) {
		Objects.requireNonNull(mode, "mode");
		return new Condition((context) -> {
			return mode.equals(context.getValues().getMode());
		});
	}

	public static Condition chance(double probability) {
		if (!(probability >= 0.0D && probability <= 1.0D)) {
			throw new IllegalArgumentException("Probability must be in [0, 1]");
		}
		return new Condition((context) -> {
			return ThreadLocalRandom.current().nextDouble() < probability;
		});
	}

	public static Condition charge(Comparison comparison, int level) {
		return compare(RuleValues::getChargeLevel, comparison, level);
	}

	public static Condition resource(ResourceLocation id, Comparison comparison, double amount) {
		Objects.requireNonNull(id, "id");
		return compare((values) -> {
			return values.getResource(id);
		}, comparison, amount);
	}

	public static Condition enhancement(ResourceLocation id, Comparison comparison, int level) {
		Objects.requireNonNull(id, "id");
		return compare((values) -> {
			return values.getEnhancementLevel(id);
		}, comparison, level);
	}

	public static Condition cooldown(ResourceLocation id, Comparison comparison, int ticks) {
		Objects.requireNonNull(id, "id");
		return compare((values) -> {
			return values.getCooldownTicks(id);
		}, comparison, ticks);
	}

	private static Condition compare(Function<RuleValues, Number> getter, Comparison comparison, double expected) {
		Objects.requireNonNull(comparison, "comparison");
		if (!Double.isFinite(expected)) {
			throw new IllegalArgumentException("Comparison value must be finite");
		}
		return new Condition((context) -> {
			Number actual = getter.apply(context.getValues());
			return actual != null && comparison.matches(actual.doubleValue(), expected);
		});
	}

	public enum Comparison {
		LT, LE, EQ, NE, GE, GT;

		private boolean matches(double actual, double expected) {
			switch (this) {
				case LT:
					return actual < expected;
				case LE:
					return actual <= expected;
				case EQ:
					return actual == expected;
				case NE:
					return actual != expected;
				case GE:
					return actual >= expected;
				case GT:
					return actual > expected;
				default:
					throw new IllegalStateException(name());
			}
		}
	}
}