package dev.celestiacraft.motion_value.api.projectile;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import lombok.Getter;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

public class ProjectileDefinition {
	public static final double DEFAULT_SPEED = 1.0D;
	public static final double DEFAULT_GRAVITY = 0.0D;
	public static final double DEFAULT_DRAG = 0.0D;
	public static final int DEFAULT_LIFETIME = 100;
	public static final double DEFAULT_HIT_RADIUS = 0.1D;
	public static final int DEFAULT_IMPACT_SEGMENT = 0;
	public static final int DEFAULT_EXPLOSION_SEGMENT = 0;
	public static final double MAX_SPEED = 16.0D;
	public static final double MAX_GRAVITY = 16.0D;
	public static final double MAX_HIT_RADIUS = 16.0D;
	public static final double MAX_EXPLOSION_RADIUS = 64.0D;
	public static final double MAX_STEP_DISTANCE = 32.0D;
	private static final List<String> ALLOWED_FIELDS = List.of("speed", "gravity", "drag", "lifetime", "hit_radius",
			"impact_segment", "explosion");
	private static final List<String> EXPLOSION_FIELDS = List.of("radius", "segment");
	@Getter
	private final double speed;
	@Getter
	private final double gravity;
	@Getter
	private final double drag;
	@Getter
	private final int lifetime;
	@Getter
	private final double hitRadius;
	@Getter
	private final int impactSegment;
	@Getter
	private final @Nullable Double explosionRadius;
	@Getter
	private final int explosionSegment;

	// 保存已校验的投射物定义
	public ProjectileDefinition(double speed, double gravity, double drag, int lifetime, double hitRadius,
			int impactSegment, @Nullable Double explosionRadius, int explosionSegment) {
		requirePositiveFinite(speed, "Invalid projectile speed");
		if (speed > MAX_SPEED) {
			throw new IllegalArgumentException("Invalid projectile speed");
		}
		requireNonNegativeFinite(gravity, "Invalid projectile gravity");
		if (gravity > MAX_GRAVITY) {
			throw new IllegalArgumentException("Invalid projectile gravity");
		}
		if (!Double.isFinite(drag) || drag < 0.0D || drag > 1.0D) {
			throw new IllegalArgumentException("Invalid projectile drag");
		}
		if (lifetime <= 0) {
			throw new IllegalArgumentException("Invalid projectile lifetime");
		}
		requireNonNegativeFinite(hitRadius, "Invalid projectile hit radius");
		if (hitRadius > MAX_HIT_RADIUS) {
			throw new IllegalArgumentException("Invalid projectile hit radius");
		}
		if (impactSegment < 0) {
			throw new IllegalArgumentException("Invalid projectile impact segment");
		}
		if (explosionRadius != null) {
			requirePositiveFinite(explosionRadius.doubleValue(), "Invalid projectile explosion radius");
			if (explosionRadius.doubleValue() > MAX_EXPLOSION_RADIUS) {
				throw new IllegalArgumentException("Invalid projectile explosion radius");
			}
		}
		if (explosionSegment < 0) {
			throw new IllegalArgumentException("Invalid projectile explosion segment");
		}
		this.speed = speed;
		this.gravity = gravity;
		this.drag = drag;
		this.lifetime = lifetime;
		this.hitRadius = hitRadius;
		this.impactSegment = impactSegment;
		this.explosionRadius = explosionRadius;
		this.explosionSegment = explosionSegment;
	}

	// 返回默认参数的投射物定义
	public static ProjectileDefinition defaults() {
		return builder().build();
	}

	// 创建投射物定义构造器
	public static Builder builder() {
		return new Builder();
	}

	// 从效果或数据参数解析投射物定义
	public static ProjectileDefinition fromJson(JsonObject arguments) {
		Objects.requireNonNull(arguments, "arguments");
		for (String key : arguments.keySet()) {
			if (!ALLOWED_FIELDS.contains(key)) {
				throw new IllegalArgumentException("Unknown projectile field: " + key);
			}
		}
		double speed = readDouble(arguments, "speed", DEFAULT_SPEED);
		double gravity = readDouble(arguments, "gravity", DEFAULT_GRAVITY);
		double drag = readDouble(arguments, "drag", DEFAULT_DRAG);
		int lifetime = readInt(arguments, "lifetime", DEFAULT_LIFETIME);
		double hitRadius = readDouble(arguments, "hit_radius", DEFAULT_HIT_RADIUS);
		int impactSegment = readInt(arguments, "impact_segment", DEFAULT_IMPACT_SEGMENT);
		Double explosionRadius = null;
		int explosionSegment = DEFAULT_EXPLOSION_SEGMENT;
		if (arguments.has("explosion")) {
			JsonObject explosion = readObject(arguments.get("explosion"), "explosion");
			for (String key : explosion.keySet()) {
				if (!EXPLOSION_FIELDS.contains(key)) {
					throw new IllegalArgumentException("Unknown projectile explosion field: " + key);
				}
			}
			if (!explosion.has("radius")) {
				throw new IllegalArgumentException("Missing projectile explosion radius");
			}
			explosionRadius = Double.valueOf(readRequiredDouble(explosion, "radius"));
			explosionSegment = readInt(explosion, "segment", DEFAULT_EXPLOSION_SEGMENT);
		}
		return new ProjectileDefinition(speed, gravity, drag, lifetime, hitRadius, impactSegment, explosionRadius,
				explosionSegment);
	}

	// 校验正有限浮点参数
	private static void requirePositiveFinite(double value, String message) {
		if (!Double.isFinite(value) || value <= 0.0D) {
			throw new IllegalArgumentException(message);
		}
	}

	// 校验非负有限浮点参数
	private static void requireNonNegativeFinite(double value, String message) {
		if (!Double.isFinite(value) || value < 0.0D) {
			throw new IllegalArgumentException(message);
		}
	}

	// 读取可选浮点字段
	private static double readDouble(JsonObject arguments, String name, double defaultValue) {
		if (!arguments.has(name)) {
			return defaultValue;
		}
		return readRequiredDouble(arguments, name);
	}

	// 读取必填浮点字段
	private static double readRequiredDouble(JsonObject arguments, String name) {
		JsonElement element = arguments.get(name);
		if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
			throw new IllegalArgumentException("Expected finite number: " + name);
		}
		double value = element.getAsDouble();
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException("Expected finite number: " + name);
		}
		return value;
	}

	// 读取可选整数字段
	private static int readInt(JsonObject arguments, String name, int defaultValue) {
		if (!arguments.has(name)) {
			return defaultValue;
		}
		JsonElement element = arguments.get(name);
		if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
			throw new IllegalArgumentException("Expected integer: " + name);
		}
		double value = element.getAsDouble();
		if (!Double.isFinite(value) || value != Math.rint(value) || value < Integer.MIN_VALUE
				|| value > Integer.MAX_VALUE) {
			throw new IllegalArgumentException("Expected integer: " + name);
		}
		return (int) value;
	}

	// 读取对象字段
	private static JsonObject readObject(JsonElement element, String name) {
		if (element == null || !element.isJsonObject()) {
			throw new IllegalArgumentException("Expected object: " + name);
		}
		return element.getAsJsonObject();
	}

	public static class Builder {
		private double speed = DEFAULT_SPEED;
		private double gravity = DEFAULT_GRAVITY;
		private double drag = DEFAULT_DRAG;
		private int lifetime = DEFAULT_LIFETIME;
		private double hitRadius = DEFAULT_HIT_RADIUS;
		private int impactSegment = DEFAULT_IMPACT_SEGMENT;
		private @Nullable Double explosionRadius;
		private int explosionSegment = DEFAULT_EXPLOSION_SEGMENT;

		// 设置初始速度
		public Builder speed(double speed) {
			this.speed = speed;
			return this;
		}

		// 设置每 tick 重力加速度
		public Builder gravity(double gravity) {
			this.gravity = gravity;
			return this;
		}

		// 设置每 tick 速度衰减比例
		public Builder drag(double drag) {
			this.drag = drag;
			return this;
		}

		// 设置最大存活 tick 数
		public Builder lifetime(int lifetime) {
			this.lifetime = lifetime;
			return this;
		}

		// 设置实体扫描半径
		public Builder hitRadius(double hitRadius) {
			this.hitRadius = hitRadius;
			return this;
		}

		// 设置直接碰撞段下标
		public Builder impactSegment(int impactSegment) {
			this.impactSegment = impactSegment;
			return this;
		}

		// 设置爆炸半径与段下标
		public Builder explosion(double radius, int segment) {
			this.explosionRadius = Double.valueOf(radius);
			this.explosionSegment = segment;
			return this;
		}

		// 构造并校验投射物定义
		public ProjectileDefinition build() {
			return new ProjectileDefinition(speed, gravity, drag, lifetime, hitRadius, impactSegment, explosionRadius,
					explosionSegment);
		}
	}
}