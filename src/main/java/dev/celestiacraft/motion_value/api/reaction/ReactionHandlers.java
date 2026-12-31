package dev.celestiacraft.motion_value.api.reaction;

import dev.celestiacraft.motion_value.MotionValue;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

public class ReactionHandlers {
	public static final ResourceLocation NORMAL = MotionValue.loadResource("normal");
	public static final ResourceLocation AUTO = MotionValue.loadResource("auto");
	public static final ResourceLocation PERFECT = MotionValue.loadResource("perfect");
	public static final ResourceLocation GUARD_POINT = MotionValue.loadResource("gp");
	public static final ResourceLocation COUNTER = MotionValue.loadResource("counter");
	public static final ResourceLocation CLASH = MotionValue.loadResource("clash");

	private static final Map<ResourceLocation, ReactionHandler> HANDLERS = new ConcurrentHashMap<>();

	static {
		registerDefault(NORMAL, ReactionOutcome.BLOCKED);
		registerDefault(AUTO, ReactionOutcome.BLOCKED);
		registerDefault(PERFECT, ReactionOutcome.CONSUMED);
		registerDefault(GUARD_POINT, ReactionOutcome.BLOCKED);
		registerDefault(COUNTER, ReactionOutcome.CONSUMED);
		registerDefault(CLASH, ReactionOutcome.CONSUMED);
	}

	private ReactionHandlers() {
	}

	// 注册可扩展的反应处理器并按 id 唯一
	public static void register(ResourceLocation id, ReactionHandler handler) {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(handler, "handler");
		if (HANDLERS.putIfAbsent(id, handler) != null) {
			throw new IllegalArgumentException("Duplicate reaction handler: " + id);
		}
	}

	// 注册带默认分类的通用处理器
	public static void register(ResourceLocation id, ReactionOutcome defaultOutcome) {
		register(id, builtIn(Objects.requireNonNull(defaultOutcome, "defaultOutcome")));
	}

	// 按 id 查找已注册处理器
	public static ReactionHandler require(ResourceLocation id) {
		ReactionHandler handler = HANDLERS.get(id);
		if (handler == null) {
			throw new IllegalArgumentException("Unknown reaction handler: " + id);
		}
		return handler;
	}

	// 判断处理器是否已注册
	public static boolean contains(ResourceLocation id) {
		return HANDLERS.containsKey(id);
	}

	// 构造可被窗口覆盖分类且可选盾牌要求的处理器
	private static ReactionHandler builtIn(ReactionOutcome defaultOutcome) {
		return (context) -> {
			if (context.getWindow().isShieldRequired()) {
				if (!context.isShieldAvailable()) {
					return null;
				}
			}
			if (context.getWindow().getOutcome() != null) {
				return context.getWindow().getOutcome();
			}
			return defaultOutcome;
		};
	}

	// 注册内置类别处理器
	private static void registerDefault(ResourceLocation id, ReactionOutcome defaultOutcome) {
		register(id, defaultOutcome);
	}
}