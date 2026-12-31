package dev.celestiacraft.motion_value.api.attack;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class AoePartSelectorTest {
	private static int checks;

	public static void main(String[] args) {
		testWeaknessFirst();
		testDistanceFirst();
		testTieEpsilonAndOrder();
		testValidation();
		System.out.println("AOE part selector checks passed: " + checks);
	}

	private static void testWeaknessFirst() {
		HitPart farStrong = part("body", 0, 0, 10.0D, 0.0D, 0.0D, false, 80.0D);
		HitPart nearHead = part("head", 0, 1, 1.0D, 0.0D, 0.0D, true, 40.0D);
		check(select(list(farStrong, nearHead), PartSelectionStrategy.WEAKNESS_FIRST).get() == farStrong, "waekness score primary");
		HitPart tiedBody = part("body", 0, 0, 1.0D, 0.0D, 0.0D, false, 50.0D);
		HitPart tiedHead = part("head", 0, 1, 5.0D, 0.0D, 0.0D, true, 50.0D);
		check(select(list(tiedBody, tiedHead), PartSelectionStrategy.WEAKNESS_FIRST).get() == tiedHead, "tied score prefers head");
		HitPart tieFar = part("body", 0, 0, 5.0D, 0.0D, 0.0D, false, 50.0D);
		HitPart tieNear = part("tail", 0, 1, 1.0D, 0.0D, 0.0D, false, 50.0D);
		check(select(list(tieFar, tieNear), PartSelectionStrategy.WEAKNESS_FIRST).get() == tieNear, "tied score without head prefers distance");
		HitPart headFar = part("head", 0, 0, 6.0D, 0.0D, 0.0D, true, 50.0D);
		HitPart headNear = part("head", 1, 1, 2.0D, 0.0D, 0.0D, true, 50.0D);
		check(select(list(headFar, headNear), PartSelectionStrategy.WEAKNESS_FIRST).get() == headNear, "heads continue to distance");
		HitPart headLower = part("body", 0, 5, 1.0D, 0.0D, 0.0D, true, 50.0D);
		HitPart bodyHigher = part("body", 0, 1, 9.0D, 0.0D, 0.0D, false, 50.0D);
		check(select(list(bodyHigher, headLower), PartSelectionStrategy.WEAKNESS_FIRST).get() == headLower, "head wins even when farther");
	}

	private static void testDistanceFirst() {
		HitPart nearWeak = part("body", 0, 0, 1.0D, 0.0D, 0.0D, false, 10.0D);
		HitPart farStrong = part("head", 0, 1, 5.0D, 0.0D, 0.0D, true, 90.0D);
		check(select(list(nearWeak, farStrong), PartSelectionStrategy.DISTANCE_FIRST).get() == nearWeak, "distance primary");
		HitPart tieWeakBody = part("body", 0, 0, 2.0D, 0.0D, 0.0D, false, 20.0D);
		HitPart tieWeakHead = part("head", 0, 1, -2.0D, 0.0D, 0.0D, true, 15.0D);
		check(select(list(tieWeakBody, tieWeakHead), PartSelectionStrategy.DISTANCE_FIRST).get() == tieWeakHead, "tied distance prefers head");
		HitPart tieBody = part("body", 0, 0, 2.0D, 0.0D, 0.0D, false, 10.0D);
		HitPart tieHead = part("head", 0, 1, 0.0D, 2.0D, 0.0D, false, 90.0D);
		check(select(list(tieBody, tieHead), PartSelectionStrategy.DISTANCE_FIRST).get() == tieHead, "tied distance without head prefers score");
	}

	private static void testTieEpsilonAndOrder() {
		Vec3 center = Vec3.ZERO;
		HitPart further = part("body", 0, 0, 2.0000005D, 0.0D, 0.0D, false, 50.0D);
		HitPart closer = part("tail", 0, 1, 2.0D, 0.0D, 0.0D, false, 50.0D);
		check(select(list(further, closer), PartSelectionStrategy.WEAKNESS_FIRST).get() == further, "epsilon keeps natural order");
		Optional<HitPart> strict = AoePartSelector.select(list(further, closer), PartSelectionStrategy.WEAKNESS_FIRST, center, 1.0E-9D);
		check(strict.isPresent() && strict.get() == closer, "tight epsilon keeps nearest");
		HitPart boxOne = part("body", 1, 0, 2.0D, 0.0D, 0.0D, false, 50.0D);
		HitPart boxZero = part("body", 0, 0, -2.0D, 0.0D, 0.0D, false, 50.0D);
		check(select(list(boxOne, boxZero), PartSelectionStrategy.WEAKNESS_FIRST).get() == boxZero, "same part prefers lower box index");
		HitPart orderTwo = part("body", 0, 2, 1.0D, 0.0D, 0.0D, true, 50.0D);
		HitPart orderOne = part("head", 0, 1, -1.0D, 0.0D, 0.0D, true, 50.0D);
		check(select(list(orderTwo, orderOne), PartSelectionStrategy.WEAKNESS_FIRST).get() == orderOne, "natural order fallback");
		HitPart alpha = part("alpha", 0, 0, 1.0D, 0.0D, 0.0D, false, 50.0D);
		HitPart beta = part("beta", 0, 0, -1.0D, 0.0D, 0.0D, false, 50.0D);
		check(select(list(beta, alpha), PartSelectionStrategy.WEAKNESS_FIRST).get() == alpha, "part id fallback");
		check(AoePartSelector.select(new ArrayList<>(), PartSelectionStrategy.WEAKNESS_FIRST, Vec3.ZERO).isEmpty(), "empty candidates");
		HitPart diagonal = part("body", 0, 0, 3.0D, 4.0D, 0.0D, false, 50.0D);
		HitPart axis = part("tail", 0, 1, 6.0D, 0.0D, 0.0D, false, 50.0D);
		check(select(list(diagonal, axis), PartSelectionStrategy.WEAKNESS_FIRST).get() == diagonal, "distance uses euclidean length");
	}

	private static void testValidation() {
		try {
			AoePartSelector.select(list(part("body", 0, 0, 1.0D, 0.0D, 0.0D, false, 50.0D)),
					PartSelectionStrategy.WEAKNESS_FIRST, Vec3.ZERO, -1.0D);
		} catch (IllegalArgumentException exception) {
			checks++;
			return;
		}
		throw new AssertionError("Negative tie epsilon must be rejected");
	}

	private static Optional<HitPart> select(List<HitPart> candidates, PartSelectionStrategy strategy) {
		return AoePartSelector.select(candidates, strategy, Vec3.ZERO);
	}

	private static List<HitPart> list(HitPart... parts) {
		List<HitPart> result = new ArrayList<>();
		for (HitPart part : parts) {
			result.add(part);
		}
		return result;
	}

	private static HitPart part(String path, int boxIndex, int order, double x, double y, double z,
			boolean head, double score) {
		AABB box = new AABB(x - 0.5D, y - 0.5D, z - 0.5D, x + 0.5D, y + 0.5D, z + 0.5D);
		return new HitPart(ResourceLocation.fromNamespaceAndPath("test", path), boxIndex, order, box, head, score, null);
	}

	private static void check(boolean ok, String label) {
		if (!ok) {
			throw new AssertionError(label);
		}
		checks++;
	}
}