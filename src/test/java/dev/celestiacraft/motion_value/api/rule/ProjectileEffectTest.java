package dev.celestiacraft.motion_value.api.rule;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.function.Consumer;

public class ProjectileEffectTest {
	private static int checks;

	public static void main(String[] args) {
		testRegistration();
		testArguments();
		System.out.println("Projectile effect checks passed: " + checks);
	}

	// 验证 Effect id 与幂等注册
	private static void testRegistration() {
		check(ProjectileEffect.ID.toString().equals("motion_value:projectile"), "projectile effect id");
		ProjectileEffect.register();
		ProjectileEffect.register();
		JsonObject valid = json("{\"type\":\"test_projectile:arrow\",\"move\":\"test_projectile:shoot\"}");
		check(EffectRegistry.bind(ProjectileEffect.ID, valid) != null, "bound projectile effect");
		check(ProjectileEffect.create(valid) != null, "created projectile handler");
	}

	// 验证效果参数解析与非法参数拒绝
	private static void testArguments() {
		JsonObject valid = json("{\"move\":\"test_projectile:shoot\",\"type\":\"test_projectile:arrow\"}");
		Consumer<?> handler = ProjectileEffect.create(valid);
		check(handler != null, "reordered arguments accepted");
		expectInvalid("missing type", "{\"move\":\"test_projectile:shoot\"}");
		expectInvalid("missing move", "{\"type\":\"test_projectile:arrow\"}");
		expectInvalid("blank type", "{\"type\":\" \",\"move\":\"test_projectile:shoot\"}");
		expectInvalid("non string type", "{\"type\":1,\"move\":\"test_projectile:shoot\"}");
		expectInvalid("non string move", "{\"type\":\"test_projectile:arrow\",\"move\":true}");
		expectInvalid("unknown field", "{\"type\":\"test_projectile:arrow\",\"move\":\"test_projectile:shoot\",\"extra\":1}");
		expectInvalid("empty object", "{}");
		try {
			ProjectileEffect.create(null);
		} catch (NullPointerException exception) {
			check(true, "null arguments rejected");
			return;
		}
		throw new AssertionError("null arguments rejected");
	}

	// 断言参数被效果解析拒绝
	private static void expectInvalid(String label, String text) {
		try {
			ProjectileEffect.create(json(text));
		} catch (IllegalArgumentException exception) {
			check(true, label);
			return;
		}
		throw new AssertionError(label);
	}

	private static JsonObject json(String text) {
		return JsonParser.parseString(text).getAsJsonObject();
	}

	private static void check(boolean condition, String label) {
		if (!condition) {
			throw new AssertionError(label);
		}
		checks++;
	}
}