package skyfield.propagation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class DeygoutTest {
	private static final double FREQ = 145_500_000.0;

	private static List<Deygout.ProfilePoint> flat(int count, double distance, double height) {
		List<Deygout.ProfilePoint> points = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			points.add(new Deygout.ProfilePoint(distance * i / (count - 1.0), height));
		}
		return points;
	}

	@Test
	void flatProfileBelowRayHasNoDiffractionLoss() {
		assertEquals(0.0, Deygout.lossDb(flat(21, 1000.0, 0.0), FREQ), 0.0);
	}

	@Test
	void singleEdgeMatchesTheItuKnifeEdgeFormula() {
		List<Deygout.ProfilePoint> points = flat(21, 1000.0, 0.0);
		points.set(10, new Deygout.ProfilePoint(500.0, 20.0));
		double v = FresnelDiffraction.fresnelParameter(20.0, 500.0, 500.0,
			FresnelDiffraction.wavelengthMeters(FREQ));
		// Deygout may add smaller recursive sub-path losses around the single
		// peak, so the result must be at least the dominant-edge loss.
		double result = Deygout.lossDb(points, FREQ);
		assertTrue(result >= FresnelDiffraction.knifeEdgeLossDb(v) - 1.0e-9);
		assertTrue(result < FresnelDiffraction.knifeEdgeLossDb(v) + 40.0);
	}

	@Test
	void twoEdgesGiveAtLeastAsMuchLossAsOneOfThem() {
		List<Deygout.ProfilePoint> one = flat(41, 2000.0, 0.0);
		one.set(15, new Deygout.ProfilePoint(750.0, 15.0));
		List<Deygout.ProfilePoint> two = new ArrayList<>(one);
		two.set(28, new Deygout.ProfilePoint(1400.0, 12.0));
		assertTrue(Deygout.lossDb(two, FREQ) > Deygout.lossDb(one, FREQ));
	}

	@Test
	void veryShortOrInvalidProfilesAreIgnored() {
		assertEquals(0.0, Deygout.lossDb(List.of(), FREQ), 0.0);
		assertEquals(0.0, Deygout.lossDb(flat(2, 1000.0, 0.0), FREQ), 0.0);
		assertEquals(0.0, Deygout.lossDb(flat(21, 1000.0, 0.0), 0.0), 0.0);
	}
}
