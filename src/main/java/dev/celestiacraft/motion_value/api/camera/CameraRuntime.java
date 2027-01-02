package dev.celestiacraft.motion_value.api.camera;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.action.ActionSnapshot;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

class CameraRuntime {
	private static final double TPS = 20.0D;
	private static final double EPSILON = 1.0E-9D;
	private final CameraShakes shakes = new CameraShakes();
	private final List<TrackInstance> tracks = new ArrayList<>();
	private final List<FocusInstance> focuses = new ArrayList<>();
	private final List<AngleInstance> limits = new ArrayList<>();
	private final long clockBaseNanos;
	private long tokenCounter;
	private long lastRevision;
	private long pausedAtNanos;
	private long pausedTotalNanos;
	private boolean paused;
	private CameraSample last = CameraSample.NEUTRAL;
	private ActionSnapshot bound;
	private ResourceLocation boundTrack;
	private double boundStrength;

	synchronized boolean bindAction(ActionSnapshot action, @Nullable ResourceLocation track, double strength) {
		syncRevision();
		if (action == null || !action.isActive() || !Double.isFinite(strength) || strength < 0.0
				|| (track != null && CameraRegistry.getTrack(track) == null)) {
			return false;
		}
		bound = track == null ? null : action;
		boundTrack = track;
		boundStrength = strength;
		return true;
	}

	private void updateBinding(@Nullable ActionSnapshot action) {
		if (bound != null && (action == null || !action.isActive() || action.getInstanceId() != bound.getInstanceId()
				|| action.getEntityId() != bound.getEntityId() || !Objects.equals(action.getActorId(), bound.getActorId()))) {
			bound = null;
			boundTrack = null;
		}
	}

	synchronized CameraSample snapshot() {
		syncRevision();
		return last;
	}

	// 初始化相机运行时与单调时钟
	CameraRuntime() {
		clockBaseNanos = System.nanoTime();
		lastRevision = safeRevision();
	}

	// 查询动作轨道或瞬态效果是否有任一活动来源
	synchronized boolean active(@Nullable ActionSnapshot action) {
		syncRevision();
		updateBinding(action);
		if (!tracks.isEmpty() || shakes.active()) {
			double now = nowSeconds();
			pruneTracks(now);
			shakes.prune(now);
		}
		if (!tracks.isEmpty() || !focuses.isEmpty() || !limits.isEmpty() || shakes.active()
				|| !CameraRegistry.modifiers().isEmpty()) {
			return true;
		}
		if (action != null && action.isActive()) {
			ResourceLocation track = bound == null ? action.getCameraTrack() : boundTrack;
			double strength = bound == null ? action.getCameraStrength() : boundStrength;
			if (track != null && strength > 0.0 && CameraRegistry.getTrack(track) != null) {
				return true;
			}
		}
		last = CameraSample.NEUTRAL;
		return false;
	}

	// 按固定顺序合成当前帧相机样本
	synchronized CameraSample frame(@Nullable CameraContext context, double nowSeconds, double dtSeconds,
			double shakeStrength) {
		try {
			syncRevision();
			last = CameraSample.NEUTRAL;
			if (context == null || !Double.isFinite(nowSeconds)) {
				return CameraSample.NEUTRAL;
			}
			if (paused || !observerAllowed(context)) {
				return CameraSample.NEUTRAL;
			}
			CameraContext.Mode mode = context.getMode();
			if (mode == null || mode == CameraContext.Mode.FRONT) {
				return CameraSample.NEUTRAL;
			}
			boolean firstPerson = mode == CameraContext.Mode.FIRST_PERSON;
			updateBinding(context.getAction());
			context = context.withDeltaSeconds(Double.isFinite(dtSeconds) ? clamp(dtSeconds, 0.0, 0.1) : 0.0);
			if (bound != null) {
				context = context.withTrack(boundTrack);
			}
			pruneTracks(nowSeconds);
			CameraSample composite = CameraSample.NEUTRAL;
			composite = addActionTrack(context, composite, firstPerson);
			composite = addOneShotTracks(context, composite, nowSeconds, firstPerson);
			composite = addShakes(context, composite, nowSeconds, shakeStrength, firstPerson);
			if (!firstPerson) {
				composite = applyModifiers(context, composite);
				composite = applyFocus(context, composite);
				composite = applyAngleLimits(composite);
			}
			CameraSample clamped = composite.clamp(context);
			last = clamped.finite() ? clamped : CameraSample.NEUTRAL;
			return last;
		} catch (RuntimeException exception) {
			return CameraSample.NEUTRAL;
		}
	}

	// 清空全部瞬态效果并失效已发放句柄
	synchronized void clear() {
		syncRevision();
		last = CameraSample.NEUTRAL;
		updateBinding(null);
		tracks.clear();
		focuses.clear();
		limits.clear();
		shakes.clear();
	}

	// 接收语义提示并转发为震动或命中冲击
	synchronized void receive(@Nullable ResourceLocation source, @Nullable ResourceLocation preset,
			@Nullable Vec3 origin, double strength, boolean impact) {
		triggerShake(source, preset, origin, strength, impact);
	}

	// 在本地显式触发指定震动定义
	synchronized void triggerShake(@Nullable ResourceLocation source, @Nullable ResourceLocation preset,
			@Nullable Vec3 origin, double strength, boolean impact) {
		syncRevision();
		if (preset == null || !Double.isFinite(strength) || strength <= 0.0D) {
			return;
		}
		CameraShakeDefinition definition;
		try {
			definition = CameraRegistry.getShake(preset);
		} catch (RuntimeException exception) {
			definition = null;
		}
		if (definition == null) {
			debug("Ignored unknown camera shake: " + preset);
			return;
		}
		Vec3 safeOrigin = origin != null && finiteVec(origin) ? origin : null;
		ResourceLocation resolvedSource = source == null ? preset : source;
		try {
			shakes.trigger(resolvedSource, definition, safeOrigin, strength, nowSeconds());
		} catch (RuntimeException exception) {
			debug("Ignored camera shake trigger failure: " + preset);
		}
	}

	// 返回包含暂停补偿的单调真实秒
	synchronized double nowSeconds() {
		long nowNanos = System.nanoTime();
		if (paused) {
			return (pausedAtNanos - clockBaseNanos - pausedTotalNanos) / 1.0E9D;
		}
		return (nowNanos - clockBaseNanos - pausedTotalNanos) / 1.0E9D;
	}

	// 暂停或恢复真实时钟, 幂等处理重复调用
	synchronized void pause(boolean value) {
		if (value == paused) {
			return;
		}
		if (value) {
			paused = true;
			pausedAtNanos = System.nanoTime();
			return;
		}
		long nowNanos = System.nanoTime();
		long delta = nowNanos - pausedAtNanos;
		if (delta > 0L) {
			pausedTotalNanos += delta;
		}
		paused = false;
	}

	// 查询当前是否处于暂停状态
	synchronized boolean isPaused() {
		return paused;
	}

	// 登记一次性轨道实例并返回令牌句柄
	synchronized CameraApi.TrackHandle playTrack(@Nullable ResourceLocation trackId, double strength,
			double nowSeconds) {
		syncRevision();
		if (trackId == null || !Double.isFinite(strength) || strength <= 0.0D || !Double.isFinite(nowSeconds)) {
			return new CameraApi.TrackHandle(this, 0L, trackId);
		}
		CameraTrackDefinition definition;
		try {
			definition = CameraRegistry.getTrack(trackId);
		} catch (RuntimeException exception) {
			definition = null;
		}
		if (definition == null) {
			debug("Ignored unknown camera track: " + trackId);
			return new CameraApi.TrackHandle(this, 0L, trackId);
		}
		pruneTracks(nowSeconds);
		long token = newToken();
		tracks.add(new TrackInstance(token, trackId, strength, nowSeconds));
		return new CameraApi.TrackHandle(this, token, trackId);
	}

	// 按令牌取消一次性轨道
	synchronized boolean stopTrack(@Nullable CameraApi.TrackHandle handle) {
		syncRevision();
		if (handle == null || handle.owner != this || handle.getToken() == 0L) {
			return false;
		}
		pruneTracks(nowSeconds());
		Iterator<TrackInstance> iterator = tracks.iterator();
		while (iterator.hasNext()) {
			TrackInstance instance = iterator.next();
			if (instance.token == handle.getToken()) {
				iterator.remove();
				return true;
			}
		}
		return false;
	}

	// 按轨道 id 取消全部一次性实例
	synchronized boolean stopTrack(@Nullable ResourceLocation trackId) {
		syncRevision();
		if (trackId == null) {
			return false;
		}
		pruneTracks(nowSeconds());
		boolean removed = false;
		Iterator<TrackInstance> iterator = tracks.iterator();
		while (iterator.hasNext()) {
			if (trackId.equals(iterator.next().trackId)) {
				iterator.remove();
				removed = true;
			}
		}
		return removed;
	}

	// 判断轨道令牌是否仍对应活动实例
	synchronized boolean isTrackHandleValid(long token) {
		if (token == 0L) {
			return false;
		}
		syncRevision();
		pruneTracks(nowSeconds());
		return findTrack(token) != null;
	}

	// 查询指定轨道 id 是否存在活动实例
	synchronized boolean isTrackActive(@Nullable ResourceLocation trackId) {
		if (trackId == null) {
			return false;
		}
		syncRevision();
		pruneTracks(nowSeconds());
		for (TrackInstance instance : tracks) {
			if (trackId.equals(instance.trackId)) {
				return true;
			}
		}
		return false;
	}

	// 查询是否存在活动一次性轨道
	synchronized boolean hasActiveTracks() {
		syncRevision();
		pruneTracks(nowSeconds());
		return !tracks.isEmpty();
	}

	// 添加焦点绑定句柄
	synchronized CameraApi.FocusHandle focus(@Nullable Vec3 target, double weight) {
		syncRevision();
		if (target == null || !finiteVec(target) || !Double.isFinite(weight) || weight <= 0.0D) {
			return new CameraApi.FocusHandle(this, 0L);
		}
		double clampedWeight = clamp(weight, 0.0D, 1.0D);
		long token = newToken();
		focuses.add(new FocusInstance(token, target, clampedWeight));
		return new CameraApi.FocusHandle(this, token);
	}

	// 按令牌移除焦点绑定
	synchronized boolean clearFocus(@Nullable CameraApi.FocusHandle handle) {
		syncRevision();
		if (handle == null || handle.owner != this || handle.getToken() == 0L) {
			return false;
		}
		Iterator<FocusInstance> iterator = focuses.iterator();
		while (iterator.hasNext()) {
			if (iterator.next().token == handle.getToken()) {
				iterator.remove();
				return true;
			}
		}
		return false;
	}

	// 判断焦点令牌是否仍然有效
	synchronized boolean isFocusHandleValid(long token) {
		if (token == 0L) {
			return false;
		}
		syncRevision();
		for (FocusInstance instance : focuses) {
			if (instance.token == token) {
				return true;
			}
		}
		return false;
	}

	// 添加视角偏移约束句柄
	synchronized CameraApi.AngleHandle limitAngles(double minYaw, double maxYaw, double minPitch,
			double maxPitch) {
		syncRevision();
		if (!Double.isFinite(minYaw) || !Double.isFinite(maxYaw) || !Double.isFinite(minPitch)
				|| !Double.isFinite(maxPitch) || minYaw > maxYaw || minPitch > maxPitch) {
			return new CameraApi.AngleHandle(this, 0L);
		}
		long token = newToken();
		limits.add(new AngleInstance(token, minYaw, maxYaw, minPitch, maxPitch));
		return new CameraApi.AngleHandle(this, token);
	}

	// 按令牌移除视角偏移约束
	synchronized boolean clearAngleLimit(@Nullable CameraApi.AngleHandle handle) {
		syncRevision();
		if (handle == null || handle.owner != this || handle.getToken() == 0L) {
			return false;
		}
		Iterator<AngleInstance> iterator = limits.iterator();
		while (iterator.hasNext()) {
			if (iterator.next().token == handle.getToken()) {
				iterator.remove();
				return true;
			}
		}
		return false;
	}

	// 判断视角约束令牌是否仍然有效
	synchronized boolean isAngleHandleValid(long token) {
		if (token == 0L) {
			return false;
		}
		syncRevision();
		for (AngleInstance instance : limits) {
			if (instance.token == token) {
				return true;
			}
		}
		return false;
	}

	// 查询是否存在活动震动实例
	synchronized boolean hasActiveShakes() {
		syncRevision();
		shakes.prune(nowSeconds());
		return shakes.active();
	}

	// 合并动作当前镜头轨道贡献
	private CameraSample addActionTrack(CameraContext context, CameraSample composite, boolean firstPerson) {
		ActionSnapshot action = context.getAction();
		if (action == null || !action.isActive()) {
			return composite;
		}
		ResourceLocation trackId = context.getTrackId() != null ? context.getTrackId() : action.getCameraTrack();
		double strength = bound == null ? action.getCameraStrength() : boundStrength;
		if (trackId == null || !Double.isFinite(strength) || strength <= 0.0D) {
			return composite;
		}
		CameraTrackDefinition definition;
		try {
			definition = CameraRegistry.getTrack(trackId);
		} catch (RuntimeException exception) {
			definition = null;
		}
		if (definition == null) {
			debug("Ignored unknown action camera track: " + trackId);
			return composite;
		}
		if (firstPerson && !definition.isFirstPerson()) {
			return composite;
		}
		double tick = mappedActionTick(context, definition);
		CameraSample sample = safeSample(definition, context, tick);
		if (sample == null) {
			return composite;
		}
		if (firstPerson) {
			sample = angularOnly(sample);
		}
		return composite.plus(sample.scale(strength));
	}

	// 合并本地一次性轨道贡献
	private CameraSample addOneShotTracks(CameraContext context, CameraSample composite, double nowSeconds,
			boolean firstPerson) {
		if (tracks.isEmpty()) {
			return composite;
		}
		Iterator<TrackInstance> iterator = tracks.iterator();
		while (iterator.hasNext()) {
			TrackInstance instance = iterator.next();
			CameraTrackDefinition definition;
			try {
				definition = CameraRegistry.getTrack(instance.trackId);
			} catch (RuntimeException exception) {
				definition = null;
			}
			if (definition == null) {
				debug("Removed missing one-shot camera track: " + instance.trackId);
				iterator.remove();
				continue;
			}
			double elapsed = Math.max(0.0D, nowSeconds - instance.startSeconds);
			double tick = elapsed * TPS;
			if (tick >= definition.getDuration()) {
				iterator.remove();
				continue;
			}
			if (firstPerson && !definition.isFirstPerson()) {
				continue;
			}
			CameraSample sample = safeSample(definition, context.withTrack(instance.trackId), tick);
			if (sample == null) {
				continue;
			}
			if (firstPerson) {
				sample = angularOnly(sample);
			}
			composite = composite.plus(sample.scale(instance.strength));
		}
		return composite;
	}

	// 合并全局震动采样并应用本地强度
	private CameraSample addShakes(CameraContext context, CameraSample composite, double nowSeconds,
			double shakeStrength, boolean firstPerson) {
		CameraSample sample;
		try {
			sample = shakes.sample(context, nowSeconds);
		} catch (RuntimeException exception) {
			return composite;
		}
		if (sample == null || !sample.finite()) {
			return composite;
		}
		double factor = Double.isFinite(shakeStrength) && shakeStrength > 0.0D ? shakeStrength : 0.0D;
		if (factor <= 0.0D) {
			return composite;
		}
		CameraSample scaled = sample.scale(factor);
		if (!scaled.finite()) {
			return composite;
		}
		if (firstPerson) {
			scaled = angularOnly(scaled);
		}
		if (!scaled.finite()) {
			return composite;
		}
		return composite.plus(scaled.clamp(context));
	}

	// 按优先级降序稳定执行修正器并合并其贡献
	private CameraSample applyModifiers(CameraContext context, CameraSample current) {
		CameraSample result = current;
		for (CameraModifier modifier : CameraRegistry.modifiers()) {
			try {
				CameraSample contribution = modifier.apply(context, result);
				if (contribution == null || !contribution.finite()) {
					continue;
				}
				CameraSample clamped = contribution.clamp(context);
				if (!clamped.finite()) {
					continue;
				}
				result = result.plus(clamped);
			} catch (RuntimeException exception) {
				debug("Ignored camera modifier failure: " + modifier.getId());
			}
		}
		return result;
	}

	// 按顺序将当前样本视角向焦点目标插值
	private CameraSample applyFocus(CameraContext context, CameraSample sample) {
		if (focuses.isEmpty() || context.getPosition() == null) {
			return sample;
		}
		if (!Double.isFinite(context.getYaw()) || !Double.isFinite(context.getPitch())) {
			return sample;
		}
		Vec3 origin = context.getPosition();
		double yaw = sample.getYaw();
		double pitch = sample.getPitch();
		for (FocusInstance focus : focuses) {
			Vec3 target = focus.target;
			double dx = target.x - origin.x;
			double dy = target.y - origin.y;
			double dz = target.z - origin.z;
			if (!Double.isFinite(dx) || !Double.isFinite(dy) || !Double.isFinite(dz)) {
				continue;
			}
			double horizontal = Math.sqrt(dx * dx + dz * dz);
			if (horizontal < EPSILON && Math.abs(dy) < EPSILON) {
				continue;
			}
			double targetYaw = Math.toDegrees(Math.atan2(-dx, dz));
			double targetPitch = -Math.toDegrees(Math.atan2(dy, Math.max(horizontal, EPSILON)));
			double yawOffset = Mth.wrapDegrees(targetYaw - context.getYaw());
			double pitchOffset = targetPitch - context.getPitch();
			double weight = clamp(focus.weight, 0.0D, 1.0D);
			yaw = yaw + (yawOffset - yaw) * weight;
			pitch = pitch + (pitchOffset - pitch) * weight;
		}
		if (yaw == sample.getYaw() && pitch == sample.getPitch()) {
			return sample;
		}
		return new CameraSample(sample.getPivot(), sample.getBoom(), sample.getFovOffset(), sample.getFovTarget(),
				sample.getFovWeight(), sample.getRoll(), yaw, pitch, sample.getDamping());
	}

	// 依次把样本视角偏移钳制到约束范围
	private CameraSample applyAngleLimits(CameraSample sample) {
		if (limits.isEmpty()) {
			return sample;
		}
		double yaw = sample.getYaw();
		double pitch = sample.getPitch();
		for (AngleInstance limit : limits) {
			yaw = Mth.clamp(yaw, limit.minYaw, limit.maxYaw);
			pitch = Mth.clamp(pitch, limit.minPitch, limit.maxPitch);
		}
		if (yaw == sample.getYaw() && pitch == sample.getPitch()) {
			return sample;
		}
		return new CameraSample(sample.getPivot(), sample.getBoom(), sample.getFovOffset(), sample.getFovTarget(),
				sample.getFovWeight(), sample.getRoll(), yaw, pitch, sample.getDamping());
	}

	// 按动作时长映射到轨道时间轴并限制在时长内
	private static double mappedActionTick(CameraContext context, CameraTrackDefinition definition) {
		double trackDuration = definition.getDuration();
		if (!Double.isFinite(trackDuration) || trackDuration <= 0.0D) {
			return 0.0D;
		}
		double actionTime = context.getActionTime();
		if (!Double.isFinite(actionTime)) {
			return 0.0D;
		}
		ActionSnapshot action = context.getAction();
		int actionDuration = action == null ? 0 : action.getDuration();
		if (actionDuration > 0) {
			double progress = clamp(actionTime / (double) actionDuration, 0.0D, 1.0D);
			return progress * trackDuration;
		}
		return clamp(actionTime, 0.0D, trackDuration);
	}

	// 安全采样轨道定义并忽略异常
	@Nullable
	private static CameraSample safeSample(CameraTrackDefinition definition, CameraContext context, double tick) {
		try {
			CameraSample sample = definition.sample(context, tick);
			return sample != null && sample.finite() ? sample : null;
		} catch (RuntimeException exception) {
			return null;
		}
	}

	// 第一人称震动仅保留角度微颤通道
	private static CameraSample angularOnly(CameraSample sample) {
		return new CameraSample(Vec3.ZERO, 0.0D, 0.0D, 0.0D, 0.0D, sample.getRoll(), sample.getYaw(),
				sample.getPitch(), sample.getDamping());
	}

	// 合并时忽略非有限或过时的轨道实例
	private void pruneTracks(double nowSeconds) {
		if (tracks.isEmpty()) {
			return;
		}
		Iterator<TrackInstance> iterator = tracks.iterator();
		while (iterator.hasNext()) {
			TrackInstance instance = iterator.next();
			CameraTrackDefinition definition;
			try {
				definition = CameraRegistry.getTrack(instance.trackId);
			} catch (RuntimeException exception) {
				definition = null;
			}
			if (definition == null) {
				iterator.remove();
				continue;
			}
			double elapsed = Math.max(0.0D, nowSeconds - instance.startSeconds);
			if (elapsed * TPS >= definition.getDuration()) {
				iterator.remove();
			}
		}
	}

	// 同步注册表版本并在重载后清空瞬态实例
	private void syncRevision() {
		long current = safeRevision();
		if (current != lastRevision) {
			lastRevision = current;
			last = CameraSample.NEUTRAL;
			updateBinding(null);
			tracks.clear();
			focuses.clear();
			limits.clear();
			shakes.clear();
		}
	}

	// 读取当前注册表版本号
	private static long safeRevision() {
		try {
			return CameraRegistry.revision();
		} catch (RuntimeException exception) {
			return 0L;
		}
	}

	// 查找指定令牌的一次性轨道实例
	@Nullable
	private TrackInstance findTrack(long token) {
		for (TrackInstance instance : tracks) {
			if (instance.token == token) {
				return instance;
			}
		}
		return null;
	}

	// 生成非零递增长整型令牌
	private long newToken() {
		tokenCounter++;
		if (tokenCounter == 0L) {
			tokenCounter = 1L;
		}
		return tokenCounter;
	}

	// 校验观察者存活且非旁观
	private static boolean observerAllowed(CameraContext context) {
		Player observer = context.getObserver();
		if (observer == null) {
			return true;
		}
		return !observer.isDeadOrDying() && !observer.isSpectator();
	}

	// 检查三维坐标各分量均有限
	private static boolean finiteVec(Vec3 value) {
		return Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
	}

	// 钳制浮点到指定闭区间
	private static double clamp(double value, double min, double max) {
		if (value < min) {
			return min;
		}
		if (value > max) {
			return max;
		}
		return value;
	}

	// 记录相机未知定义或失败调试信息
	private static void debug(String message) {
		try {
			MotionValue.LOGGER.debug(message);
		} catch (RuntimeException exception) {
			return;
		}
	}

	private static class TrackInstance {
		private final long token;
		private final ResourceLocation trackId;
		private final double strength;
		private final double startSeconds;

		// 保存一次性轨道令牌, 强度与入队秒
		private TrackInstance(long token, ResourceLocation trackId, double strength, double startSeconds) {
			this.token = token;
			this.trackId = trackId;
			this.strength = strength;
			this.startSeconds = startSeconds;
		}
	}

	private static class FocusInstance {
		private final long token;
		private final Vec3 target;
		private final double weight;

		// 保存焦点令牌, 世界目标点与权重
		private FocusInstance(long token, Vec3 target, double weight) {
			this.token = token;
			this.target = target;
			this.weight = weight;
		}
	}

	private static class AngleInstance {
		private final long token;
		private final double minYaw;
		private final double maxYaw;
		private final double minPitch;
		private final double maxPitch;

		// 保存角度约束令牌与偏移上下界
		private AngleInstance(long token, double minYaw, double maxYaw, double minPitch, double maxPitch) {
			this.token = token;
			this.minYaw = minYaw;
			this.maxYaw = maxYaw;
			this.minPitch = minPitch;
			this.maxPitch = maxPitch;
		}
	}
}