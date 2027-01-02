package dev.celestiacraft.motion_value.api.rule;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.attack.AttackContext;
import dev.celestiacraft.motion_value.api.event.RuleEvent;
import dev.celestiacraft.motion_value.api.hazard.HazardApi;
import dev.celestiacraft.motion_value.api.hazard.HazardPlacement;
import dev.celestiacraft.motion_value.common.attack.IndirectSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.api.damage.DamagePacket;
import top.matcha.somatics.api.damage.HitContext;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public class HazardEffect {
	public static final ResourceLocation ID = MotionValue.loadResource("hazard");
	private static final AtomicBoolean REGISTERED = new AtomicBoolean(false);
	private static final List<String> ALLOWED_FIELDS = List.of("type", "move", "placement");

	private HazardEffect() {
	}

	// 注册范围伤害 Effect, 重复调用幂等
	public static void register() {
		if (!REGISTERED.compareAndSet(false, true)) {
			return;
		}
		try {
			EffectRegistry.registerFactory(ID, (arguments) -> {
				return create(arguments);
			});
		} catch (RuntimeException exception) {
			REGISTERED.set(false);
			throw exception;
		}
	}

	// 按参数解析并创建范围伤害处理器
	public static Consumer<RuleEvent> create(JsonObject arguments) {
		Spec spec = Spec.fromJson(arguments);
		return (event) -> {
			if (event == null || event.getContext() == null) {
				return;
			}
			IndirectSource source = IndirectSource.from(event, spec.move);
			if (source == null) {
				return;
			}
			Vec3 center = resolveCenter(event, source, spec.placement);
			if (center == null) {
				return;
			}
			HazardApi.spawn(source, spec.type, center);
		};
	}

	// 按放置模式解析生成中心, 缺位时依次回退
	@Nullable
	private static Vec3 resolveCenter(RuleEvent event, IndirectSource source, HazardPlacement placement) {
		RuleContext context = event.getContext();
		Vec3 hit = hitPosition(event, context);
		Vec3 target = center(context.getTarget());
		Vec3 caster = center(context.getCaster());
		if (caster == null) {
			caster = center(source.getActor());
		}
		return placement.select(hit, target, caster);
	}

	// 读取攻击上下文或伤害包内的命中位置
	@Nullable
	private static Vec3 hitPosition(RuleEvent event, RuleContext context) {
		AttackContext attack = context.getAttack();
		if (attack != null) {
			return attack.getHit().hitPosition();
		}
		DamagePacket packet = event.getPacket();
		if (packet != null) {
			HitContext hit = packet.hitContext();
			if (hit != null) {
				return hit.hitPosition();
			}
		}
		return null;
	}

	// 取实体碰撞箱中心, 无实体返回空
	@Nullable
	private static Vec3 center(@Nullable Entity entity) {
		if (entity == null) {
			return null;
		}
		return entity.getBoundingBox().getCenter();
	}


	private static class Spec {
		private final ResourceLocation type;
		private final ResourceLocation move;
		private final HazardPlacement placement;

		// 保存已校验的范围伤害效果参数
		private Spec(ResourceLocation type, ResourceLocation move, HazardPlacement placement) {
			this.type = type;
			this.move = move;
			this.placement = placement;
		}

		// 校验必填资源 id 与可选放置位置
		private static Spec fromJson(JsonObject arguments) {
			Objects.requireNonNull(arguments, "arguments");
			for (String key : arguments.keySet()) {
				if (!ALLOWED_FIELDS.contains(key)) {
					throw new IllegalArgumentException("Unknown hazard field: " + key);
				}
			}
			if (!arguments.has("type")) {
				throw new IllegalArgumentException("Missing hazard type");
			}
			if (!arguments.has("move")) {
				throw new IllegalArgumentException("Missing hazard move");
			}
			ResourceLocation type = parseId(arguments.get("type"), "type");
			ResourceLocation move = parseId(arguments.get("move"), "move");
			HazardPlacement placement = HazardPlacement.HIT;
			if (arguments.has("placement")) {
				JsonElement value = arguments.get("placement");
				if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
					throw new IllegalArgumentException("Expected non-empty string: placement");
				}
				placement = HazardPlacement.parse(value.getAsString());
			}
			return new Spec(type, move, placement);
		}

		// 解析非空资源位置字段
		private static ResourceLocation parseId(JsonElement value, String name) {
			if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
					|| value.getAsString().isBlank()) {
				throw new IllegalArgumentException("Expected non-empty string: " + name);
			}
			return ResourceLocation.parse(value.getAsString());
		}
	}
}