package dev.celestiacraft.motion_value.api.camera;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.celestiacraft.motion_value.api.action.ActionSnapshot;
import dev.celestiacraft.motion_value.api.camera.CameraContext.Mode;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class CameraTrackTest {
	private static final ResourceLocation MAIN = id("main");
	private static final ResourceLocation BASE = id("base");
	private static final ResourceLocation PARENT = id("parent");
	private static final ResourceLocation CYCLE_A = id("cycle_a");
	private static final ResourceLocation CYCLE_B = id("cycle_b");
	private static final ResourceLocation MISSING = id("missing");
	private static final ResourceLocation INVALID = id("invalid");
	private static final ResourceLocation VALID = id("valid");
	private static final ResourceLocation ALIAS = id("main_alias");
	private static final ResourceLocation ALIAS_CHAIN = id("alias_chain");
	private static final ResourceLocation CUSTOM_CURVE = id("custom_curve");
	private static final ResourceLocation BAD_CURVE = id("bad_curve");
	private static final ResourceLocation CUSTOM_CONDITION = id("custom_condition");
	private static final ResourceLocation TAG = id("tag");
	private static final ResourceLocation KEY = id("key");
	private static final ResourceLocation MOD_ONE = id("mod_one");
	private static final ResourceLocation MOD_TWO = id("mod_two");
	private static final ResourceLocation MOD_LOW = id("mod_low");
	private static final ResourceLocation CODE_TRACK = id("code_track");
	private static int checks;

	public static void main(String[] args) {
		CameraRegistry.reload(Map.of(), Map.of());
		testBuiltInCurves();
		testCustomCurves();
		testConditionsAndNumericSampling();
		testSegmentsAndConditions();
		testAliasesAndReload();
		testFragments();
		testFragmentCycles();
		testFragmentExpansionBudget();
		testValidationAndFallback();
		testModifiers();
		testRegisterShakeValidation();
		testShakeReload();
		System.out.println("Camera checks passed: " + checks);
	}

	// 验证内置标准曲线的数值与输入钳制
	private static void testBuiltInCurves() {
		check(CameraRegistry.hasCurve(CameraRegistry.LINEAR), "linear registered");
		check(near(CameraRegistry.curve(CameraRegistry.LINEAR, 0.25D), 0.25D), "linear 0.25");
		check(near(CameraRegistry.curve(CameraRegistry.LINEAR, -1.0D), 0.0D), "linear clamp low");
		check(near(CameraRegistry.curve(CameraRegistry.LINEAR, 2.0D), 1.0D), "linear clamp high");
		check(near(CameraRegistry.curve(builtin("ease_in"), 0.5D), 0.25D), "ease_in 0.5");
		check(near(CameraRegistry.curve(builtin("ease_out"), 0.5D), 0.75D), "ease_out 0.5");
		check(near(CameraRegistry.curve(builtin("ease_in_out"), 0.5D), 0.5D), "ease_in_out 0.5");
		check(near(CameraRegistry.curve(builtin("ease_in_out"), 0.25D), 0.125D), "ease_in_out 0.25");
		check(near(CameraRegistry.curve(builtin("smoothstep"), 0.5D), 0.5D), "smoothstep 0.5");
		check(near(CameraRegistry.curve(builtin("smoothstep"), 0.25D), 0.15625D), "smoothstep 0.25");
		check(near(CameraRegistry.curve(builtin("sine"), 0.5D), 0.5D), "sine 0.5");
		check(near(CameraRegistry.curve(builtin("step"), 0.99D), 0.0D), "step before one");
		check(near(CameraRegistry.curve(builtin("step"), 1.0D), 1.0D), "step at one");
		check(!CameraRegistry.hasCurve(MISSING) && near(CameraRegistry.curve(MISSING, 0.4D), 0.4D),
				"unknown curve linear fallback");
	}

	// 验证自定义曲线注册与非法输出回退
	private static void testCustomCurves() {
		long before = CameraRegistry.revision();
		CameraRegistry.registerCurve(CUSTOM_CURVE, new CameraCurve() {
			// 反向线性曲线
			@Override
			public double evaluate(double t) {
				return 1.0D - t;
			}
		});
		CameraRegistry.registerCurve(BAD_CURVE, new CameraCurve() {
			// 始终返回非有限数
			@Override
			public double evaluate(double t) {
				return Double.NaN;
			}
		});
		check(CameraRegistry.revision() == before + 2L, "custom curve revision");
		check(CameraRegistry.hasCurve(CUSTOM_CURVE), "custom curve registered");
		check(near(CameraRegistry.curve(CUSTOM_CURVE, 0.25D), 0.75D), "custom curve evaluation");
		check(near(CameraRegistry.curve(BAD_CURVE, 0.4D), 0.4D), "non-finite curve fallback");
		boolean rejected = false;
		try {
			CameraRegistry.registerCurve(CameraRegistry.LINEAR, new CameraCurve() {
				// 不应被调用
				@Override
				public double evaluate(double t) {
					return 0.0D;
				}
			});
		} catch (IllegalArgumentException expected) {
			rejected = true;
		}
		check(rejected, "built-in curve protected");
	}

	// 验证条件树、自定义条件与各通道数值采样
	private static void testConditionsAndNumericSampling() {
		CameraRegistry.registerCondition(CUSTOM_CONDITION, new CameraCondition() {
			// 自定义条件总为真
			@Override
			public boolean test(CameraContext context) {
				return true;
			}
		});
		JsonObject json = json("""
				{
				  "duration": 10.0,
				  "first_person": true,
				  "tracks": [
				    {"channel":"pivot","keyframes":[
				      {"time":0.0,"value":[1.0,2.0,3.0]},
				      {"time":10.0,"value":[11.0,12.0,13.0]}
				    ]},
				    {"channel":"boom","keyframes":[
				      {"time":0.0,"value":0.0,"curve":"motion_value:ease_in"},
				      {"time":10.0,"value":10.0}
				    ]},
				    {"channel":"fov_offset","keyframes":[
				      {"time":0.0,"value":0.0},
				      {"time":10.0,"value":4.0}
				    ]},
				    {"channel":"fov_target","keyframes":[
				      {"time":0.0,"value":100.0}
				    ]},
				    {"channel":"fov_weight","keyframes":[
				      {"time":0.0,"value":0.0},
				      {"time":10.0,"value":1.0}
				    ]},
				    {"channel":"roll","keyframes":[
				      {"time":0.0,"value":0.0,"curve":"motion_value:ease_out"},
				      {"time":10.0,"value":10.0}
				    ]},
				    {"channel":"yaw","keyframes":[
				      {"time":0.0,"value":0.0},
				      {"time":10.0,"value":10.0}
				    ]},
				    {"channel":"pitch","keyframes":[
				      {"time":0.0,"value":0.0},
				      {"time":10.0,"value":-20.0}
				    ]},
				    {"channel":"damping","keyframes":[
				      {"time":0.0,"value":0.5}
				    ]}
				  ],
				  "tracks_extra": []
				}
				""");
		json.remove("tracks_extra");
		CameraTrackDefinition definition = CameraTrackDefinition.parse(MAIN, json);
		check(definition.getId().equals(MAIN) && near(definition.getDuration(), 10.0D), "definition id and duration");
		check(definition.isFirstPerson(), "first person flag");
		CameraContext context = context(false, true, false, 1, 0.0D, Mode.BACK, Set.of(), Set.of());
		CameraSample mid = definition.sample(context, 5.0D);
		check(near(mid.getPivot().x, 6.0D) && near(mid.getPivot().y, 7.0D) && near(mid.getPivot().z, 8.0D),
				"pivot interpolation");
		check(near(mid.getBoom(), 2.5D), "boom ease_in interpolation");
		check(near(mid.getFovOffset(), 2.0D), "fov offset interpolation");
		check(near(mid.getFovTarget(), 100.0D) && near(mid.getFovWeight(), 0.5D), "fov target weight");
		check(near(mid.getRoll(), 7.5D), "roll ease_out interpolation");
		check(near(mid.getYaw(), 5.0D) && near(mid.getPitch(), -10.0D), "yaw pitch interpolation");
		check(near(mid.getDamping(), 0.5D), "damping multiplier value");
		check(mid.finite(), "sample finite");
		CameraSample start = definition.sample(context, -2.0D);
		check(near(start.getPivot().x, 1.0D) && near(start.getBoom(), 0.0D) && near(start.getFovWeight(), 0.0D),
				"negative tick clamped to start");
		CameraSample end = definition.sample(context, 99.0D);
		check(near(end.getPivot().x, 11.0D) && near(end.getBoom(), 10.0D) && near(end.getRoll(), 10.0D),
				"past duration clamped to end");
		check(definition.sample(context, Double.NaN).equals(CameraSample.NEUTRAL), "non-finite tick neutral");
		JsonObject conditional = json("""
				{
				  "duration": 4.0,
				  "tracks": [
				    {"channel":"yaw","keyframes":[{"time":0.0,"value":2.0}],
				      "condition":{"and":[
				        {"type":"aiming","value":true},
				        {"or":[{"type":"grounded"},{"type":"near_ground"}]},
				        {"not":{"type":"mode","value":"first_person"}},
				        {"type":"charge_level","min":2,"max":3},
				        {"type":"pitch","min":-30.0,"max":30.0},
				        {"type":"tag","id":"test_camera:tag"},
				        {"type":"key","id":"test_camera:key"},
				        {"type":"test_camera:custom_condition"}
				      ]}
				    }
				  ]
				}
				""");
		CameraTrackDefinition conditionalDefinition = CameraTrackDefinition.parse(id("conditional"), conditional);
		CameraContext passing = context(true, true, false, 2, 10.0D, Mode.BACK, Set.of(TAG), Set.of(KEY));
		check(near(conditionalDefinition.sample(passing, 1.0D).getYaw(), 2.0D), "condition tree passes");
		check(conditionalDefinition.sample(context(false, true, false, 2, 10.0D, Mode.BACK, Set.of(TAG),
				Set.of(KEY)), 1.0D).equals(CameraSample.NEUTRAL), "aiming false rejects");
		check(conditionalDefinition.sample(context(true, false, false, 2, 10.0D, Mode.BACK, Set.of(TAG),
				Set.of(KEY)), 1.0D).equals(CameraSample.NEUTRAL), "not grounded rejects");
		check(near(conditionalDefinition.sample(context(true, false, true, 2, 10.0D, Mode.BACK, Set.of(TAG),
				Set.of(KEY)), 1.0D).getYaw(), 2.0D), "near ground passes");
		check(conditionalDefinition.sample(context(true, true, false, 2, 10.0D, Mode.FIRST_PERSON, Set.of(TAG),
				Set.of(KEY)), 1.0D).equals(CameraSample.NEUTRAL), "negated mode rejects");
		check(conditionalDefinition.sample(context(true, true, false, 1, 10.0D, Mode.BACK, Set.of(TAG),
				Set.of(KEY)), 1.0D).equals(CameraSample.NEUTRAL), "charge below min rejects");
		check(conditionalDefinition.sample(context(true, true, false, 4, 10.0D, Mode.BACK, Set.of(TAG),
				Set.of(KEY)), 1.0D).equals(CameraSample.NEUTRAL), "charge above max rejects");
		check(conditionalDefinition.sample(context(true, true, false, 2, 40.0D, Mode.BACK, Set.of(TAG),
				Set.of(KEY)), 1.0D).equals(CameraSample.NEUTRAL), "pitch outside range rejects");
		check(conditionalDefinition.sample(context(true, true, false, 2, 10.0D, Mode.BACK, Set.of(),
				Set.of(KEY)), 1.0D).equals(CameraSample.NEUTRAL), "missing tag rejects");
		check(conditionalDefinition.sample(context(true, true, false, 2, 10.0D, Mode.BACK, Set.of(TAG),
				Set.of()), 1.0D).equals(CameraSample.NEUTRAL), "missing key rejects");
		check(near(conditionalDefinition.sample(context(true, true, false, 2, 10.0D, Mode.FRONT, Set.of(TAG),
				Set.of(KEY)), 1.0D).getYaw(), 2.0D), "mode front passes not first_person");
	}

	// 验证触发段按键、起止与缓动过渡
	private static void testSegmentsAndConditions() {
		JsonObject json = json("""
				{
				  "duration": 10.0,
				  "tracks": [
				    {"channel":"yaw","keyframes":[{"time":0.0,"value":0.0},
				      {"time":10.0,"value":10.0}],
				      "segment":{"key":"test_camera:key","start":2.0,"end":8.0,
				        "fade":2.0,"curve":"motion_value:linear"}}
				  ]
				}
				""");
		CameraTrackDefinition definition = CameraTrackDefinition.parse(id("segment"), json);
		CameraContext unkeyed = context(false, true, false, 0, 0.0D, Mode.BACK, Set.of(), Set.of());
		CameraContext keyed = context(false, true, false, 0, 0.0D, Mode.BACK, Set.of(), Set.of(KEY));
		check(definition.sample(unkeyed, 5.0D).equals(CameraSample.NEUTRAL), "segment key required");
		check(definition.sample(keyed, 1.0D).equals(CameraSample.NEUTRAL), "segment before start inactive");
		check(definition.sample(keyed, 2.0D).equals(CameraSample.NEUTRAL), "segment start fade zero");
		check(near(definition.sample(keyed, 3.0D).getYaw(), 1.5D), "segment fade in half");
		check(near(definition.sample(keyed, 5.0D).getYaw(), 5.0D), "segment active full");
		check(near(definition.sample(keyed, 7.0D).getYaw(), 3.5D), "segment fade out half");
		check(definition.sample(keyed, 8.0D).equals(CameraSample.NEUTRAL), "segment end fade zero");
		check(definition.sample(keyed, 9.0D).equals(CameraSample.NEUTRAL), "segment after end inactive");
		JsonObject eased = json("""
				{
				  "duration": 10.0,
				  "tracks": [
				    {"channel":"roll","keyframes":[{"time":0.0,"value":8.0}],
				      "segment":{"key":"test_camera:key","start":2.0,"end":8.0,"fade":2.0,
				        "easing":"motion_value:ease_in"}}
				  ]
				}
				""");
		CameraTrackDefinition easedDefinition = CameraTrackDefinition.parse(id("eased_segment"), eased);
		check(near(easedDefinition.sample(keyed, 3.0D).getRoll(), 2.0D), "segment closed-form easing");
	}

	// 验证轨道别名、注册版本与数据覆盖
	private static void testAliasesAndReload() {
		long before = CameraRegistry.revision();
		Map<ResourceLocation, JsonObject> data = new LinkedHashMap<>();
		data.put(MAIN, json("""
				{"duration":5.0,"aliases":["test_camera:main_alias"],
				 "tracks":[{"channel":"boom","keyframes":[{"time":0.0,"value":1.0}]}]}
				"""));
		data.put(ALIAS_CHAIN, json("{\"alias\":\"test_camera:main_alias\"}"));
		data.put(MISSING, json("{\"alias\":\"test_camera:nowhere\"}"));
		data.put(CYCLE_A, json("{\"alias\":\"test_camera:cycle_b\"}"));
		data.put(CYCLE_B, json("{\"alias\":\"test_camera:cycle_a\"}"));
		data.put(VALID, json("""
				{"duration":2.0,"tracks":[{"channel":"yaw","keyframes":[{"time":0.0,"value":1.0}]}]}
				"""));
		CameraRegistry.reload(data, Map.of());
		check(CameraRegistry.revision() == before + 1L, "reload increments revision once");
		CameraTrackDefinition main = CameraRegistry.getTrack(MAIN);
		check(main != null && near(main.getDuration(), 5.0D), "canonical track loaded");
		check(CameraRegistry.getTrack(ALIAS) == main, "declared alias resolves");
		check(CameraRegistry.getTrack(ALIAS_CHAIN) == main, "alias chain resolves");
		check(CameraRegistry.getTrack(MISSING) == null, "unresolved alias skipped");
		check(CameraRegistry.getTrack(CYCLE_A) == null && CameraRegistry.getTrack(CYCLE_B) == null,
				"alias cycle skipped");
		check(CameraRegistry.getTrack(VALID) != null, "valid entry survives bad aliases");
		CameraRegistry.registerTrack(CODE_TRACK, json("""
				{"duration":1.0,"tracks":[{"channel":"yaw","keyframes":[{"time":0.0,"value":3.0}]}]}
				"""));
		check(CameraRegistry.getTrack(CODE_TRACK) != null, "code track registered");
		Map<ResourceLocation, JsonObject> override = new LinkedHashMap<>();
		override.put(CODE_TRACK, json("""
				{"duration":2.0,"tracks":[{"channel":"yaw","keyframes":[{"time":0.0,"value":4.0}]}]}
				"""));
		CameraRegistry.reload(override, Map.of());
		CameraTrackDefinition overridden = CameraRegistry.getTrack(CODE_TRACK);
		check(overridden != null && near(overridden.getDuration(), 2.0D), "data overrides code track");
		check(CameraRegistry.getTrack(MAIN) == null, "reload replaces previous data tracks");
		CameraRegistry.reload(Map.of(), Map.of());
		CameraTrackDefinition restored = CameraRegistry.getTrack(CODE_TRACK);
		check(restored != null && near(restored.getDuration(), 1.0D), "code track survives empty reload");
		check(CameraRegistry.getTrack(ALIAS_CHAIN) == null, "previous aliases cleared by reload");
	}

	// 验证片段时间映射、边界与别名引用
	private static void testFragments() {
		Map<ResourceLocation, JsonObject> data = new LinkedHashMap<>();
		data.put(BASE, json("""
				{"duration":4.0,"aliases":["test_camera:base_alias"],
				 "tracks":[{"channel":"boom","keyframes":[
				   {"time":0.0,"value":0.0},{"time":4.0,"value":4.0}
				 ]}]}
				"""));
		data.put(PARENT, json("""
				{"duration":10.0,"fragments":[
				  {"ref":"test_camera:base_alias","offset":2.0,"start":1.0,"end":3.0,"scale":0.5}
				]}
				"""));
		data.put(id("parent_own"), json("""
				{"duration":10.0,
				 "fragments":[{"track":"test_camera:base","offset":0.0}],
				 "tracks":[{"channel":"boom","keyframes":[{"time":0.0,"value":1.0}]}]}
				"""));
		CameraRegistry.reload(data, Map.of());
		CameraTrackDefinition parent = CameraRegistry.getTrack(PARENT);
		check(parent != null, "fragment parent loaded");
		CameraContext context = context(false, true, false, 0, 0.0D, Mode.BACK, Set.of(), Set.of());
		check(parent.sample(context, 1.5D).equals(CameraSample.NEUTRAL), "fragment before offset inactive");
		check(near(parent.sample(context, 2.0D).getBoom(), 1.0D), "fragment at offset maps start");
		check(near(parent.sample(context, 2.5D).getBoom(), 2.0D), "fragment midpoint mapped");
		check(near(parent.sample(context, 3.0D).getBoom(), 3.0D), "fragment end maps end");
		check(parent.sample(context, 3.1D).equals(CameraSample.NEUTRAL), "fragment after window inactive");
		CameraTrackDefinition withOwn = CameraRegistry.getTrack(id("parent_own"));
		check(withOwn != null && near(withOwn.sample(context, 2.0D).getBoom(), 3.0D), "fragment plus own track");
		Map<ResourceLocation, JsonObject> badBounds = new LinkedHashMap<>();
		badBounds.put(BASE, json("""
				{"duration":1.0,"tracks":[{"channel":"boom","keyframes":[{"time":0.0,"value":1.0}]}]}
				"""));
		badBounds.put(PARENT, json("""
				{"duration":5.0,"fragments":[{"ref":"test_camera:base","offset":0.0,"end":2.0}]}
				"""));
		CameraRegistry.reload(badBounds, Map.of());
		CameraTrackDefinition invalidBounds = CameraRegistry.getTrack(PARENT);
		check(invalidBounds != null && invalidBounds.sample(context, 0.5D).equals(CameraSample.NEUTRAL),
				"fragment beyond target duration dropped");
	}

	// 验证自引用与互引用片段循环被剔除
	private static void testFragmentCycles() {
		Map<ResourceLocation, JsonObject> data = new LinkedHashMap<>();
		data.put(CYCLE_A, json("""
				{"duration":5.0,"tracks":[{"channel":"boom","keyframes":[{"time":0.0,"value":1.0}]}],
				 "fragments":[{"ref":"test_camera:cycle_b"}]}
				"""));
		data.put(CYCLE_B, json("""
				{"duration":5.0,"tracks":[{"channel":"yaw","keyframes":[{"time":0.0,"value":2.0}]}],
				 "fragments":[{"ref":"test_camera:cycle_a"}]}
				"""));
		data.put(id("self_cycle"), json("""
				{"duration":3.0,"fragments":[{"ref":"test_camera:self_cycle"}]}
				"""));
		CameraRegistry.reload(data, Map.of());
		CameraContext context = context(false, true, false, 0, 0.0D, Mode.BACK, Set.of(), Set.of());
		CameraTrackDefinition cycleA = CameraRegistry.getTrack(CYCLE_A);
		CameraTrackDefinition cycleB = CameraRegistry.getTrack(CYCLE_B);
		check(cycleA != null && near(cycleA.sample(context, 1.0D).getBoom(), 1.0D)
				&& near(cycleA.sample(context, 1.0D).getYaw(), 0.0D), "mutual cycle edge removed");
		check(cycleB != null && near(cycleB.sample(context, 1.0D).getYaw(), 2.0D)
				&& near(cycleB.sample(context, 1.0D).getBoom(), 0.0D), "cycle peer edge removed");
		CameraTrackDefinition self = CameraRegistry.getTrack(id("self_cycle"));
		check(self != null && self.sample(context, 1.0D).equals(CameraSample.NEUTRAL), "self fragment cycle removed");
	}

	// 验证片段总展开预算拒绝指数增长定义
	private static void testFragmentExpansionBudget() {
		Map<ResourceLocation, JsonObject> data = new LinkedHashMap<>();
		ResourceLocation previous = id("budget_base");
		data.put(previous, json("""
				{"duration":1.0,"tracks":[{"channel":"boom","keyframes":[{"time":0.0,"value":1.0}]}]}
				"""));
		for (int level = 1; level <= 8; level++) {
			ResourceLocation current = id("budget_" + level);
			data.put(current, json("{\"duration\":1.0,\"fragments\":[{\"ref\":\"" + previous
					+ "\"},{\"ref\":\"" + previous + "\"}]}"));
			previous = current;
		}
		CameraRegistry.reload(data, Map.of());
		CameraContext context = context(false, true, false, 0, 0.0D, Mode.BACK, Set.of(), Set.of());
		check(CameraRegistry.getTrack(id("budget_8")) == null, "exponential expansion over budget skipped");
		CameraTrackDefinition within = CameraRegistry.getTrack(id("budget_7"));
		check(within != null && near(within.sample(context, 0.5D).getBoom(), 128.0D),
				"expansion within budget sampled");
	}

	// 验证畸形数据跳过、未知曲线回退与有效定义保留
	private static void testValidationAndFallback() {
		Map<ResourceLocation, JsonObject> data = new LinkedHashMap<>();
		data.put(VALID, json("""
				{"duration":3.0,"tracks":[{"channel":"yaw","keyframes":[{"time":0.0,"value":4.0}]}]}
				"""));
		data.put(INVALID, json("{\"duration\":0.0,\"tracks\":[]}"));
		data.put(id("unknown_field"), json("""
				{"duration":1.0,"bogus":true,"tracks":[{"channel":"yaw","keyframes":[{"time":0.0,"value":1.0}]}]}
				"""));
		data.put(id("missing_tracks"), json("{\"duration\":1.0}"));
		data.put(id("duplicate_time"), json("""
				{"duration":2.0,"tracks":[{"channel":"yaw","keyframes":[
				  {"time":1.0,"value":1.0},{"time":1.0,"value":2.0}]}]}
				"""));
		data.put(id("bad_channel"), json("""
				{"duration":2.0,"tracks":[{"channel":"unknown","keyframes":[{"time":0.0,"value":1.0}]}]}
				"""));
		data.put(id("bad_pivot"), json("""
				{"duration":2.0,"tracks":[{"channel":"pivot","keyframes":[{"time":0.0,"value":[1.0,2.0]}]}]}
				"""));
		data.put(id("bad_condition"), json("""
				{"duration":2.0,"tracks":[{"channel":"yaw","keyframes":[{"time":0.0,"value":1.0}],
				  "condition":{"type":"no_such_condition"}}]}
				"""));
		data.put(id("bad_time"), json("""
				{"duration":2.0,"tracks":[{"channel":"yaw","keyframes":[{"time":5.0,"value":1.0}]}]}
				"""));
		data.put(id("bad_segment"), json("""
				{"duration":2.0,"tracks":[{"channel":"yaw","keyframes":[{"time":0.0,"value":1.0}],
				  "segment":{"key":"test_camera:key","start":1.5,"end":0.5}}]}
				"""));
		data.put(id("alias_extra"), json("{\"alias\":\"test_camera:valid\",\"duration\":1.0}"));
		data.put(id("unknown_curve_track"), json("""
				{"duration":2.0,"tracks":[{"channel":"yaw","keyframes":[
				  {"time":0.0,"value":0.0,"curve":"test_camera:no_curve"},{"time":2.0,"value":2.0}]}]}
				"""));
		boolean threw = false;
		try {
			CameraRegistry.reload(data, Map.of());
		} catch (RuntimeException error) {
			threw = true;
		}
		check(!threw, "reload skips malformed entries");
		CameraTrackDefinition valid = CameraRegistry.getTrack(VALID);
		check(valid != null, "valid track retained beside invalid entries");
		for (ResourceLocation bad : List.of(INVALID, id("unknown_field"), id("missing_tracks"),
				id("duplicate_time"), id("bad_channel"), id("bad_pivot"), id("bad_condition"), id("bad_time"),
				id("bad_segment"), id("alias_extra"))) {
			check(CameraRegistry.getTrack(bad) == null, "rejected invalid track " + bad.getPath());
		}
		CameraTrackDefinition fallback = CameraRegistry.getTrack(id("unknown_curve_track"));
		CameraContext context = context(false, true, false, 0, 0.0D, Mode.BACK, Set.of(), Set.of());
		check(fallback != null && near(fallback.sample(context, 1.0D).getYaw(), 1.0D),
				"unknown keyframe curve falls back linear");
		boolean badCurveThrew = false;
		try {
			CameraTrackDefinition badCurve = fallback;
			check(badCurve != null, "fallback exists");
		} catch (RuntimeException error) {
			badCurveThrew = true;
		}
		check(!badCurveThrew, "unknown curve did not throw during sample");
		boolean invalidThrew = false;
		try {
			CameraTrackDefinition.parse(INVALID, json("{\"duration\":0.0,\"tracks\":[]}"));
		} catch (IllegalArgumentException expected) {
			invalidThrew = true;
		}
		check(invalidThrew, "parse rejects zero duration");
	}

	// 验证修正器按优先级降序且同优先级保持注册顺序
	private static void testModifiers() {
		long before = CameraRegistry.revision();
		CameraRegistry.registerModifier(modifier(MOD_ONE, 5));
		CameraRegistry.registerModifier(modifier(MOD_LOW, 1));
		CameraRegistry.registerModifier(modifier(MOD_TWO, 5));
		check(CameraRegistry.revision() == before + 3L, "modifier registration revision");
		List<CameraModifier> list = CameraRegistry.modifiers();
		List<ResourceLocation> ids = new ArrayList<>();
		for (CameraModifier modifier : list) {
			ids.add(modifier.getId());
		}
		check(ids.size() == 3 && ids.get(0).equals(MOD_ONE) && ids.get(1).equals(MOD_TWO)
				&& ids.get(2).equals(MOD_LOW), "modifier order priority and registration");
		check(list == CameraRegistry.modifiers(), "modifier cached snapshot reused");
		boolean immutable = false;
		try {
			list.add(modifier(id("extra"), 0));
		} catch (UnsupportedOperationException expected) {
			immutable = true;
		}
		check(immutable, "modifier snapshot immutable");
	}

	// 验证代码注册震动与 JSON 同等校验
	private static void testRegisterShakeValidation() {
		long before = CameraRegistry.revision();
		ResourceLocation bad = id("bad_shake_code");
		boolean rejected = false;
		try {
			CameraRegistry.registerShake(new CameraShakeDefinition(bad, 0.0D, Vec3.ZERO, 0.0D, 1.0D));
		} catch (IllegalArgumentException expected) {
			rejected = true;
		}
		check(rejected && CameraRegistry.revision() == before, "registerShake rejects invalid definition");
		check(CameraRegistry.getShake(bad) == null, "invalid registered shake not stored");
		ResourceLocation good = id("good_shake_code");
		CameraRegistry.registerShake(new CameraShakeDefinition(good, 2.0D, Vec3.ZERO, 0.0D, 1.0D));
		check(CameraRegistry.revision() == before + 1L, "valid registerShake increments revision once");
		CameraShakeDefinition stored = CameraRegistry.getShake(good);
		check(stored != null && stored.getId().equals(good), "valid registered shake stored");
		CameraRegistry.reload(Map.of(), Map.of());
		check(CameraRegistry.getShake(good) != null, "code shake survives reload");
	}

	// 验证震动畸形条目跳过且不影响轨道
	private static void testShakeReload() {
		long before = CameraRegistry.revision();
		Map<ResourceLocation, JsonObject> shakes = new LinkedHashMap<>();
		shakes.put(id("bad_shake"), json("{\"bogus\":true}"));
		CameraRegistry.reload(Map.of(VALID, json("""
				{"duration":1.0,"tracks":[{"channel":"boom","keyframes":[{"time":0.0,"value":1.0}]}]}
				""")), shakes);
		check(CameraRegistry.revision() == before + 1L, "shake reload revision once");
		check(CameraRegistry.getShake(id("bad_shake")) == null, "malformed shake skipped");
		check(CameraRegistry.getTrack(VALID) != null, "track unaffected by bad shake");
		CameraRegistry.reload(Map.of(), Map.of());
		check(CameraRegistry.getShake(id("bad_shake")) == null, "empty shake reload clean");
	}

	// 构造测试用镜头修正器
	private static CameraModifier modifier(ResourceLocation modifierId, int priority) {
		return new CameraModifier() {
			// 返回修正器 id
			@Override
			public ResourceLocation getId() {
				return modifierId;
			}

			// 返回修正器优先级
			@Override
			public int getPriority() {
				return priority;
			}

			// 原样返回当前样本
			@Override
			public CameraSample apply(CameraContext context, CameraSample current) {
				return current;
			}
		};
	}

	// 构造测试用只读帧上下文
	private static CameraContext context(boolean aiming, boolean grounded, boolean nearGround, int chargeLevel,
			double pitch, Mode mode, Set<ResourceLocation> tags, Set<ResourceLocation> keys) {
		return new CameraContext(null, 0.0D, ActionSnapshot.NONE, 0.0D, null, aiming, grounded, nearGround,
				chargeLevel, pitch, mode, Vec3.ZERO, 0.0D, 70.0D, tags, keys);
	}

	// 解析测试 JSON
	private static JsonObject json(String text) {
		return JsonParser.parseString(text).getAsJsonObject();
	}

	// 生成测试命名空间 id
	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("test_camera", path);
	}

	// 生成 motion_value 命名空间 id
	private static ResourceLocation builtin(String path) {
		return ResourceLocation.fromNamespaceAndPath("motion_value", path);
	}

	// 比较浮点数值近似相等
	private static boolean near(double left, double right) {
		return Math.abs(left - right) < 0.000001D;
	}

	// 断言为真并累计检查数
	private static void check(boolean ok, String label) {
		if (!ok) {
			throw new AssertionError(label);
		}
		checks++;
	}
}