package dev.celestiacraft.motion_value.common.attack;

import dev.celestiacraft.motion_value.api.attack.AttackContext;
import dev.celestiacraft.motion_value.api.attack.AttackSegmentHandle;
import dev.celestiacraft.motion_value.api.attack.AttackSettings;
import dev.celestiacraft.motion_value.api.attack.DamageInput;
import dev.celestiacraft.motion_value.api.attack.SharpnessTier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import top.matcha.somatics.api.damage.AttackForm;
import top.matcha.somatics.api.damage.HitContext;
import top.matcha.somatics.common.parts.BodyPartEntity;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Set;
import java.util.UUID;

public class IndirectDispatcherTest {
	private static int checks;
	private static final AABB UNIT = new AABB(0.0D, 0.0D, 0.0D, 1.0D, 1.0D, 1.0D);

	public static void main(String[] args) {
		testSignatures();
		testSweepSphereBox();
		testSweepCornerSphere();
		testDistanceSq();
		testIndirectInput();
		testNullSourceNoop();
		testAttackDispatcherVisibility();
		testAttackContextOwnerConstructor();
		System.out.println("IndirectDispatcher checks passed: " + checks);
	}

	private static void testSignatures() {
		try {
			Method trace = IndirectDispatcher.class.getMethod("trace", IndirectSource.class, Vec3.class, Vec3.class, double.class);
			check(Modifier.isPublic(trace.getModifiers()) && Modifier.isStatic(trace.getModifiers()), "trace modifiers");
			check(trace.getReturnType() == IndirectDispatcher.Contact.class, "trace return type");
			Method impact = IndirectDispatcher.class.getMethod("impact", IndirectSource.class, int.class, IndirectDispatcher.Contact.class);
			check(Modifier.isPublic(impact.getModifiers()) && Modifier.isStatic(impact.getModifiers()), "impact modifiers");
			check(impact.getReturnType() == void.class, "impact returns void");
			Method area = IndirectDispatcher.class.getMethod("area", IndirectSource.class, int.class, Vec3.class, double.class);
			check(Modifier.isPublic(area.getModifiers()) && Modifier.isStatic(area.getModifiers()), "area modifiers");
			check(area.getReturnType() == void.class, "area returns void");
			Method position = IndirectDispatcher.Contact.class.getMethod("getPosition");
			check(position.getReturnType() == Vec3.class && Modifier.isPublic(position.getModifiers()), "contact position getter");
			Method target = IndirectDispatcher.Contact.class.getMethod("getTarget");
			check(target.getReturnType() == LivingEntity.class, "contact target getter");
		} catch (NoSuchMethodException exception) {
			throw new AssertionError("Indirect dispatcher contract missing", exception);
		}
	}

	private static void testSweepSphereBox() {
		Vec3 start = new Vec3(-2.0D, 0.5D, 0.5D);
		Vec3 end = new Vec3(2.0D, 0.5D, 0.5D);
		double ray = IndirectDispatcher.sweepSphereBox(start, end, 0.0D, UNIT);
		near(ray, 0.5D, "point ray entry");
		double sphere = IndirectDispatcher.sweepSphereBox(start, end, 0.5D, UNIT);
		near(sphere, 0.375D, "sphere touches half radius earlier");
		check(IndirectDispatcher.sweepSphereBox(new Vec3(-0.2D, 0.5D, 0.5D), end, 0.5D, UNIT) == 0.0D, "start inside radius");
		check(Double.isNaN(IndirectDispatcher.sweepSphereBox(start, new Vec3(-3.0D, 0.5D, 0.5D), 0.5D, UNIT)), "moving away misses");
		check(Double.isNaN(IndirectDispatcher.sweepSphereBox(start, start, 0.5D, UNIT)), "zero length outside misses");
		check(IndirectDispatcher.sweepSphereBox(new Vec3(0.5D, 0.5D, 0.5D), new Vec3(0.5D, 0.5D, 0.5D), 0.1D, UNIT) == 0.0D, "zero length inside hits");
		check(IndirectDispatcher.sweepSphereBox(new Vec3(-2.0D, 3.0D, 0.5D), end, 0.5D, UNIT) > 0.0D, "diagonal approaches box");
		check(Double.isNaN(IndirectDispatcher.sweepSphereBox(new Vec3(-2.0D, 3.0D, 0.5D), end, 0.0D, UNIT)), "diagonal point ray misses");
		near(IndirectDispatcher.sweepSphereBox(new Vec3(-2.0D, 1.5D, 0.5D), end, 0.0D, UNIT), 0.5D, "edge tangent point ray");
		try {
			IndirectDispatcher.sweepSphereBox(start, end, -0.1D, UNIT);
			throw new AssertionError("expected negative radius rejection");
		} catch (IllegalArgumentException expected) {
			checks++;
		}
		try {
			IndirectDispatcher.sweepSphereBox(start, end, Double.NaN, UNIT);
			throw new AssertionError("expected invalid radius rejection");
		} catch (IllegalArgumentException expected) {
			checks++;
		}
	}

	private static void testSweepCornerSphere() {
		Vec3 point = new Vec3(1.4D, 1.4D, 0.5D);
		check(Double.isNaN(IndirectDispatcher.sweepSphereBox(point, point, 0.5D, UNIT)), "corner sphere true distance misses");
		check(IndirectDispatcher.sweepSphereBox(point, point, 0.6D, UNIT) == 0.0D, "corner sphere inside radius hits");
		Vec3 start = new Vec3(2.0D, 2.0D, 0.5D);
		Vec3 end = new Vec3(1.4D, 1.4D, 0.5D);
		double t = IndirectDispatcher.sweepSphereBox(start, end, 0.6D, UNIT);
		double expected = (2.0D - (1.0D + 0.6D / Math.sqrt(2.0D))) / 0.6D;
		near(t, expected, "corner entry matches true sphere distance");
		check(Double.isNaN(IndirectDispatcher.sweepSphereBox(start, end, 0.5D, UNIT)), "corner path radius too small misses");
		Vec3 along = start.add(end.subtract(start).scale(t));
		near(IndirectDispatcher.distanceSq(along, UNIT), 0.36D, "entry point touches radius");
	}

	private static void testDistanceSq() {
		check(IndirectDispatcher.distanceSq(new Vec3(0.5D, 0.5D, 0.5D), UNIT) == 0.0D, "inside box distance zero");
		near(IndirectDispatcher.distanceSq(new Vec3(2.0D, 1.0D, 0.0D), UNIT), 1.0D, "edge distance");
		near(IndirectDispatcher.distanceSq(new Vec3(2.0D, 2.0D, 2.0D), UNIT), 3.0D, "corner squared distance");
	}

	private static void testIndirectInput() {
		ResourceLocation trait = ResourceLocation.fromNamespaceAndPath("test", "trait");
		ResourceLocation cut = ResourceLocation.fromNamespaceAndPath("motion_value", "slash");
		DamageInput original = new DamageInput(SharpnessTier.PURPLE, AttackForm.MELEE, Set.of(trait), Set.of(cut), 45, 30.0D);
		DamageInput projectile = IndirectDispatcher.indirectInput(original, AttackForm.PROJECTILE);
		check(projectile.getSharpness() == SharpnessTier.NONE, "indirect clears sharpness");
		check(projectile.getForm() == AttackForm.PROJECTILE, "impact attack form");
		check(projectile.getTraits().equals(original.getTraits()), "traits preserved");
		check(projectile.getWeaknessTags().equals(original.getWeaknessTags()), "weakness tags preserved");
		check(projectile.getThreshold() == 45 && projectile.getAffinityBonus() == 30.0D, "weakness rule preserved");
		DamageInput area = IndirectDispatcher.indirectInput(original, AttackForm.AREA);
		check(area.getForm() == AttackForm.AREA && area.getSharpness() == SharpnessTier.NONE, "area attack form");
		check(original.getSharpness() == SharpnessTier.PURPLE && original.getForm() == AttackForm.MELEE, "original input unchanged");
		try {
			IndirectDispatcher.indirectInput(original, null);
			throw new AssertionError("expected null form rejection");
		} catch (NullPointerException expected) {
			checks++;
		}
	}

	private static void testNullSourceNoop() {
		check(IndirectDispatcher.trace(null, Vec3.ZERO, Vec3.ZERO, 1.0D) == null, "null source trace returns null");
		IndirectDispatcher.impact(null, 0, null);
		checks++;
		IndirectDispatcher.area(null, 0, Vec3.ZERO, 1.0D);
		checks++;
	}

	private static void testAttackDispatcherVisibility() {
		try {
			Method find = AttackDispatcher.class.getDeclaredMethod("findTargets", LivingEntity.class, AABB.class,
					long.class, AttackSettings.class);
			check(Modifier.isStatic(find.getModifiers()) && !Modifier.isPrivate(find.getModifiers()), "findTargets package-visible");
			Method accepts = AttackDispatcher.class.getDeclaredMethod("acceptsHost", LivingEntity.class, LivingEntity.class,
					AttackSettings.class);
			check(Modifier.isStatic(accepts.getModifiers()) && !Modifier.isPrivate(accepts.getModifiers()), "acceptsHost package-visible");
		} catch (NoSuchMethodException exception) {
			throw new AssertionError("AttackDispatcher reusable helpers missing", exception);
		}
	}

	private static void testAttackContextOwnerConstructor() {
		try {
			Constructor<AttackContext> constructor = AttackContext.class.getConstructor(ResourceLocation.class,
					AttackSegmentHandle.class, LivingEntity.class, BodyPartEntity.class, HitContext.class, UUID.class);
			check(Modifier.isPublic(constructor.getModifiers()), "owner constructor public");
			Method getOwner = AttackContext.class.getMethod("getOwnerId");
			check(getOwner.getReturnType() == UUID.class, "owner getter type");
		} catch (NoSuchMethodException exception) {
			throw new AssertionError("AttackContext owner constructor missing", exception);
		}
	}

	private static void near(double actual, double expected, String label) {
		if (!Double.isFinite(actual) || Math.abs(actual - expected) > 1.0E-6D) {
			throw new AssertionError(label + ": expected " + expected + ", got " + actual);
		}
		checks++;
	}

	private static void check(boolean ok, String label) {
		if (!ok) {
			throw new AssertionError(label);
		}
		checks++;
	}
}