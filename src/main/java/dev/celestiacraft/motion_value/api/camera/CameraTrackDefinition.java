package dev.celestiacraft.motion_value.api.camera;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import lombok.Getter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

public class CameraTrackDefinition {
	public static final ResourceLocation LINEAR = ResourceLocation.fromNamespaceAndPath("motion_value", "linear");
	public static final int MAX_FRAGMENT_EXPANSION = 256;
	private static final List<String> TOP_FIELDS = List.of("duration", "first_person", "tracks", "aliases",
			"fragments");
	private static final List<String> TRACK_FIELDS = List.of("channel", "keyframes", "condition", "segment");
	private static final List<String> KEY_FIELDS = List.of("time", "value", "curve", "easing");
	private static final List<String> SEGMENT_FIELDS = List.of("key", "start", "end", "curve", "easing", "fade",
			"transition", "fade_in", "fade_out");
	private static final List<String> FRAGMENT_FIELDS = List.of("ref", "track", "offset", "start", "end", "scale");
	private static final List<String> VECTOR_FIELDS = List.of("x", "y", "z");
	private static final double EPSILON = 0.000001D;
	@Getter
	private final ResourceLocation id;
	@Getter
	private final double duration;
	@Getter
	private final boolean firstPerson;
	@Getter
	private final List<ResourceLocation> aliases;
	private final List<Track> tracks;
	private final List<Fragment> fragments;

	// 保存已校验的镜头轨道定义
	private CameraTrackDefinition(ResourceLocation id, double duration, boolean firstPerson, List<Track> tracks,
			List<ResourceLocation> aliases, List<Fragment> fragments) {
		this.id = id;
		this.duration = duration;
		this.firstPerson = firstPerson;
		this.tracks = List.copyOf(tracks);
		this.aliases = List.copyOf(aliases);
		this.fragments = List.copyOf(fragments);
	}

	// 解析镜头轨道 JSON 定义
	public static CameraTrackDefinition parse(ResourceLocation id, JsonObject arguments) {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(arguments, "arguments");
		requireFields(arguments, TOP_FIELDS);
		double duration = readNumber(arguments.get("duration"), "duration");
		if (duration <= 0.0D) {
			throw new IllegalArgumentException("Camera track duration must be positive");
		}
		boolean firstPerson = arguments.has("first_person")
				&& readBoolean(arguments.get("first_person"), "first_person");
		List<ResourceLocation> aliases = parseAliases(arguments);
		List<Track> tracks = new ArrayList<>();
		if (arguments.has("tracks")) {
			JsonElement element = arguments.get("tracks");
			if (element == null || !element.isJsonArray()) {
				throw new IllegalArgumentException("Expected array: tracks");
			}
			for (JsonElement entry : element.getAsJsonArray()) {
				tracks.add(parseTrack(entry, duration));
			}
		}
		List<Fragment> fragments = parseFragments(arguments, duration);
		if (tracks.isEmpty() && fragments.isEmpty()) {
			throw new IllegalArgumentException("Camera track requires tracks or fragments");
		}
		return new CameraTrackDefinition(id, duration, firstPerson, tracks, aliases, fragments);
	}

	// 在指定动作时间采样整个镜头轨道
	public CameraSample sample(CameraContext context, double tick) {
		Objects.requireNonNull(context, "context");
		if (!Double.isFinite(tick)) {
			return CameraSample.NEUTRAL;
		}
		double time = Math.max(0.0D, Math.min(duration, tick));
		Accumulator accumulator = new Accumulator();
		sampleInto(context, time, accumulator, 0);
		return accumulator.build();
	}

	// 递归采样本定义与片段拼接的贡献
	private void sampleInto(CameraContext context, double time, Accumulator accumulator, int depth) {
		if (depth > MAX_FRAGMENT_EXPANSION) {
			return;
		}
		for (Track track : tracks) {
			sampleTrack(context, time, track, accumulator);
		}
		for (Fragment fragment : fragments) {
			CameraTrackDefinition target = fragment.getTarget();
			if (target == null) {
				continue;
			}
			double startTime = fragment.getOffset();
			double endTime = startTime + (fragment.getEnd() - fragment.getStart()) * fragment.getScale();
			if (time < startTime - EPSILON || time > endTime + EPSILON) {
				continue;
			}
			double local = fragment.getStart() + (time - startTime) / fragment.getScale();
			double clamped = Math.max(0.0D, Math.min(target.duration, local));
			Accumulator child = new Accumulator();
			target.sampleInto(context, clamped, child, depth + 1);
			CameraSample sample = child.build();
			accumulator.addFragmentSample(sample);
		}
	}

	// 采样单条轨道并写入累加器
	private void sampleTrack(CameraContext context, double time, Track track, Accumulator accumulator) {
		if (track.getCondition() != null && !track.getCondition().test(context)) {
			return;
		}
		double envelope = 1.0D;
		Segment segment = track.getSegment();
		if (segment != null) {
			envelope = segmentEnvelope(context, time, segment);
			if (envelope <= 0.0D) {
				return;
			}
		}
		double[] values = evaluateKeyframes(track, time);
		if (values == null) {
			return;
		}
		if (track.getChannel() == Channel.PIVOT) {
			accumulator.addPivot(values[0] * envelope, values[1] * envelope, values[2] * envelope);
			return;
		}
		accumulator.addChannel(track.getChannel(), values[0], envelope);
	}

	// 计算触发段的启用与过渡包络
	private double segmentEnvelope(CameraContext context, double time, Segment segment) {
		if (context.getKeys() == null || !context.getKeys().contains(segment.getKey())) {
			return 0.0D;
		}
		if (time < segment.getStart() || time > segment.getEnd()) {
			return 0.0D;
		}
		double envelope = 1.0D;
		if (segment.getFadeIn() > 0.0D) {
			double ratio = clamp01((time - segment.getStart()) / segment.getFadeIn());
			double value = CameraRegistry.curve(segment.getCurve(), ratio);
			if (!Double.isFinite(value)) {
				value = ratio;
			}
			envelope *= clamp01(value);
		}
		if (segment.getFadeOut() > 0.0D) {
			double ratio = clamp01((segment.getEnd() - time) / segment.getFadeOut());
			double value = CameraRegistry.curve(segment.getCurve(), ratio);
			if (!Double.isFinite(value)) {
				value = ratio;
			}
			envelope *= clamp01(value);
		}
		if (!Double.isFinite(envelope)) {
			return 0.0D;
		}
		return clamp01(envelope);
	}

	// 按时间查找并插值关键帧
	@Nullable
	private double[] evaluateKeyframes(Track track, double time) {
		List<Keyframe> keys = track.getKeyframes();
		if (keys.isEmpty()) {
			return null;
		}
		Keyframe first = keys.get(0);
		if (time <= first.getTime()) {
			return finiteValues(first.getValues());
		}
		Keyframe last = keys.get(keys.size() - 1);
		if (time >= last.getTime()) {
			return finiteValues(last.getValues());
		}
		for (int index = 0; index < keys.size() - 1; index++) {
			Keyframe left = keys.get(index);
			Keyframe right = keys.get(index + 1);
			if (time < left.getTime() || time > right.getTime()) {
				continue;
			}
			double span = right.getTime() - left.getTime();
			double ratio = span <= 0.0D ? 1.0D : (time - left.getTime()) / span;
			double eased = CameraRegistry.curve(left.getCurve(), clamp01(ratio));
			if (!Double.isFinite(eased)) {
				eased = clamp01(ratio);
			}
			double[] leftValues = left.getValues();
			double[] rightValues = right.getValues();
			double[] result = new double[leftValues.length];
			for (int axis = 0; axis < result.length; axis++) {
				result[axis] = leftValues[axis] + (rightValues[axis] - leftValues[axis]) * eased;
			}
			return finiteValues(result);
		}
		return finiteValues(last.getValues());
	}

	// 校验采样值均为有限数
	@Nullable
	private static double[] finiteValues(double[] values) {
		for (double value : values) {
			if (!Double.isFinite(value)) {
				return null;
			}
		}
		return values;
	}

	// 解析别名列表
	private static List<ResourceLocation> parseAliases(JsonObject arguments) {
		if (!arguments.has("aliases")) {
			return List.of();
		}
		JsonElement element = arguments.get("aliases");
		if (element == null || !element.isJsonArray()) {
			throw new IllegalArgumentException("Expected array: aliases");
		}
		Set<ResourceLocation> result = new LinkedHashSet<>();
		for (JsonElement entry : element.getAsJsonArray()) {
			result.add(parseId(entry, "alias"));
		}
		return List.copyOf(result);
	}

	// 解析片段拼接列表
	private static List<Fragment> parseFragments(JsonObject arguments, double duration) {
		if (!arguments.has("fragments")) {
			return List.of();
		}
		JsonElement element = arguments.get("fragments");
		if (element == null || !element.isJsonArray()) {
			throw new IllegalArgumentException("Expected array: fragments");
		}
		List<Fragment> result = new ArrayList<>();
		for (JsonElement entry : element.getAsJsonArray()) {
			result.add(parseFragment(entry));
		}
		return result;
	}

	// 解析单个片段引用
	private static Fragment parseFragment(JsonElement element) {
		if (element == null || !element.isJsonObject()) {
			throw new IllegalArgumentException("Camera fragment must be object");
		}
		JsonObject object = element.getAsJsonObject();
		requireFields(object, FRAGMENT_FIELDS);
		JsonElement refElement = object.has("ref") ? object.get("ref") : object.get("track");
		ResourceLocation ref = parseId(refElement, "ref");
		double offset = object.has("offset") ? readNumber(object.get("offset"), "offset") : 0.0D;
		double start = object.has("start") ? readNumber(object.get("start"), "start") : 0.0D;
		if (offset < 0.0D || start < 0.0D) {
			throw new IllegalArgumentException("Camera fragment offset and start must be non-negative");
		}
		double end = object.has("end") ? readNumber(object.get("end"), "end") : Double.NaN;
		if (!Double.isNaN(end) && end <= start) {
			throw new IllegalArgumentException("Camera fragment end must exceed start");
		}
		double scale = object.has("scale") ? readNumber(object.get("scale"), "scale") : 1.0D;
		if (scale <= 0.0D) {
			throw new IllegalArgumentException("Camera fragment scale must be positive");
		}
		return new Fragment(ref, offset, start, end, scale);
	}

	// 解析单条通道轨道
	private static Track parseTrack(JsonElement element, double duration) {
		if (element == null || !element.isJsonObject()) {
			throw new IllegalArgumentException("Camera track must be object");
		}
		JsonObject object = element.getAsJsonObject();
		requireFields(object, TRACK_FIELDS);
		Channel channel = parseChannel(readString(object.get("channel"), "channel"));
		if (!object.has("keyframes")) {
			throw new IllegalArgumentException("Missing camera keyframes");
		}
		JsonElement keysElement = object.get("keyframes");
		if (!keysElement.isJsonArray() || keysElement.getAsJsonArray().isEmpty()) {
			throw new IllegalArgumentException("Camera keyframes must be non-empty array");
		}
		List<Keyframe> keys = new ArrayList<>();
		for (JsonElement entry : keysElement.getAsJsonArray()) {
			keys.add(parseKeyframe(entry, channel, duration));
		}
		keys.sort(Comparator.comparingDouble(Keyframe::getTime));
		for (int index = 1; index < keys.size(); index++) {
			if (keys.get(index).getTime() <= keys.get(index - 1).getTime()) {
				throw new IllegalArgumentException("Camera keyframe times must be unique");
			}
		}
		CameraCondition condition = null;
		if (object.has("condition")) {
			condition = CameraConditionParser.parse(object.get("condition"), CameraRegistry.conditionSnapshot());
		}
		Segment segment = null;
		if (object.has("segment")) {
			segment = parseSegment(object.get("segment"), duration);
		}
		return new Track(channel, keys, condition, segment);
	}

	// 解析单个关键帧
	private static Keyframe parseKeyframe(JsonElement element, Channel channel, double duration) {
		if (element == null || !element.isJsonObject()) {
			throw new IllegalArgumentException("Camera keyframe must be object");
		}
		JsonObject object = element.getAsJsonObject();
		requireFields(object, KEY_FIELDS);
		double time = readNumber(object.get("time"), "time");
		if (time < 0.0D || time > duration + EPSILON) {
			throw new IllegalArgumentException("Camera keyframe time out of range");
		}
		JsonElement valueElement = object.get("value");
		double[] values;
		if (channel == Channel.PIVOT) {
			values = readVector(valueElement, "value");
		} else {
			values = new double[] {readNumber(valueElement, "value")};
		}
		ResourceLocation curve = LINEAR;
		if (object.has("curve")) {
			curve = parseId(object.get("curve"), "curve");
		} else if (object.has("easing")) {
			curve = parseId(object.get("easing"), "easing");
		}
		return new Keyframe(time, values, curve);
	}

	// 解析触发段配置
	private static Segment parseSegment(JsonElement element, double duration) {
		if (element == null || !element.isJsonObject()) {
			throw new IllegalArgumentException("Camera segment must be object");
		}
		JsonObject object = element.getAsJsonObject();
		requireFields(object, SEGMENT_FIELDS);
		if (!object.has("key")) {
			throw new IllegalArgumentException("Missing camera segment key");
		}
		ResourceLocation key = parseId(object.get("key"), "key");
		double start = object.has("start") ? readNumber(object.get("start"), "start") : 0.0D;
		double end = object.has("end") ? readNumber(object.get("end"), "end") : duration;
		if (start < 0.0D || end < start || end > duration + EPSILON) {
			throw new IllegalArgumentException("Invalid camera segment range");
		}
		ResourceLocation curve = LINEAR;
		if (object.has("curve")) {
			curve = parseId(object.get("curve"), "curve");
		} else if (object.has("easing")) {
			curve = parseId(object.get("easing"), "easing");
		}
		double fade = 0.0D;
		if (object.has("fade")) {
			fade = readNumber(object.get("fade"), "fade");
		} else if (object.has("transition")) {
			fade = readNumber(object.get("transition"), "transition");
		}
		double fadeIn = object.has("fade_in") ? readNumber(object.get("fade_in"), "fade_in") : fade;
		double fadeOut = object.has("fade_out") ? readNumber(object.get("fade_out"), "fade_out") : fade;
		if (fade < 0.0D || fadeIn < 0.0D || fadeOut < 0.0D) {
			throw new IllegalArgumentException("Camera segment fade must be non-negative");
		}
		return new Segment(key, start, end, curve, fadeIn, fadeOut);
	}

	// 解析通道名称
	private static Channel parseChannel(String raw) {
		String normalized = raw.trim().toLowerCase(Locale.ROOT);
		switch (normalized) {
			case "pivot":
				return Channel.PIVOT;
			case "boom":
				return Channel.BOOM;
			case "fov":
			case "fov_offset":
				return Channel.FOV_OFFSET;
			case "fov_target":
				return Channel.FOV_TARGET;
			case "fov_weight":
				return Channel.FOV_WEIGHT;
			case "roll":
				return Channel.ROLL;
			case "yaw":
				return Channel.YAW;
			case "pitch":
				return Channel.PITCH;
			case "damping":
				return Channel.DAMPING;
			default:
				throw new IllegalArgumentException("Unknown camera channel: " + raw);
		}
	}

	// 读取三维向量字段
	private static double[] readVector(@Nullable JsonElement element, String name) {
		if (element == null) {
			throw new IllegalArgumentException("Missing camera vector: " + name);
		}
		if (element.isJsonArray()) {
			JsonArray array = element.getAsJsonArray();
			if (array.size() != 3) {
				throw new IllegalArgumentException("Expected 3 components: " + name);
			}
			double[] result = new double[3];
			for (int axis = 0; axis < 3; axis++) {
				result[axis] = readNumber(array.get(axis), name);
			}
			return result;
		}
		if (element.isJsonObject()) {
			JsonObject object = element.getAsJsonObject();
			requireFields(object, VECTOR_FIELDS);
			return new double[] {readNumber(object.get("x"), "x"), readNumber(object.get("y"), "y"),
					readNumber(object.get("z"), "z")};
		}
		throw new IllegalArgumentException("Expected vector: " + name);
	}

	// 校验对象仅含允许字段
	private static void requireFields(JsonObject object, List<String> allowed) {
		for (String key : object.keySet()) {
			if (!allowed.contains(key)) {
				throw new IllegalArgumentException("Unknown camera field: " + key);
			}
		}
	}

	// 读取字符串字段
	private static String readString(@Nullable JsonElement element, String name) {
		if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()
				|| element.getAsString().isBlank()) {
			throw new IllegalArgumentException("Expected non-empty string: " + name);
		}
		return element.getAsString();
	}

	// 读取有限数字字段
	private static double readNumber(@Nullable JsonElement element, String name) {
		if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
			throw new IllegalArgumentException("Expected finite number: " + name);
		}
		double value = element.getAsDouble();
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException("Expected finite number: " + name);
		}
		return value;
	}

	// 读取布尔字段
	private static boolean readBoolean(@Nullable JsonElement element, String name) {
		if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isBoolean()) {
			throw new IllegalArgumentException("Expected boolean: " + name);
		}
		return element.getAsBoolean();
	}

	// 读取资源位置字段
	private static ResourceLocation parseId(@Nullable JsonElement element, String name) {
		return ResourceLocation.parse(readString(element, name));
	}

	// 将比例限制在零到一
	private static double clamp01(double value) {
		return Math.max(0.0D, Math.min(1.0D, value));
	}

	// 复制定义并替换为已解析片段
	CameraTrackDefinition withResolvedFragments(List<Fragment> resolved) {
		return new CameraTrackDefinition(id, duration, firstPerson, tracks, aliases, resolved);
	}

	// 返回解析阶段的原始片段列表
	List<Fragment> rawFragments() {
		return fragments;
	}

	private enum Channel {
		PIVOT,
		BOOM,
		FOV_OFFSET,
		FOV_TARGET,
		FOV_WEIGHT,
		ROLL,
		YAW,
		PITCH,
		DAMPING
	}

	private static class Keyframe {
		@Getter
		private final double time;
		@Getter
		private final double[] values;
		@Getter
		private final ResourceLocation curve;

		// 保存关键帧时间、值与缓动
		private Keyframe(double time, double[] values, ResourceLocation curve) {
			this.time = time;
			this.values = values;
			this.curve = curve;
		}
	}

	private static class Segment {
		@Getter
		private final ResourceLocation key;
		@Getter
		private final double start;
		@Getter
		private final double end;
		@Getter
		private final ResourceLocation curve;
		@Getter
		private final double fadeIn;
		@Getter
		private final double fadeOut;

		// 保存触发段范围与过渡配置
		private Segment(ResourceLocation key, double start, double end, ResourceLocation curve, double fadeIn,
				double fadeOut) {
			this.key = key;
			this.start = start;
			this.end = end;
			this.curve = curve;
			this.fadeIn = fadeIn;
			this.fadeOut = fadeOut;
		}
	}

	private static class Track {
		@Getter
		private final Channel channel;
		@Getter
		private final List<Keyframe> keyframes;
		@Getter
		private final @Nullable CameraCondition condition;
		@Getter
		private final @Nullable Segment segment;

		// 保存通道、关键帧、条件与触发段
		private Track(Channel channel, List<Keyframe> keyframes, @Nullable CameraCondition condition,
				@Nullable Segment segment) {
			this.channel = channel;
			this.keyframes = List.copyOf(keyframes);
			this.condition = condition;
			this.segment = segment;
		}
	}

	static class Fragment {
		@Getter
		private final ResourceLocation ref;
		@Getter
		private final @Nullable CameraTrackDefinition target;
		@Getter
		private final double offset;
		@Getter
		private final double start;
		@Getter
		private final double end;
		@Getter
		private final double scale;

		// 保存片段引用与时间映射
		Fragment(ResourceLocation ref, double offset, double start, double end, double scale) {
			this(ref, null, offset, start, end, scale);
		}

		// 保存已解析目标与时间映射
		Fragment(ResourceLocation ref, @Nullable CameraTrackDefinition target, double offset, double start,
				double end, double scale) {
			this.ref = ref;
			this.target = target;
			this.offset = offset;
			this.start = start;
			this.end = end;
			this.scale = scale;
		}
	}

	private static class Accumulator {
		private double pivotX;
		private double pivotY;
		private double pivotZ;
		private double boom;
		private double fovOffset;
		private double fovTargetSum;
		private double fovTargetWeight;
		private double fovWeight;
		private double roll;
		private double yaw;
		private double pitch;
		private double damping = 1.0D;
		private boolean touched;

		// 累加枢轴偏移
		private void addPivot(double x, double y, double z) {
			pivotX += x;
			pivotY += y;
			pivotZ += z;
			touched = true;
		}

		// 按通道累加标量贡献
		private void addChannel(Channel channel, double value, double envelope) {
			switch (channel) {
				case BOOM:
					boom += value * envelope;
					break;
				case FOV_OFFSET:
					fovOffset += value * envelope;
					break;
				case FOV_TARGET:
					fovTargetSum += value * envelope;
					fovTargetWeight += envelope;
					break;
				case FOV_WEIGHT:
					fovWeight += value * envelope;
					break;
				case ROLL:
					roll += value * envelope;
					break;
				case YAW:
					yaw += value * envelope;
					break;
				case PITCH:
					pitch += value * envelope;
					break;
				case DAMPING:
					damping *= 1.0D + (value - 1.0D) * envelope;
					break;
				default:
					break;
			}
			touched = true;
		}

		// 累加片段样本的各通道贡献
		private void addFragmentSample(CameraSample sample) {
			if (sample == null) {
				return;
			}
			pivotX += sample.getPivot().x;
			pivotY += sample.getPivot().y;
			pivotZ += sample.getPivot().z;
			boom += sample.getBoom();
			fovOffset += sample.getFovOffset();
			if (sample.getFovWeight() > 0.0D) {
				fovTargetSum += sample.getFovTarget() * sample.getFovWeight();
				fovTargetWeight += sample.getFovWeight();
			}
			fovWeight += sample.getFovWeight();
			roll += sample.getRoll();
			yaw += sample.getYaw();
			pitch += sample.getPitch();
			damping *= sample.getDamping();
			touched = true;
		}

		// 构造不可变相机样本并回退非法数值
		private CameraSample build() {
			if (!touched) {
				return CameraSample.NEUTRAL;
			}
			double target = fovTargetWeight > 0.0D ? fovTargetSum / fovTargetWeight : 0.0D;
			double weight = clamp01(fovWeight);
			if (!Double.isFinite(pivotX) || !Double.isFinite(pivotY) || !Double.isFinite(pivotZ)
					|| !Double.isFinite(boom) || !Double.isFinite(fovOffset) || !Double.isFinite(target)
					|| !Double.isFinite(weight) || !Double.isFinite(roll) || !Double.isFinite(yaw)
					|| !Double.isFinite(pitch) || !Double.isFinite(damping)) {
				return CameraSample.NEUTRAL;
			}
			return new CameraSample(new Vec3(pivotX, pivotY, pivotZ), boom, fovOffset, target, weight, roll, yaw,
					pitch, damping);
		}
	}
}