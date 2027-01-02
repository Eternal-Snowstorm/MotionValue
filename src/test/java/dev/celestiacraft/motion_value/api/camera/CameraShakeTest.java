package dev.celestiacraft.motion_value.api.camera;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.api.action.ActionSnapshot;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class CameraShakeTest {
	private static final double EPSILON = 1.0E-6D;
	private static int checks;

	// 运行全部震动定义与运行时回归
	public static void main(String[] args) {
		Vec3 vertical = CameraShakes.worldToLocal(new Vec3(0.0, 1.0, 0.0), 35.0, 90.0);
		check(vertical.distanceTo(new Vec3(0.0, 0.0, -1.0)) < 0.000001, "looking down projects world up behind camera");
		testParse();
		testValidate();
		testRuntimeBasics();
		testEnvelopeAndFrequency();
		testFirstPersonGating();
		testPolicyAndEviction();
		testStackCap();
		testAttenuationAndDirection();
		System.out.println("Camera shake checks passed: " + checks);
	}

	// 验证 JSON 解析与默认字段
	private static void testParse() {
		JsonObject json = minimalJson();
		json.addProperty("duration", 10.0D);
		json.addProperty("frequency", 20.0D);
		json.add("position", position(0.1D, 0.2D, 0.3D));
		json.addProperty("roll", 1.5D);
		JsonObject envelope = new JsonObject();
		envelope.addProperty("curve", "motion_value:linear");
		envelope.addProperty("start", 1.0D);
		envelope.addProperty("end", 9.0D);
		json.add("envelope", envelope);
		json.addProperty("max_distance", 16.0D);
		json.addProperty("attenuation_curve", "test:attenuation");
		json.addProperty("direction", "world");
		json.addProperty("max_single", 1.5D);
		json.addProperty("max_stack", 2.5D);
		json.addProperty("first_person", true);
		json.addProperty("policy", "refresh");
		CameraShakeDefinition definition = CameraShakeDefinition.parse(id("heavy"), json);
		check(id("heavy").equals(definition.getId()), "parsed id");
		check(definition.getDuration() == 10.0D, "parsed duration");
		check(definition.getPosition().equals(new Vec3(0.1D, 0.2D, 0.3D)), "parsed position");
		check(definition.getRoll() == 1.5D, "parsed roll");
		check(definition.getFrequency() == 20.0D, "parsed frequency");
		check(CameraShakeDefinition.LINEAR_CURVE.equals(definition.getEnvelopeCurve()), "parsed envelope curve");
		check(definition.getEnvelopeStart() == 1.0D && definition.getEnvelopeEnd() == 9.0D, "parsed envelope times");
		check(definition.getMaxDistance() == 16.0D, "parsed max distance");
		check(id("attenuation").equals(definition.getAttenuationCurve()), "parsed attenuation curve");
		check(definition.getDirection() == CameraShakeDefinition.Direction.WORLD, "parsed direction");
		check(definition.getMaxSingle() == 1.5D && definition.getMaxStack() == 2.5D, "parsed caps");
		check(definition.isFirstPerson(), "parsed first person");
		check(definition.getPolicy() == CameraShakeDefinition.Policy.REFRESH, "parsed policy");
		CameraShakeDefinition minimal = CameraShakeDefinition.parse(id("minimal"), minimalJson());
		check(minimal.getPosition().equals(Vec3.ZERO) && minimal.getRoll() == 0.0D, "minimal zero amplitudes");
		check(minimal.getEnvelopeCurve().equals(CameraShakeDefinition.LINEAR_CURVE), "minimal envelope curve");
		check(minimal.getEnvelopeStart() == 0.0D && minimal.getEnvelopeEnd() == 10.0D, "minimal envelope times");
		check(minimal.getMaxDistance() == 0.0D, "minimal no attenuation");
		check(minimal.getAttenuationCurve().equals(CameraShakeDefinition.LINEAR_CURVE), "minimal attenuation");
		check(minimal.getDirection() == CameraShakeDefinition.Direction.CAMERA, "minimal direction");
		check(minimal.getMaxSingle() == CameraShakeDefinition.DEFAULT_MAX_SINGLE, "minimal max single");
		check(minimal.getMaxStack() == CameraShakeDefinition.DEFAULT_MAX_STACK, "minimal max stack");
		check(!minimal.isFirstPerson(), "minimal first person disabled");
		check(minimal.getPolicy() == CameraShakeDefinition.Policy.REPLACE, "minimal policy");
		JsonObject seconds = minimalJson();
		seconds.addProperty("time_unit", "seconds");
		seconds.addProperty("duration", 0.5D);
		JsonObject secondsEnvelope = new JsonObject();
		secondsEnvelope.addProperty("start", 0.1D);
		secondsEnvelope.addProperty("end", 0.4D);
		seconds.add("envelope", secondsEnvelope);
		CameraShakeDefinition converted = CameraShakeDefinition.parse(id("seconds"), seconds);
		check(close(converted.getDuration(), 10.0D), "seconds duration to ticks");
		check(close(converted.getEnvelopeStart(), 2.0D), "seconds envelope start to ticks");
		check(close(converted.getEnvelopeEnd(), 8.0D), "seconds envelope end to ticks");
		JsonObject flat = minimalJson();
		flat.addProperty("duration", 0.5D);
		flat.addProperty("unit", "seconds");
		flat.addProperty("envelope_curve", "test:custom");
		flat.addProperty("envelope_start", 0.1D);
		flat.addProperty("envelope_end", 0.3D);
		CameraShakeDefinition flatDefinition = CameraShakeDefinition.parse(id("flat"), flat);
		check(close(flatDefinition.getDuration(), 10.0D), "unit alias duration");
		check(id("custom").equals(flatDefinition.getEnvelopeCurve()), "flat envelope curve");
		check(close(flatDefinition.getEnvelopeStart(), 2.0D), "flat envelope start");
		check(close(flatDefinition.getEnvelopeEnd(), 6.0D), "flat envelope end");
		testInvalidParse();
	}

	// 验证非法 JSON 均被拒绝
	private static void testInvalidParse() {
		JsonObject unknown = minimalJson();
		unknown.addProperty("extra", 1.0D);
		expect(IllegalArgumentException.class, () -> {
			CameraShakeDefinition.parse(id("bad"), unknown);
		});
		JsonObject missingDuration = minimalJson();
		missingDuration.remove("duration");
		expect(IllegalArgumentException.class, () -> {
			CameraShakeDefinition.parse(id("bad"), missingDuration);
		});
		JsonObject missingFrequency = minimalJson();
		missingFrequency.remove("frequency");
		expect(IllegalArgumentException.class, () -> {
			CameraShakeDefinition.parse(id("bad"), missingFrequency);
		});
		for (double duration : new double[] {-1.0D, 0.0D, Double.NaN, Double.POSITIVE_INFINITY}) {
			JsonObject badDuration = minimalJson();
			badDuration.addProperty("duration", duration);
			expect(IllegalArgumentException.class, () -> {
				CameraShakeDefinition.parse(id("bad"), badDuration);
			});
		}
		JsonObject stringDuration = minimalJson();
		stringDuration.addProperty("duration", "10");
		expect(IllegalArgumentException.class, () -> {
			CameraShakeDefinition.parse(id("bad"), stringDuration);
		});
		JsonObject shortPosition = minimalJson();
		JsonArray shortArray = new JsonArray();
		shortArray.add(0.1D);
		shortArray.add(0.2D);
		shortPosition.add("position", shortArray);
		expect(IllegalArgumentException.class, () -> {
			CameraShakeDefinition.parse(id("bad"), shortPosition);
		});
		JsonObject negativePosition = minimalJson();
		negativePosition.add("position", position(-0.1D, 0.0D, 0.0D));
		expect(IllegalArgumentException.class, () -> {
			CameraShakeDefinition.parse(id("bad"), negativePosition);
		});
		JsonObject stringPosition = minimalJson();
		stringPosition.addProperty("position", "x");
		expect(IllegalArgumentException.class, () -> {
			CameraShakeDefinition.parse(id("bad"), stringPosition);
		});
		JsonObject negativeRoll = minimalJson();
		negativeRoll.addProperty("roll", -1.0D);
		expect(IllegalArgumentException.class, () -> {
			CameraShakeDefinition.parse(id("bad"), negativeRoll);
		});
		for (double frequency : new double[] {-1.0D, 0.0D, Double.NaN}) {
			JsonObject badFrequency = minimalJson();
			badFrequency.addProperty("frequency", frequency);
			expect(IllegalArgumentException.class, () -> {
				CameraShakeDefinition.parse(id("bad"), badFrequency);
			});
		}
		JsonObject badEnvelopeType = minimalJson();
		badEnvelopeType.addProperty("envelope", 3.0D);
		expect(IllegalArgumentException.class, () -> {
			CameraShakeDefinition.parse(id("bad"), badEnvelopeType);
		});
		JsonObject badEnvelopeField = minimalJson();
		JsonObject envelopeField = new JsonObject();
		envelopeField.addProperty("extra", 1.0D);
		badEnvelopeField.add("envelope", envelopeField);
		expect(IllegalArgumentException.class, () -> {
			CameraShakeDefinition.parse(id("bad"), badEnvelopeField);
		});
		JsonObject badEnvelopeStart = minimalJson();
		badEnvelopeStart.addProperty("envelope_start", -1.0D);
		expect(IllegalArgumentException.class, () -> {
			CameraShakeDefinition.parse(id("bad"), badEnvelopeStart);
		});
		JsonObject badEnvelopeEnd = minimalJson();
		badEnvelopeEnd.addProperty("envelope_start", 5.0D);
		badEnvelopeEnd.addProperty("envelope_end", 5.0D);
		expect(IllegalArgumentException.class, () -> {
			CameraShakeDefinition.parse(id("bad"), badEnvelopeEnd);
		});
		JsonObject envelopePastDuration = minimalJson();
		envelopePastDuration.addProperty("envelope_end", 11.0D);
		expect(IllegalArgumentException.class, () -> {
			CameraShakeDefinition.parse(id("bad"), envelopePastDuration);
		});
		JsonObject negativeDistance = minimalJson();
		negativeDistance.addProperty("max_distance", -1.0D);
		expect(IllegalArgumentException.class, () -> {
			CameraShakeDefinition.parse(id("bad"), negativeDistance);
		});
		JsonObject zeroSingle = minimalJson();
		zeroSingle.addProperty("max_single", 0.0D);
		expect(IllegalArgumentException.class, () -> {
			CameraShakeDefinition.parse(id("bad"), zeroSingle);
		});
		JsonObject zeroStack = minimalJson();
		zeroStack.addProperty("max_stack", 0.0D);
		expect(IllegalArgumentException.class, () -> {
			CameraShakeDefinition.parse(id("bad"), zeroStack);
		});
		JsonObject badDirection = minimalJson();
		badDirection.addProperty("direction", "diagonal");
		expect(IllegalArgumentException.class, () -> {
			CameraShakeDefinition.parse(id("bad"), badDirection);
		});
		JsonObject badPolicy = minimalJson();
		badPolicy.addProperty("policy", "keep");
		expect(IllegalArgumentException.class, () -> {
			CameraShakeDefinition.parse(id("bad"), badPolicy);
		});
		JsonObject badFirstPerson = minimalJson();
		badFirstPerson.addProperty("first_person", "yes");
		expect(IllegalArgumentException.class, () -> {
			CameraShakeDefinition.parse(id("bad"), badFirstPerson);
		});
		JsonObject badUnit = minimalJson();
		badUnit.addProperty("time_unit", "minutes");
		expect(IllegalArgumentException.class, () -> {
			CameraShakeDefinition.parse(id("bad"), badUnit);
		});
		expect(NullPointerException.class, () -> {
			CameraShakeDefinition.parse(null, minimalJson());
		});
		expect(NullPointerException.class, () -> {
			CameraShakeDefinition.parse(id("bad"), null);
		});
	}

	// 验证实例字段校验
	private static void testValidate() {
		CameraShakeDefinition valid = new CameraShakeDefinition(id("valid"), 10.0D, Vec3.ZERO, 1.0D, 10.0D);
		valid.validate();
		check(true, "valid definition validates");
		CameraShakeDefinition zero = new CameraShakeDefinition(id("zero"), 10.0D, Vec3.ZERO, 0.0D, 10.0D);
		zero.validate();
		check(true, "zero amplitude validates");
		expect(IllegalArgumentException.class, () -> {
			new CameraShakeDefinition(null, 10.0D, Vec3.ZERO, 1.0D, 10.0D).validate();
		});
		for (double duration : new double[] {0.0D, -1.0D, Double.NaN, Double.POSITIVE_INFINITY}) {
			expect(IllegalArgumentException.class, () -> {
				new CameraShakeDefinition(id("bad"), duration, Vec3.ZERO, 1.0D, 10.0D).validate();
			});
		}
		expect(IllegalArgumentException.class, () -> {
			new CameraShakeDefinition(id("bad"), 10.0D, null, 1.0D, 10.0D).validate();
		});
		expect(IllegalArgumentException.class, () -> {
			new CameraShakeDefinition(id("bad"), 10.0D, new Vec3(Double.NaN, 0.0D, 0.0D), 1.0D, 10.0D).validate();
		});
		expect(IllegalArgumentException.class, () -> {
			new CameraShakeDefinition(id("bad"), 10.0D, new Vec3(0.0D, -1.0D, 0.0D), 1.0D, 10.0D).validate();
		});
		expect(IllegalArgumentException.class, () -> {
			new CameraShakeDefinition(id("bad"), 10.0D, Vec3.ZERO, -0.1D, 10.0D).validate();
		});
		expect(IllegalArgumentException.class, () -> {
			new CameraShakeDefinition(id("bad"), 10.0D, Vec3.ZERO, Double.NaN, 10.0D).validate();
		});
		for (double frequency : new double[] {0.0D, -1.0D, Double.NaN}) {
			expect(IllegalArgumentException.class, () -> {
				new CameraShakeDefinition(id("bad"), 10.0D, Vec3.ZERO, 1.0D, frequency).validate();
			});
		}
		expect(IllegalArgumentException.class, () -> {
			full(id("bad"), 10.0D, null, 0.0D, 10.0D, CameraShakeDefinition.LINEAR_CURVE,
					CameraShakeDefinition.Direction.CAMERA, CameraShakeDefinition.Policy.REPLACE).validate();
		});
		expect(IllegalArgumentException.class, () -> {
			full(id("bad"), 10.0D, CameraShakeDefinition.LINEAR_CURVE, -1.0D, 10.0D,
					CameraShakeDefinition.LINEAR_CURVE, CameraShakeDefinition.Direction.CAMERA,
					CameraShakeDefinition.Policy.REPLACE).validate();
		});
		expect(IllegalArgumentException.class, () -> {
			full(id("bad"), 10.0D, CameraShakeDefinition.LINEAR_CURVE, 5.0D, 5.0D,
					CameraShakeDefinition.LINEAR_CURVE, CameraShakeDefinition.Direction.CAMERA,
					CameraShakeDefinition.Policy.REPLACE).validate();
		});
		expect(IllegalArgumentException.class, () -> {
			full(id("bad"), 10.0D, CameraShakeDefinition.LINEAR_CURVE, 0.0D, 11.0D,
					CameraShakeDefinition.LINEAR_CURVE, CameraShakeDefinition.Direction.CAMERA,
					CameraShakeDefinition.Policy.REPLACE).validate();
		});
		expect(IllegalArgumentException.class, () -> {
			new CameraShakeDefinition(id("bad"), 10.0D, Vec3.ZERO, 1.0D, 10.0D, CameraShakeDefinition.LINEAR_CURVE,
					0.0D, 10.0D, -1.0D, CameraShakeDefinition.LINEAR_CURVE, CameraShakeDefinition.Direction.CAMERA,
					1.0D, 2.0D, false, CameraShakeDefinition.Policy.REPLACE).validate();
		});
		expect(IllegalArgumentException.class, () -> {
			new CameraShakeDefinition(id("bad"), 10.0D, Vec3.ZERO, 1.0D, 10.0D, CameraShakeDefinition.LINEAR_CURVE,
					0.0D, 10.0D, 0.0D, null, CameraShakeDefinition.Direction.CAMERA,
					1.0D, 2.0D, false, CameraShakeDefinition.Policy.REPLACE).validate();
		});
		expect(IllegalArgumentException.class, () -> {
			new CameraShakeDefinition(id("bad"), 10.0D, Vec3.ZERO, 1.0D, 10.0D, CameraShakeDefinition.LINEAR_CURVE,
					0.0D, 10.0D, 0.0D, CameraShakeDefinition.LINEAR_CURVE, null,
					1.0D, 2.0D, false, CameraShakeDefinition.Policy.REPLACE).validate();
		});
		expect(IllegalArgumentException.class, () -> {
			new CameraShakeDefinition(id("bad"), 10.0D, Vec3.ZERO, 1.0D, 10.0D, CameraShakeDefinition.LINEAR_CURVE,
					0.0D, 10.0D, 0.0D, CameraShakeDefinition.LINEAR_CURVE, CameraShakeDefinition.Direction.CAMERA,
					0.0D, 2.0D, false, CameraShakeDefinition.Policy.REPLACE).validate();
		});
		expect(IllegalArgumentException.class, () -> {
			new CameraShakeDefinition(id("bad"), 10.0D, Vec3.ZERO, 1.0D, 10.0D, CameraShakeDefinition.LINEAR_CURVE,
					0.0D, 10.0D, 0.0D, CameraShakeDefinition.LINEAR_CURVE, CameraShakeDefinition.Direction.CAMERA,
					1.0D, 0.0D, false, CameraShakeDefinition.Policy.REPLACE).validate();
		});
		expect(IllegalArgumentException.class, () -> {
			new CameraShakeDefinition(id("bad"), 10.0D, Vec3.ZERO, 1.0D, 10.0D, CameraShakeDefinition.LINEAR_CURVE,
					0.0D, 10.0D, 0.0D, CameraShakeDefinition.LINEAR_CURVE, CameraShakeDefinition.Direction.CAMERA,
					1.0D, 2.0D, false, null).validate();
		});
	}

	// 验证触发采样与忽略非法输入
	private static void testRuntimeBasics() {
		CameraShakeDefinition roll = new CameraShakeDefinition(id("roll"), 20.0D, Vec3.ZERO, 1.0D, 2.0D);
		CameraShakes shakes = new CameraShakes();
		CameraContext context = CameraContext.empty();
		check(!shakes.active(), "shakes start inactive");
		check(neutral(shakes.sample(context, 0.0D)), "empty shakes neutral");
		ResourceLocation source = sourceWithRoll(roll);
		shakes.trigger(source, roll, null, 1.0D, 0.0D);
		check(shakes.active() && shakes.activeCount() == 1, "trigger adds instance");
		CameraSample sample = shakes.sample(context, 0.0D);
		check(sample.finite(), "basic sample finite");
		check(close(sample.getRoll(), rollWave(source, roll)), "basic roll matches wave");
		shakes.trigger(null, roll, null, 1.0D, 0.0D);
		shakes.trigger(id("other"), null, null, 1.0D, 0.0D);
		shakes.trigger(id("other"), roll, null, 0.0D, 0.0D);
		shakes.trigger(id("other"), roll, null, -1.0D, 0.0D);
		shakes.trigger(id("other"), roll, null, Double.NaN, 0.0D);
		shakes.trigger(id("other"), roll, new Vec3(Double.NaN, 0.0D, 0.0D), 1.0D, 0.0D);
		shakes.trigger(id("other"), roll, null, 1.0D, Double.NaN);
		check(shakes.activeCount() == 1, "invalid triggers ignored");
		check(neutral(shakes.sample(context, Double.NaN)), "non-finite sample neutral");
		check(neutral(shakes.sample(null, 0.0D)), "null context sample neutral");
		shakes.clear();
		check(!shakes.active() && shakes.activeCount() == 0, "clear removes instances");
		check(neutral(shakes.sample(context, 0.0D)), "cleared sample neutral");
	}

	// 验证包络衰减与频率相位
	private static void testEnvelopeAndFrequency() {
		CameraShakeDefinition decay = new CameraShakeDefinition(id("decay"), 20.0D, Vec3.ZERO, 1.0D, 2.0D);
		CameraContext context = CameraContext.empty();
		ResourceLocation source = sourceWithRoll(decay);
		double base = rollWave(source, decay);
		CameraShakes shakes = new CameraShakes();
		shakes.trigger(source, decay, null, 1.0D, 0.0D);
		check(close(shakes.sample(context, 0.0D).getRoll(), base), "envelope full at start");
		check(close(shakes.sample(context, 0.25D).getRoll(), -base * 0.75D), "phase flip and decay at quarter");
		check(close(shakes.sample(context, 0.5D).getRoll(), base * 0.5D), "envelope half at midpoint");
		check(neutral(shakes.sample(context, 1.0D)), "sample expires at duration");
		check(!shakes.active(), "expired instance pruned");
		CameraShakeDefinition windowed = full(id("window"), 20.0D, CameraShakeDefinition.LINEAR_CURVE, 5.0D, 15.0D,
				CameraShakeDefinition.LINEAR_CURVE, CameraShakeDefinition.Direction.CAMERA,
				CameraShakeDefinition.Policy.REPLACE);
		ResourceLocation windowSource = sourceWithRoll(windowed);
		double windowBase = rollWave(windowSource, windowed);
		CameraShakes windowShakes = new CameraShakes();
		windowShakes.trigger(windowSource, windowed, null, 1.0D, 0.0D);
		check(neutral(windowShakes.sample(context, 0.2D)), "before envelope neutral");
		check(close(windowShakes.sample(context, 0.25D).getRoll(), -windowBase), "envelope start full");
		check(close(windowShakes.sample(context, 0.5D).getRoll(), windowBase * 0.5D), "window midpoint decay");
		check(neutral(windowShakes.sample(context, 0.75D)), "envelope end neutral");
		check(windowShakes.active(), "instance alive until duration");
		check(neutral(windowShakes.sample(context, 1.0D)) && !windowShakes.active(), "window expires at duration");
		CameraShakeDefinition fallback = full(id("window_fallback"), 20.0D, id("missing_curve"), 5.0D, 15.0D,
				CameraShakeDefinition.LINEAR_CURVE, CameraShakeDefinition.Direction.CAMERA,
				CameraShakeDefinition.Policy.REPLACE);
		ResourceLocation fallbackSource = sourceWithRoll(fallback);
		CameraShakes fallbackShakes = new CameraShakes();
		fallbackShakes.trigger(fallbackSource, fallback, null, 1.0D, 0.0D);
		check(close(fallbackShakes.sample(context, 0.5D).getRoll(), rollWave(fallbackSource, fallback) * 0.5D),
				"unknown curve falls back to linear");
	}

	// 验证第一人称与模式门控
	private static void testFirstPersonGating() {
		CameraShakeDefinition normal = new CameraShakeDefinition(id("normal"), 20.0D, new Vec3(0.4D, 0.3D, 0.2D), 1.0D, 2.0D);
		CameraShakeDefinition firstPersonDefinition = new CameraShakeDefinition(id("first_enabled"), 20.0D,
				new Vec3(0.4D, 0.3D, 0.2D), 1.0D, 2.0D, CameraShakeDefinition.LINEAR_CURVE, 0.0D, 20.0D, 0.0D,
				CameraShakeDefinition.LINEAR_CURVE, CameraShakeDefinition.Direction.CAMERA, 1.0D, 2.0D, true,
				CameraShakeDefinition.Policy.REPLACE);
		CameraContext back = context(CameraContext.Mode.BACK, Vec3.ZERO, 0.0D);
		CameraContext first = context(CameraContext.Mode.FIRST_PERSON, Vec3.ZERO, 0.0D);
		CameraContext front = context(CameraContext.Mode.FRONT, Vec3.ZERO, 0.0D);
		CameraShakes normalShakes = new CameraShakes();
		normalShakes.trigger(id("normal"), normal, null, 1.0D, 0.0D);
		CameraSample backSample = normalShakes.sample(back, 0.0D);
		check(backSample.finite() && backSample.getPivot().lengthSqr() > 0.0D, "back shake uses pivot");
		check(neutral(normalShakes.sample(first, 0.0D)), "first person disabled by default");
		check(neutral(normalShakes.sample(front, 0.0D)), "front view disabled");
		CameraShakes firstShakes = new CameraShakes();
		firstShakes.trigger(id("first"), firstPersonDefinition, null, 1.0D, 0.0D);
		CameraSample firstSample = firstShakes.sample(first, 0.0D);
		check(firstSample.getPivot().equals(Vec3.ZERO), "first person suppresses pivot");
		check(firstSample.getYaw() == 0.0D && firstSample.getPitch() == 0.0D, "first person only roll");
		boolean anyRoll = false;
		for (int index = 0; index < 20; index++) {
			if (Math.abs(firstShakes.sample(first, index * 0.05D).getRoll()) > EPSILON) {
				anyRoll = true;
			}
		}
		check(anyRoll, "first person roll micro tremor present");
		check(neutral(firstShakes.sample(front, 0.0D)), "first person flag not applied to front");
		CameraSample firstBack = firstShakes.sample(back, 0.0D);
		check(firstBack.getPivot().lengthSqr() > 0.0D, "third person still gets pivot");
	}

	// 验证重复触发策略与实例上限
	private static void testPolicyAndEviction() {
		CameraShakeDefinition replace = new CameraShakeDefinition(id("replace"), 20.0D, Vec3.ZERO, 1.0D, 2.0D);
		CameraShakeDefinition refresh = new CameraShakeDefinition(id("refresh"), 20.0D, Vec3.ZERO, 1.0D, 2.0D,
				CameraShakeDefinition.LINEAR_CURVE, 0.0D, 20.0D, 0.0D, CameraShakeDefinition.LINEAR_CURVE,
				CameraShakeDefinition.Direction.CAMERA, 2.0D, 4.0D, false, CameraShakeDefinition.Policy.REFRESH);
		ResourceLocation replaceSource = sourceWithRoll(replace);
		CameraShakes replaceShakes = new CameraShakes();
		replaceShakes.trigger(replaceSource, replace, null, 1.0D, 0.0D);
		replaceShakes.trigger(replaceSource, replace, null, 0.3D, 0.5D);
		check(replaceShakes.activeCount() == 1, "replace keeps one instance");
		check(close(replaceShakes.sample(CameraContext.empty(), 0.5D).getRoll(), rollWave(replaceSource, replace) * 0.3D),
				"replace takes new strength and start time");
		ResourceLocation refreshSource = sourceWithRoll(refresh);
		CameraShakes refreshShakes = new CameraShakes();
		refreshShakes.trigger(refreshSource, refresh, null, 1.0D, 0.0D);
		refreshShakes.trigger(refreshSource, refresh, null, 0.3D, 0.5D);
		check(refreshShakes.activeCount() == 1, "refresh keeps one instance");
		check(close(refreshShakes.sample(CameraContext.empty(), 0.5D).getRoll(), rollWave(refreshSource, refresh)),
				"refresh keeps max strength and resets start time");
		replaceShakes.trigger(id("other_source"), replace, null, 0.3D, 0.5D);
		check(replaceShakes.activeCount() == 2, "different sources coexist");
		CameraShakes evict = new CameraShakes();
		for (int index = 0; index < CameraShakes.MAX_INSTANCES + 1; index++) {
			evict.trigger(id("evict_" + index), replace, null, 1.0D, 0.0D);
		}
		check(evict.activeCount() == CameraShakes.MAX_INSTANCES, "instance cap evicts oldest");
		check(evict.active(), "capped shakes still active");
	}

	// 验证单次与叠加强度上限
	private static void testStackCap() {
		CameraShakeDefinition stack = new CameraShakeDefinition(id("stack"), 20.0D, Vec3.ZERO, 1.0D, 2.0D,
				CameraShakeDefinition.LINEAR_CURVE, 0.0D, 20.0D, 0.0D, CameraShakeDefinition.LINEAR_CURVE,
				CameraShakeDefinition.Direction.CAMERA, 1.0D, 1.5D, false, CameraShakeDefinition.Policy.REPLACE);
		List<ResourceLocation> sources = sourcesWithRoll(stack, 2);
		ResourceLocation first = sources.get(0);
		ResourceLocation second = sources.get(1);
		CameraShakes singleFirst = new CameraShakes();
		singleFirst.trigger(first, stack, null, 1.0D, 0.0D);
		double firstRoll = singleFirst.sample(CameraContext.empty(), 0.0D).getRoll();
		CameraShakes singleSecond = new CameraShakes();
		singleSecond.trigger(second, stack, null, 1.0D, 0.0D);
		double secondRoll = singleSecond.sample(CameraContext.empty(), 0.0D).getRoll();
		CameraShakes combined = new CameraShakes();
		combined.trigger(first, stack, null, 1.0D, 0.0D);
		combined.trigger(second, stack, null, 1.0D, 0.0D);
		double combinedRoll = combined.sample(CameraContext.empty(), 0.0D).getRoll();
		check(close(combinedRoll, (firstRoll + secondRoll) * 0.75D), "stack cap scales combined amplitude");
		CameraShakeDefinition singleCap = new CameraShakeDefinition(id("single_cap"), 20.0D, Vec3.ZERO, 1.0D, 2.0D,
				CameraShakeDefinition.LINEAR_CURVE, 0.0D, 20.0D, 0.0D, CameraShakeDefinition.LINEAR_CURVE,
				CameraShakeDefinition.Direction.CAMERA, 0.5D, 1.0D, false, CameraShakeDefinition.Policy.REPLACE);
		ResourceLocation capSource = sourceWithRoll(singleCap);
		CameraShakes capShakes = new CameraShakes();
		capShakes.trigger(capSource, singleCap, null, 2.0D, 0.0D);
		check(close(capShakes.sample(CameraContext.empty(), 0.0D).getRoll(), rollWave(capSource, singleCap) * 0.5D),
				"single amplitude cap applies");
	}

	// 验证距离衰减与方向语义
	private static void testAttenuationAndDirection() {
		CameraShakeDefinition attenuation = new CameraShakeDefinition(id("attenuation"), 20.0D, new Vec3(0.4D, 0.0D, 0.0D),
				0.0D, 2.0D, CameraShakeDefinition.LINEAR_CURVE, 0.0D, 20.0D, 16.0D, CameraShakeDefinition.LINEAR_CURVE,
				CameraShakeDefinition.Direction.CAMERA, 1.0D, 2.0D, false, CameraShakeDefinition.Policy.REPLACE);
		ResourceLocation source = sourceWithXWave(attenuation);
		double baseX = 0.4D * waveX(source, attenuation);
		CameraShakes shakes = new CameraShakes();
		shakes.trigger(source, attenuation, Vec3.ZERO, 1.0D, 0.0D);
		check(close(shakes.sample(context(CameraContext.Mode.BACK, Vec3.ZERO, 0.0D), 0.0D).getPivot().x, baseX),
				"attenuation full at origin");
		check(close(shakes.sample(context(CameraContext.Mode.BACK, new Vec3(2.0D, 0.0D, 0.0D), 0.0D), 0.0D).getPivot().x,
				baseX * 0.875D), "attenuation linear near");
		check(close(shakes.sample(context(CameraContext.Mode.BACK, new Vec3(8.0D, 0.0D, 0.0D), 0.0D), 0.0D).getPivot().x,
				baseX * 0.5D), "attenuation linear half");
		check(neutral(shakes.sample(context(CameraContext.Mode.BACK, new Vec3(16.0D, 0.0D, 0.0D), 0.0D), 0.0D)),
				"attenuation zero at radius");
		check(neutral(shakes.sample(context(CameraContext.Mode.BACK, new Vec3(20.0D, 0.0D, 0.0D), 0.0D), 0.0D)),
				"attenuation zero beyond radius");
		CameraShakes noOrigin = new CameraShakes();
		noOrigin.trigger(source, attenuation, null, 1.0D, 0.0D);
		check(close(noOrigin.sample(context(CameraContext.Mode.BACK, new Vec3(8.0D, 0.0D, 0.0D), 0.0D), 0.0D)
				.getPivot().x, baseX), "missing origin skips attenuation");
		CameraShakeDefinition camera = new CameraShakeDefinition(id("direction"), 20.0D, new Vec3(0.4D, 0.0D, 0.0D),
				0.0D, 2.0D, CameraShakeDefinition.LINEAR_CURVE, 0.0D, 20.0D, 0.0D, CameraShakeDefinition.LINEAR_CURVE,
				CameraShakeDefinition.Direction.CAMERA, 1.0D, 2.0D, false, CameraShakeDefinition.Policy.REPLACE);
		CameraShakeDefinition world = new CameraShakeDefinition(id("direction"), 20.0D, new Vec3(0.4D, 0.0D, 0.0D),
				0.0D, 2.0D, CameraShakeDefinition.LINEAR_CURVE, 0.0D, 20.0D, 0.0D, CameraShakeDefinition.LINEAR_CURVE,
				CameraShakeDefinition.Direction.WORLD, 1.0D, 2.0D, false, CameraShakeDefinition.Policy.REPLACE);
		ResourceLocation dirSource = sourceWithXWave(camera);
		double dirX = 0.4D * waveX(dirSource, camera);
		CameraShakes cameraShakes = new CameraShakes();
		cameraShakes.trigger(dirSource, camera, null, 1.0D, 0.0D);
		CameraSample cameraSample = cameraShakes.sample(context(CameraContext.Mode.BACK, Vec3.ZERO, 0.0D), 0.0D);
		check(close(cameraSample.getPivot().x, dirX) && Math.abs(cameraSample.getPivot().z) < EPSILON,
				"camera relative axis");
		CameraShakes worldShakes = new CameraShakes();
		worldShakes.trigger(dirSource, world, null, 1.0D, 0.0D);
		CameraSample worldZero = worldShakes.sample(context(CameraContext.Mode.BACK, Vec3.ZERO, 0.0D), 0.0D);
		check(close(worldZero.getPivot().x, -dirX) && Math.abs(worldZero.getPivot().z) < EPSILON,
				"world axis at yaw zero");
		CameraSample worldNinety = worldShakes.sample(context(CameraContext.Mode.BACK, Vec3.ZERO, 90.0D), 0.0D);
		check(Math.abs(worldNinety.getPivot().x) < EPSILON && close(worldNinety.getPivot().z, -dirX),
				"world axis at yaw ninety");
	}

	// 构造最小合法震动 JSON
	private static JsonObject minimalJson() {
		JsonObject json = new JsonObject();
		json.addProperty("duration", 10.0D);
		json.addProperty("frequency", 20.0D);
		return json;
	}

	// 构造三维振幅数组
	private static JsonArray position(double x, double y, double z) {
		JsonArray array = new JsonArray();
		array.add(x);
		array.add(y);
		array.add(z);
		return array;
	}

	// 构造仅含滚动振幅的完整定义
	private static CameraShakeDefinition full(ResourceLocation id, double duration, ResourceLocation envelopeCurve,
			double envelopeStart, double envelopeEnd, ResourceLocation attenuationCurve,
			CameraShakeDefinition.Direction direction, CameraShakeDefinition.Policy policy) {
		return new CameraShakeDefinition(id, duration, Vec3.ZERO, 1.0D, 2.0D, envelopeCurve, envelopeStart,
				envelopeEnd, 0.0D, attenuationCurve, direction, 1.0D, 2.0D, false, policy);
	}

	// 构造指定模式与位置的镜头上下文
	private static CameraContext context(CameraContext.Mode mode, Vec3 position, double yaw) {
		return new CameraContext(null, 0.0D, ActionSnapshot.NONE, 0.0D, null,
				false, false, false, 0, 0.0D, mode, position, yaw, 70.0D, Set.of(), Set.of());
	}

	// 生成测试资源位置
	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("test", path);
	}

	// 选取滚动波非零的来源
	private static ResourceLocation sourceWithRoll(CameraShakeDefinition definition) {
		return sourcesForWave(definition, "shaker_", true, 1).get(0);
	}

	// 选取 X 波非零的来源
	private static ResourceLocation sourceWithXWave(CameraShakeDefinition definition) {
		return sourcesForWave(definition, "shaker_", false, 1).get(0);
	}

	// 选取多个滚动波非零的来源
	private static List<ResourceLocation> sourcesWithRoll(CameraShakeDefinition definition, int count) {
		return sourcesForWave(definition, "stack_source_", true, count);
	}

	// 按所需波分量筛选来源列表
	private static List<ResourceLocation> sourcesForWave(CameraShakeDefinition definition, String prefix, boolean roll,
			int count) {
		List<ResourceLocation> result = new ArrayList<>();
		for (int index = 0; index < 256 && result.size() < count; index++) {
			ResourceLocation source = id(prefix + index);
			double wave = roll ? rollWave(source, definition) : waveX(source, definition);
			if (Math.abs(wave) > 0.2D) {
				result.add(source);
			}
		}
		if (result.size() < count) {
			throw new AssertionError("No suitable shake source");
		}
		return result;
	}

	// 复算实现使用的确定性相位偏移
	private static double phaseOffset(ResourceLocation source, CameraShakeDefinition definition) {
		int hash = 31 * source.hashCode() + definition.getId().hashCode();
		return ((hash & 0x7FFFFFFF) % 360) * (Math.PI / 180.0D);
	}

	// 计算滚动通道的单位波值
	private static double rollWave(ResourceLocation source, CameraShakeDefinition definition) {
		return Math.sin(phaseOffset(source, definition) + Math.PI * 1.5D);
	}

	// 计算 X 通道的单位波值
	private static double waveX(ResourceLocation source, CameraShakeDefinition definition) {
		return Math.sin(phaseOffset(source, definition));
	}

	// 判断样本是否完全中性
	private static boolean neutral(CameraSample sample) {
		return sample != null && sample.getPivot().equals(Vec3.ZERO) && sample.getBoom() == 0.0D
				&& sample.getFovOffset() == 0.0D && sample.getFovWeight() == 0.0D && sample.getRoll() == 0.0D
				&& sample.getYaw() == 0.0D && sample.getPitch() == 0.0D && sample.getDamping() == 1.0D;
	}

	// 比较浮点结果是否容差内相等
	private static boolean close(double left, double right) {
		return Math.abs(left - right) <= EPSILON;
	}

	// 断言代码块抛出指定运行时异常
	private static void expect(Class<? extends RuntimeException> type, Runnable test) {
		try {
			test.run();
		} catch (RuntimeException exception) {
			check(type.isInstance(exception), type.getName());
			return;
		}
		throw new AssertionError("Expected " + type.getName());
	}

	// 断言布尔条件并累计检查数
	private static void check(boolean value, String description) {
		if (!value) {
			throw new AssertionError(description);
		}
		checks++;
	}
}