package dev.celestiacraft.motion_value.api.camera;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class CameraShakes {
	public static final int MAX_INSTANCES = 32;
	private static final double TICKS_PER_SECOND = 20.0D;
	private static final double TWO_PI = Math.PI * 2.0D;
	private final List<Instance> instances = new ArrayList<>();
	private long nextSequence = 1L;

	// 触发单次震动, 同来源同定义按策略替换或刷新
	public void trigger(ResourceLocation source, CameraShakeDefinition definition, @Nullable Vec3 origin,
			double strength, double now) {
		if (source == null || definition == null || !Double.isFinite(strength) || strength <= 0.0D
				|| !Double.isFinite(now)) {
			return;
		}
		if (origin != null && !finite(origin)) {
			return;
		}
		try {
			definition.validate();
		} catch (RuntimeException exception) {
			return;
		}
		prune(now);
		Instance existing = findExisting(source, definition.getId());
		if (existing != null) {
			if (definition.getPolicy() == CameraShakeDefinition.Policy.REFRESH) {
				existing.definition = definition;
				existing.startTime = now;
				existing.strength = Math.max(existing.strength, strength);
				if (origin != null) {
					existing.origin = origin;
				}
				existing.sequence = nextSequence++;
				return;
			}
			instances.remove(existing);
		}
		while (instances.size() >= MAX_INSTANCES) {
			evictOldest();
		}
		instances.add(new Instance(source, definition, origin, strength, now, nextSequence++));
	}

	// 按真实渲染时间采样全部活动震动的合成贡献
	public CameraSample sample(CameraContext context, double now) {
		if (context == null || !Double.isFinite(now)) {
			return CameraSample.NEUTRAL;
		}
		prune(now);
		if (instances.isEmpty()) {
			return CameraSample.NEUTRAL;
		}
		List<Contribution> contributions = new ArrayList<>();
		Map<ResourceLocation, Double> totals = new LinkedHashMap<>();
		Map<ResourceLocation, Double> stackCaps = new LinkedHashMap<>();
		for (Instance instance : instances) {
			Contribution contribution = contribution(context, instance, now);
			if (contribution == null) {
				continue;
			}
			contributions.add(contribution);
			ResourceLocation definitionId = contribution.definition.getId();
			double total = totals.getOrDefault(definitionId, 0.0D) + contribution.scale;
			totals.put(definitionId, total);
			stackCaps.putIfAbsent(definitionId, contribution.definition.getMaxStack());
		}
		if (contributions.isEmpty()) {
			return CameraSample.NEUTRAL;
		}
		Vec3 pivot = Vec3.ZERO;
		double roll = 0.0D;
		for (Contribution contribution : contributions) {
			ResourceLocation definitionId = contribution.definition.getId();
			double total = totals.getOrDefault(definitionId, 0.0D);
			double cap = stackCaps.getOrDefault(definitionId, total);
			double factor = total > cap && total > 0.0D ? cap / total : 1.0D;
			double scale = contribution.scale * factor;
			pivot = pivot.add(contribution.pivot.scale(scale));
			roll += contribution.roll * scale;
		}
		CameraSample result = new CameraSample(pivot, 0.0D, 0.0D, 0.0D, 0.0D, roll, 0.0D, 0.0D, 1.0D);
		return result.clamp(context);
	}

	// 查询是否存在活动震动实例
	public boolean active() {
		return !instances.isEmpty();
	}

	// 返回当前保留的活动实例数量
	public int activeCount() {
		return instances.size();
	}

	// 清空全部波动实例
	public void clear() {
		instances.clear();
	}

	// 清除已经超过寿命的实例
	void prune(double now) {
		Iterator<Instance> iterator = instances.iterator();
		while (iterator.hasNext()) {
			Instance instance = iterator.next();
			double elapsedTicks = (now - instance.startTime) * TICKS_PER_SECOND;
			if (elapsedTicks >= instance.definition.getDuration()) {
				iterator.remove();
			}
		}
	}

	// 查找同来源同定义的既有实例
	@Nullable
	private Instance findExisting(ResourceLocation source, ResourceLocation definitionId) {
		for (Instance instance : instances) {
			if (instance.source.equals(source) && instance.definition.getId().equals(definitionId)) {
				return instance;
			}
		}
		return null;
	}

	// 淘汰触发最早的实例
	private void evictOldest() {
		Instance oldest = null;
		for (Instance instance : instances) {
			if (oldest == null || instance.sequence < oldest.sequence) {
				oldest = instance;
			}
		}
		if (oldest != null) {
			instances.remove(oldest);
		}
	}

	// 计算单个实例本帧的未缩放贡献
	@Nullable
	private static Contribution contribution(CameraContext context, Instance instance, double now) {
		CameraContext.Mode mode = context.getMode();
		CameraShakeDefinition definition = instance.definition;
		boolean firstPerson = mode == CameraContext.Mode.FIRST_PERSON;
		if (mode != CameraContext.Mode.BACK && !(firstPerson && definition.isFirstPerson())) {
			return null;
		}
		double elapsedSeconds = now - instance.startTime;
		double elapsedTicks = elapsedSeconds * TICKS_PER_SECOND;
		if (elapsedTicks < 0.0D || elapsedTicks >= definition.getDuration()) {
			return null;
		}
		double envelope = envelope(definition, elapsedTicks);
		if (envelope <= 0.0D) {
			return null;
		}
		double attenuation = attenuation(definition, context, instance.origin);
		if (attenuation <= 0.0D) {
			return null;
		}
		double scale = Math.min(instance.strength, definition.getMaxSingle()) * envelope * attenuation;
		if (!Double.isFinite(scale) || scale <= 0.0D) {
			return null;
		}
		double phase = TWO_PI * definition.getFrequency() * elapsedSeconds
				+ phaseOffset(instance.source, definition.getId());
		double waveX = Math.sin(phase);
		double waveY = Math.sin(phase + Math.PI * 0.5D);
		double waveZ = Math.sin(phase + Math.PI);
		double waveRoll = Math.sin(phase + Math.PI * 1.5D);
		Vec3 pivot = Vec3.ZERO;
		if (!firstPerson) {
			Vec3 position = definition.getPosition();
			Vec3 offset = new Vec3(position.x * waveX, position.y * waveY, position.z * waveZ);
			if (definition.getDirection() == CameraShakeDefinition.Direction.WORLD) {
				offset = worldToLocal(offset, context.getYaw(), context.getPitch());
			}
			pivot = offset;
		}
		double roll = definition.getRoll() * waveRoll;
		return new Contribution(definition, pivot, roll, scale);
	}

	// 计算包络强度, 起点满幅向终点衰减
	private static double envelope(CameraShakeDefinition definition, double elapsedTicks) {
		double start = definition.getEnvelopeStart();
		double end = definition.getEnvelopeEnd();
		if (start == end || elapsedTicks < start || elapsedTicks >= end) {
			return 0.0D;
		}
		double progress = (elapsedTicks - start) / (end - start);
		return clampUnit(evaluateCurve(definition.getEnvelopeCurve(), 1.0D - progress));
	}

	// 按镜头到来源的距离计算衰减系数
	private static double attenuation(CameraShakeDefinition definition, CameraContext context, @Nullable Vec3 origin) {
		double maxDistance = definition.getMaxDistance();
		Vec3 position = context.getPosition();
		if (maxDistance <= 0.0D || origin == null || position == null) {
			return 1.0D;
		}
		double distance = position.distanceTo(origin);
		if (!Double.isFinite(distance) || distance >= maxDistance) {
			return 0.0D;
		}
		return clampUnit(evaluateCurve(definition.getAttenuationCurve(), 1.0D - distance / maxDistance));
	}

	// 将世界方向偏移投影到镜头的右上前三轴
	static Vec3 worldToLocal(Vec3 offset, double yawDegrees, double pitchDegrees) {
		double radians = Math.toRadians(yawDegrees);
		double sin = Math.sin(radians);
		double cos = Math.cos(radians);
		double right = offset.x * (-cos) + offset.z * (-sin);
		double front = offset.x * (-sin) + offset.z * cos;
		double pitch = Math.toRadians(pitchDegrees);
		double up = offset.y * Math.cos(pitch) + front * Math.sin(pitch);
		double forward = front * Math.cos(pitch) - offset.y * Math.sin(pitch);
		return new Vec3(right, up, forward);
	}

	// 按来源与定义计算确定性的相位偏移
	private static double phaseOffset(ResourceLocation source, ResourceLocation definitionId) {
		int hash = 31 * source.hashCode() + definitionId.hashCode();
		int unsigned = hash & 0x7FFFFFFF;
		return (unsigned % 360) * (Math.PI / 180.0D);
	}

	// 求值曲线并在未知或非有限时回退线性
	private static double evaluateCurve(ResourceLocation curve, double value) {
		double input = clampUnit(value);
		if (curve == null || !CameraRegistry.hasCurve(curve)) {
			return input;
		}
		try {
			double evaluated = CameraRegistry.curve(curve, input);
			if (Double.isFinite(evaluated)) {
				return evaluated;
			}
		} catch (RuntimeException exception) {
			return input;
		}
		return input;
	}

	// 限制比例到 0..1
	private static double clampUnit(double value) {
		if (!Double.isFinite(value)) {
			return 0.0D;
		}
		return Math.max(0.0D, Math.min(1.0D, value));
	}

	// 校验三维向量有限
	private static boolean finite(Vec3 value) {
		return Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
	}

	private static class Instance {
		private final ResourceLocation source;
		private CameraShakeDefinition definition;
		private @Nullable Vec3 origin;
		private double strength;
		private double startTime;
		private long sequence;

		// 保存单次触发的来源, 强度与起始时间
		private Instance(ResourceLocation source, CameraShakeDefinition definition, @Nullable Vec3 origin,
				double strength, double startTime, long sequence) {
			this.source = source;
			this.definition = definition;
			this.origin = origin;
			this.strength = strength;
			this.startTime = startTime;
			this.sequence = sequence;
		}
	}

	private static class Contribution {
		private final CameraShakeDefinition definition;
		private final Vec3 pivot;
		private final double roll;
		private final double scale;

		// 保存单帧未缩放的抖动通道与强度
		private Contribution(CameraShakeDefinition definition, Vec3 pivot, double roll, double scale) {
			this.definition = definition;
			this.pivot = pivot;
			this.roll = roll;
			this.scale = scale;
		}
	}
}