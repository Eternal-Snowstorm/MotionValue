package dev.celestiacraft.motion_value.client;

import dev.celestiacraft.motion_value.api.camera.CameraContext;
import dev.celestiacraft.motion_value.api.camera.CameraSample;
import net.minecraft.world.phys.Vec3;

public class CameraRenderTest {
	private static int checks;

	public static void main(String[] args) {
		CameraRecovery arm = new CameraRecovery();
		expect(arm.clip(4.0, 4.0, 0.0, 0.2), 4.0);
		expect(arm.clip(6.0, 6.0, 0.01, 0.2), 6.0);
		expect(arm.clip(6.0, 1.0, 0.01, 0.2), 1.0);
		expect(arm.clip(6.0, 6.0, 0.0, 0.2), 1.0);
		expect(arm.clip(6.0, 6.0, 0.1, 0.2), 6.0 - 5.0 * Math.exp(-0.5));
		expect(arm.clip(6.0, 0.25, 0.01, 0.2), 0.25);
		expect(arm.clip(6.0, -0.02, 0.01, 0.2), 0.0);
		arm.reset();
		expect(arm.clip(4.0, 4.0, 0.01, 0.2), 4.0);
		expect(release(30), release(144));
		expect(release(60), 4.0 - 4.0 * Math.exp(-5.0));
		CameraSample first = new CameraSample(new Vec3(1.0, 0.0, 1.0), -1.0, 10.0, 60.0, 0.25, 1.0, 2.0, 3.0, 2.0);
		CameraSample second = new CameraSample(new Vec3(-1.0, 3.0, 0.0), 1.0, 10.0, 100.0, 0.25, 5.0, 4.0, -1.0, 0.5);
		CameraSample sum = first.plus(second);
		expect(sum.getPivot().x, 0.0);
		expect(sum.getPivot().y, 3.0);
		expect(sum.getBoom(), 0.0);
		expect(sum.getDamping(), 1.0);
		expect(sum.getFovTarget(), 80.0);
		expect(sum.resolveFov(70.0), 85.0);
		expect(sum.getPitch(), 2.0);
		expect(first.scale(0.5).getDamping(), 1.5);
		expect(first.scale(0.0).resolveFov(80.0), 80.0);
		expect(first.scale(Double.NaN).getRoll(), 0.0);
		CameraSample bad = new CameraSample(Vec3.ZERO, 1.0, 30.0, 0.0, 0.0, 1.0, Double.NaN, 1.0, 2.0);
		expect(first.plus(bad).getBoom(), -1.0);
		expect(bad.clamp(CameraContext.empty()).getDamping(), 1.0);
		CameraSample extreme = new CameraSample(Vec3.ZERO, -95.0, 500.0, 0.0, 0.0, -100.0, 400.0, 200.0, -1.0);
		CameraSample limited = extreme.clamp(CameraContext.empty());
		expect(limited.getPitch(), 90.0);
		expect(limited.getRoll(), -90.0);
		expect(limited.getYaw(), 180.0);
		expect(limited.getBoom(), -16.0);
		expect(limited.getDamping(), 0.05);
		expect(limited.resolveFov(70.0), 179.0);
		expect(CameraSample.NEUTRAL.resolveFov(-1.0), 1.0);
		System.out.println("Camera render checks passed: " + checks);
	}

	private static double release(int frames) {
		CameraRecovery arm = new CameraRecovery();
		double value = arm.clip(4.0, 0.0, 0.0, 0.2);
		for (int i = 0; i < frames; i++) {
			value = arm.clip(4.0, 4.0, 1.0 / frames, 0.2);
		}
		return value;
	}

	private static void expect(double actual, double expected) {
		if (!Double.isFinite(actual) || Math.abs(actual - expected) > 0.0000001) {
			throw new AssertionError(actual + " != " + expected);
		}
		checks++;
	}
}