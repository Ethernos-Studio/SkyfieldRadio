package skyfield.propagation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SmoothEarthDiffractionTest {
	private static final double F = 145_500_000.0;

	@Test
	void highAntennasWithEnoughFresnelClearanceHaveNoSmoothEarthLoss() {
		assertEquals(0.0, SmoothEarthDiffraction.lossDb(1000.0, F, 100.0, 100.0), 0.0);
	}

	@Test
	void lowAntennasInsideHorizonUseSection32Interpolation() {
		double loss = SmoothEarthDiffraction.lossDb(1000.0, F, 1.0, 1.0);
		assertTrue(loss > 0.0, "blocked Fresnel clearance must interpolate a diffraction loss");
		assertTrue(loss < 90.0);
	}

	@Test
	void beyondHorizonLossGrowsAndBecomesVeryLargeAtHundredKilometres() {
		double atTenKm = SmoothEarthDiffraction.lossDb(10_000.0, F, 0.5, 0.5);
		double atHundredKm = SmoothEarthDiffraction.lossDb(100_000.0, F, 0.5, 0.5);
		assertTrue(atTenKm > 40.0);
		assertTrue(atHundredKm > atTenKm);
		assertTrue(atHundredKm > 80.0);
	}

	@Test
	void higherAntennasNeedLessDiffractionLoss() {
		double low = SmoothEarthDiffraction.lossDb(20_000.0, F, 0.5, 0.5);
		double high = SmoothEarthDiffraction.lossDb(20_000.0, F, 10.0, 10.0);
		assertTrue(high < low);
	}

	@Test
	void heightGainFormulaUsesTheP526PiecewiseCurve() {
		assertEquals(20.0 * Math.log10(1.0 + 0.1), SmoothEarthDiffraction.heightGainDb(1.0), 1.0e-9);
		double b = 4.0;
		assertEquals(17.6 * Math.sqrt(2.9) - 5.0 * Math.log10(2.9) - 8.0,
			SmoothEarthDiffraction.heightGainDb(b), 1.0e-9);
	}
}
