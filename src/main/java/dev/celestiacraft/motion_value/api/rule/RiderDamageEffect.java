package dev.celestiacraft.motion_value.api.rule;

import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.event.RuleEvent;
import net.minecraft.resources.ResourceLocation;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public class RiderDamageEffect {
	public static final ResourceLocation ID = MotionValue.loadResource("rider_damage");
	private static final AtomicBoolean REGISTERED = new AtomicBoolean(false);

	private RiderDamageEffect() {
	}

	// 注册追加伤害 Effect, 重复调用幂等
	public static void register() {
		if (!REGISTERED.compareAndSet(false, true)) {
			return;
		}
		try {
			EffectRegistry.registerFactory(ID, (arguments) -> {
				RiderDamageSpec spec = RiderDamageSpec.fromJson(arguments);
				return RiderDamageExecutor.handler(spec, RiderDamageExecutor::settleDefault);
			});
		} catch (RuntimeException exception) {
			REGISTERED.set(false);
			throw exception;
		}
	}

	// 按参数解析并创建普通处理器, 供代码注册与测试调用
	public static Consumer<RuleEvent> create(JsonObject arguments) {
		RiderDamageSpec spec = RiderDamageSpec.fromJson(arguments);
		return RiderDamageExecutor.handler(spec, RiderDamageExecutor::settleDefault);
	}
}