package dev.celestiacraft.motion_value.api.camera;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.MotionValue;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public class CameraRegistry {
	public static final ResourceLocation LINEAR = MotionValue.loadResource("linear");
	private static final double EPSILON = 0.000001D;
	private static final Comparator<CameraModifier> MODIFIER_ORDER = new Comparator<CameraModifier>() {
		// 按优先级降序保持稳定顺序
		@Override
		public int compare(CameraModifier left, CameraModifier right) {
			return Integer.compare(right.getPriority(), left.getPriority());
		}
	};
	private static final Map<ResourceLocation, CameraCurve> CURVES = new LinkedHashMap<>();
	private static final Set<ResourceLocation> BUILTIN_CURVES = new HashSet<>();
	private static final Map<ResourceLocation, CameraCondition> CONDITIONS = new LinkedHashMap<>();
	private static final Map<ResourceLocation, CameraModifier> MODIFIERS = new LinkedHashMap<>();
	private static List<CameraModifier> MODIFIER_CACHE = List.of();
	private static final Map<ResourceLocation, CameraTrackDefinition> CODE_TRACKS = new LinkedHashMap<>();
	private static final Map<ResourceLocation, CameraShakeDefinition> CODE_SHAKES = new LinkedHashMap<>();
	private static final Map<ResourceLocation, CameraTrackDefinition> TRACKS = new LinkedHashMap<>();
	private static final Map<ResourceLocation, CameraShakeDefinition> SHAKES = new LinkedHashMap<>();
	private static Map<ResourceLocation, JsonObject> rawTracks = Map.of();
	private static Map<ResourceLocation, JsonObject> rawShakes = Map.of();
	private static long revision;

	static {
		installBuiltinCurve(LINEAR, CameraRegistry::linearCurve);
		installBuiltinCurve(MotionValue.loadResource("step"), CameraRegistry::stepCurve);
		installBuiltinCurve(MotionValue.loadResource("ease_in"), CameraRegistry::easeInCurve);
		installBuiltinCurve(MotionValue.loadResource("ease_out"), CameraRegistry::easeOutCurve);
		installBuiltinCurve(MotionValue.loadResource("ease_in_out"), CameraRegistry::easeInOutCurve);
		installBuiltinCurve(MotionValue.loadResource("smoothstep"), CameraRegistry::smoothstepCurve);
		installBuiltinCurve(MotionValue.loadResource("sine"), CameraRegistry::sineCurve);
	}

	private CameraRegistry() {
	}

	// 安装内置标准缓动曲线
	private static void installBuiltinCurve(ResourceLocation id, CameraCurve curve) {
		CURVES.put(id, curve);
		BUILTIN_CURVES.add(id);
	}

	// 线性缓动
	private static double linearCurve(double t) {
		return t;
	}

	// 阶跃缓动
	private static double stepCurve(double t) {
		if (t >= 1.0D) {
			return 1.0D;
		}
		return 0.0D;
	}

	// 二次缓入
	private static double easeInCurve(double t) {
		return t * t;
	}

	// 二次缓出
	private static double easeOutCurve(double t) {
		double inverse = 1.0D - t;
		return 1.0D - inverse * inverse;
	}

	// 二次缓入缓出
	private static double easeInOutCurve(double t) {
		if (t < 0.5D) {
			return 2.0D * t * t;
		}
		double inverse = 1.0D - t;
		return 1.0D - 2.0D * inverse * inverse;
	}

	// 平滑阶跃曲线
	private static double smoothstepCurve(double t) {
		return t * t * (3.0D - 2.0D * t);
	}

	// 正弦缓动
	private static double sineCurve(double t) {
		return 0.5D - 0.5D * Math.cos(Math.PI * t);
	}

	// 按 id 查询轨道定义
	@Nullable
	public static synchronized CameraTrackDefinition getTrack(ResourceLocation id) {
		Objects.requireNonNull(id, "id");
		return TRACKS.get(id);
	}

	// 按 id 查询震动定义
	@Nullable
	public static synchronized CameraShakeDefinition getShake(ResourceLocation id) {
		Objects.requireNonNull(id, "id");
		return SHAKES.get(id);
	}

	// 返回加载期缓存的修正器只读列表
	public static synchronized List<CameraModifier> modifiers() {
		return MODIFIER_CACHE;
	}

	// 求值曲线, 未知或非法结果回退线性
	public static synchronized double curve(ResourceLocation id, double t) {
		Objects.requireNonNull(id, "id");
		double clamped = Double.isFinite(t) ? Math.max(0.0D, Math.min(1.0D, t)) : 0.0D;
		CameraCurve curve = CURVES.get(id);
		if (curve == null) {
			return clamped;
		}
		try {
			double value = curve.evaluate(clamped);
			if (!Double.isFinite(value)) {
				return clamped;
			}
			return value;
		} catch (RuntimeException error) {
			return clamped;
		}
	}

	// 查询曲线 id 是否存在
	public static synchronized boolean hasCurve(ResourceLocation id) {
		Objects.requireNonNull(id, "id");
		return CURVES.containsKey(id);
	}

	// 注册代码型自定义曲线
	public static synchronized void registerCurve(ResourceLocation id, CameraCurve curve) {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(curve, "curve");
		if (BUILTIN_CURVES.contains(id)) {
			throw new IllegalArgumentException("Cannot replace built-in camera curve: " + id);
		}
		CURVES.put(id, curve);
		revision++;
	}

	// 注册代码型自定义条件叶子
	public static synchronized void registerCondition(ResourceLocation id, CameraCondition condition) {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(condition, "condition");
		CONDITIONS.put(id, condition);
		revision++;
	}

	// 注册代码型镜头修正器
	public static synchronized void registerModifier(CameraModifier modifier) {
		Objects.requireNonNull(modifier, "modifier");
		Objects.requireNonNull(modifier.getId(), "modifier id");
		MODIFIERS.put(modifier.getId(), modifier);
		List<CameraModifier> sorted = new ArrayList<>(MODIFIERS.values());
		Collections.sort(sorted, MODIFIER_ORDER);
		MODIFIER_CACHE = List.copyOf(sorted);
		revision++;
	}

	// 注册代码型轨道定义
	public static synchronized void registerTrack(CameraTrackDefinition definition) {
		Objects.requireNonNull(definition, "definition");
		CODE_TRACKS.put(definition.getId(), definition);
		rebuild();
	}

	// 解析并注册代码型轨道定义
	public static synchronized void registerTrack(ResourceLocation id, JsonObject arguments) {
		registerTrack(CameraTrackDefinition.parse(id, arguments));
	}

	// 注册代码型震动定义
	public static synchronized void registerShake(CameraShakeDefinition definition) {
		Objects.requireNonNull(definition, "definition");
		Objects.requireNonNull(definition.getId(), "shake id");
		definition.validate();
		CODE_SHAKES.put(definition.getId(), definition);
		rebuild();
	}

	// 返回当前定义版本号
	public static synchronized long revision() {
		return revision;
	}

	// 返回条件注册表只读快照
	static synchronized Map<ResourceLocation, CameraCondition> conditionSnapshot() {
		return Map.copyOf(CONDITIONS);
	}

	// 用客户端数据覆盖轨道与震动定义
	public static synchronized void reload(Map<ResourceLocation, JsonObject> tracks,
			Map<ResourceLocation, JsonObject> shakes) {
		rawTracks = copyRaw(tracks);
		rawShakes = copyRaw(shakes);
		rebuild();
	}

	// 深拷贝重载输入并过滤空项
	private static Map<ResourceLocation, JsonObject> copyRaw(@Nullable Map<ResourceLocation, JsonObject> input) {
		Map<ResourceLocation, JsonObject> copy = new LinkedHashMap<>();
		if (input == null) {
			return copy;
		}
		for (Map.Entry<ResourceLocation, JsonObject> entry : input.entrySet()) {
			if (entry.getKey() == null || entry.getValue() == null) {
				continue;
			}
			copy.put(entry.getKey(), entry.getValue().deepCopy());
		}
		return copy;
	}

	// 重建定义表并解析别名与片段
	private static void rebuild() {
		Map<ResourceLocation, CameraTrackDefinition> canonical = new LinkedHashMap<>(CODE_TRACKS);
		Map<ResourceLocation, ResourceLocation> redirects = new LinkedHashMap<>();
		for (Map.Entry<ResourceLocation, JsonObject> entry : rawTracks.entrySet()) {
			ResourceLocation id = entry.getKey();
			JsonObject json = entry.getValue();
			try {
				if (json.has("alias")) {
					redirects.put(id, parseAliasTarget(json));
				} else {
					canonical.put(id, CameraTrackDefinition.parse(id, json));
				}
			} catch (RuntimeException error) {
				logSkip("track", id, error);
			}
		}
		Map<ResourceLocation, CameraShakeDefinition> shakeMap = new LinkedHashMap<>(CODE_SHAKES);
		for (Map.Entry<ResourceLocation, JsonObject> entry : rawShakes.entrySet()) {
			ResourceLocation id = entry.getKey();
			try {
				CameraShakeDefinition definition = CameraShakeDefinition.parse(id, entry.getValue());
				definition.validate();
				shakeMap.put(id, definition);
			} catch (RuntimeException error) {
				logSkip("shake", id, error);
			}
		}
		Map<ResourceLocation, ResourceLocation> declaredAliases = new LinkedHashMap<>();
		for (CameraTrackDefinition definition : canonical.values()) {
			for (ResourceLocation alias : definition.getAliases()) {
				if (canonical.containsKey(alias) || declaredAliases.containsKey(alias)) {
					continue;
				}
				declaredAliases.put(alias, definition.getId());
			}
		}
		Map<ResourceLocation, ResourceLocation> aliasTargets = new LinkedHashMap<>(declaredAliases);
		for (Map.Entry<ResourceLocation, ResourceLocation> entry : redirects.entrySet()) {
			ResourceLocation id = entry.getKey();
			if (canonical.containsKey(id)) {
				continue;
			}
			ResourceLocation target = resolveAlias(entry.getValue(), canonical, declaredAliases, redirects,
					new HashSet<>());
			if (target == null) {
				logMessage("track alias", id, "Unresolved or cyclic alias");
				continue;
			}
			aliasTargets.put(id, target);
		}
		Map<ResourceLocation, Map<Integer, ResourceLocation>> edges = new LinkedHashMap<>();
		for (CameraTrackDefinition definition : canonical.values()) {
			Map<Integer, ResourceLocation> definitionsEdges = new LinkedHashMap<>();
			List<CameraTrackDefinition.Fragment> fragments = definition.rawFragments();
			for (int index = 0; index < fragments.size(); index++) {
				CameraTrackDefinition.Fragment fragment = fragments.get(index);
				ResourceLocation target = resolveAlias(fragment.getRef(), canonical, aliasTargets, Map.of(),
						new HashSet<>());
				if (target == null) {
					logMessage("track fragment", definition.getId(), "Unknown fragment reference " + fragment.getRef());
					continue;
				}
				definitionsEdges.put(Integer.valueOf(index), target);
			}
			edges.put(definition.getId(), definitionsEdges);
		}
		Map<ResourceLocation, List<Integer>> safeEdges = new LinkedHashMap<>();
		for (Map.Entry<ResourceLocation, Map<Integer, ResourceLocation>> entry : edges.entrySet()) {
			ResourceLocation owner = entry.getKey();
			List<Integer> safe = new ArrayList<>();
			for (Map.Entry<Integer, ResourceLocation> edge : entry.getValue().entrySet()) {
				if (!reaches(edge.getValue(), owner, edges, new HashSet<>())) {
					safe.add(edge.getKey());
				} else {
					logMessage("track fragment", owner, "Cyclic fragment reference to " + edge.getValue());
				}
			}
			safeEdges.put(owner, safe);
		}
		Map<ResourceLocation, CameraTrackDefinition> resolvedCache = new LinkedHashMap<>();
		Map<ResourceLocation, Integer> expansionCache = new LinkedHashMap<>();
		for (ResourceLocation id : canonical.keySet()) {
			int expanded = expansionWeight(id, edges, safeEdges, expansionCache, new HashSet<>());
			if (expanded > CameraTrackDefinition.MAX_FRAGMENT_EXPANSION) {
				logMessage("track fragment", id, "Fragment expansion budget exceeded");
				continue;
			}
			resolveDefinition(id, canonical, aliasTargets, safeEdges, resolvedCache, new HashSet<>());
		}
		Map<ResourceLocation, CameraTrackDefinition> finalTracks = new LinkedHashMap<>();
		for (ResourceLocation id : canonical.keySet()) {
			CameraTrackDefinition resolved = resolvedCache.get(id);
			if (resolved != null) {
				finalTracks.put(id, resolved);
			}
		}
		for (Map.Entry<ResourceLocation, ResourceLocation> entry : aliasTargets.entrySet()) {
			CameraTrackDefinition resolved = resolvedCache.get(entry.getValue());
			if (resolved != null) {
				finalTracks.put(entry.getKey(), resolved);
			}
		}
		TRACKS.clear();
		TRACKS.putAll(finalTracks);
		SHAKES.clear();
		SHAKES.putAll(shakeMap);
		revision++;
	}

	// 解析别名条目的目标 id
	private static ResourceLocation parseAliasTarget(JsonObject json) {
		if (json.size() != 1) {
			throw new IllegalArgumentException("Alias track only accepts alias field");
		}
		JsonElement element = json.get("alias");
		if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()
				|| element.getAsString().isBlank()) {
			throw new IllegalArgumentException("Expected non-empty alias id");
		}
		return ResourceLocation.parse(element.getAsString());
	}

	// 解析别名链并检测循环
	@Nullable
	private static ResourceLocation resolveAlias(ResourceLocation id,
			Map<ResourceLocation, CameraTrackDefinition> canonical, Map<ResourceLocation, ResourceLocation> aliases,
			Map<ResourceLocation, ResourceLocation> redirects, Set<ResourceLocation> visiting) {
		if (id == null) {
			return null;
		}
		if (canonical.containsKey(id)) {
			return id;
		}
		ResourceLocation direct = aliases.get(id);
		if (direct != null) {
			return canonical.containsKey(direct) ? direct : null;
		}
		ResourceLocation next = redirects.get(id);
		if (next == null) {
			return null;
		}
		if (!visiting.add(id)) {
			return null;
		}
		return resolveAlias(next, canonical, aliases, redirects, visiting);
	}

	// 检测目标节点是否可达所有者以识别循环
	private static boolean reaches(ResourceLocation start, ResourceLocation goal,
			Map<ResourceLocation, Map<Integer, ResourceLocation>> edges, Set<ResourceLocation> visited) {
		if (start.equals(goal)) {
			return true;
		}
		if (!visited.add(start)) {
			return false;
		}
		Map<Integer, ResourceLocation> targets = edges.get(start);
		if (targets == null) {
			return false;
		}
		for (ResourceLocation target : targets.values()) {
			if (reaches(target, goal, edges, visited)) {
				return true;
			}
		}
		return false;
	}

	// 计算根定义完整展开后的总节点数并截断到预算外
	private static int expansionWeight(ResourceLocation id,
			Map<ResourceLocation, Map<Integer, ResourceLocation>> edges,
			Map<ResourceLocation, List<Integer>> safeEdges, Map<ResourceLocation, Integer> cache,
			Set<ResourceLocation> visiting) {
		Integer existing = cache.get(id);
		if (existing != null) {
			return existing.intValue();
		}
		if (!visiting.add(id)) {
			return CameraTrackDefinition.MAX_FRAGMENT_EXPANSION + 1;
		}
		int total = 1;
		Map<Integer, ResourceLocation> targets = edges.getOrDefault(id, Map.of());
		for (Integer index : safeEdges.getOrDefault(id, List.of())) {
			ResourceLocation target = targets.get(index);
			if (target == null) {
				continue;
			}
			int child = expansionWeight(target, edges, safeEdges, cache, visiting);
			if (child > CameraTrackDefinition.MAX_FRAGMENT_EXPANSION - total) {
				total = CameraTrackDefinition.MAX_FRAGMENT_EXPANSION + 1;
				break;
			}
			total += child;
		}
		visiting.remove(id);
		cache.put(id, Integer.valueOf(total));
		return total;
	}

	// 递归解析片段目标并保留安全边
	@Nullable
	private static CameraTrackDefinition resolveDefinition(ResourceLocation id,
			Map<ResourceLocation, CameraTrackDefinition> canonical, Map<ResourceLocation, ResourceLocation> aliases,
			Map<ResourceLocation, List<Integer>> safeEdges,
			Map<ResourceLocation, CameraTrackDefinition> cache, Set<ResourceLocation> visiting) {
		CameraTrackDefinition existing = cache.get(id);
		if (existing != null) {
			return existing;
		}
		CameraTrackDefinition definition = canonical.get(id);
		if (definition == null || !visiting.add(id)) {
			return null;
		}
		List<CameraTrackDefinition.Fragment> resolvedFragments = new ArrayList<>();
		List<CameraTrackDefinition.Fragment> rawFragments = definition.rawFragments();
		for (Integer index : safeEdges.getOrDefault(id, List.of())) {
			CameraTrackDefinition.Fragment raw = rawFragments.get(index.intValue());
			ResourceLocation targetId = resolveAlias(raw.getRef(), canonical, aliases, Map.of(), new HashSet<>());
			if (targetId == null) {
				continue;
			}
			CameraTrackDefinition target = resolveDefinition(targetId, canonical, aliases, safeEdges, cache,
					visiting);
			if (target == null) {
				continue;
			}
			double start = raw.getStart();
			double end = Double.isNaN(raw.getEnd()) ? target.getDuration() : raw.getEnd();
			if (start < 0.0D || end <= start || start > target.getDuration() + EPSILON
					|| end > target.getDuration() + EPSILON) {
				logMessage("track fragment", id, "Fragment bounds out of target duration");
				continue;
			}
			resolvedFragments.add(new CameraTrackDefinition.Fragment(raw.getRef(), target, raw.getOffset(), start,
					end, raw.getScale()));
		}
		visiting.remove(id);
		CameraTrackDefinition resolved = definition.withResolvedFragments(resolvedFragments);
		cache.put(id, resolved);
		return resolved;
	}

	// 记录条目校验失败的调试日志
	private static void logSkip(String kind, ResourceLocation id, RuntimeException error) {
		String message = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
		logMessage(kind, id, message);
	}

	// 记录相机定义错误回退日志
	private static void logMessage(String kind, ResourceLocation id, String message) {
		try {
			MotionValue.LOGGER.warn("Skipped invalid camera " + kind + " " + id + ": " + message);
		} catch (RuntimeException ignored) {
		}
	}
}