package skyfield.propagation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FresnelDiffractionTest {
	@Test
	void freeSpaceLossMatchesReferenceAtOneKilometre() {
		assertEquals(72.45, FresnelDiffraction.freeSpaceLossDb(1000.0, 100_000_000.0), 0.02);
	}

	@Test
	void knifeEdgeIsZeroDeepInsideShadowlessRegionAndGrowsWithV() {
		assertEquals(0.0, FresnelDiffraction.knifeEdgeLossDb(-2.0), 0.0);
		double atEdge = FresnelDiffraction.knifeEdgeLossDb(0.0);
		assertEquals(6.0, atEdge, 0.1);
		assertTrue(FresnelDiffraction.knifeEdgeLossDb(1.0) > atEdge);
		assertTrue(FresnelDiffraction.knifeEdgeLossDb(3.0) > FresnelDiffraction.knifeEdgeLossDb(1.0));
	}

	@Test
	void fresnelParameterScalesWithHeightAndGeometry() {
		double lambda = FresnelDiffraction.wavelengthMeters(145_500_000.0);
		double v = FresnelDiffraction.fresnelParameter(1.0, 100.0, 100.0, lambda);
		assertEquals(Math.sqrt(2.0 * 200.0 / (lambda * 10_000.0)), v, 1.0e-12);
		assertEquals(-v, FresnelDiffraction.fresnelParameter(-1.0, 100.0, 100.0, lambda), 1.0e-12);
	}

	@Test
	void standardRefractionHorizonIsAboutEightKilometresForTwoOneMetreAntennas() {
		assertEquals(8240.0, FresnelDiffraction.radioHorizonMeters(1.0, 1.0), 1.0e-6);
		assertTrue(FresnelDiffraction.radioHorizonMeters(4.0, 4.0) > FresnelDiffraction.radioHorizonMeters(1.0, 1.0));
	}

	@Test
	void beyondHorizonPenaltyStartsAtZeroAndCapsVeryFarAway() {
		assertEquals(0.0, FresnelDiffraction.beyondHorizonLossDb(5_000.0, 1.0, 1.0), 0.0);
		assertEquals(3.0, FresnelDiffraction.beyondHorizonLossDb(9_240.0, 1.0, 1.0), 1.0e-6);
		assertEquals(FresnelDiffraction.BEYOND_HORIZON_CAP_DB,
			FresnelDiffraction.beyondHorizonLossDb(1_000_000.0, 1.0, 1.0), 1.0e-6);
	}
}
