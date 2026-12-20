package skyfield.core.rf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RfMathTest {
	@Test
	void mismatchLossMatchesReflectionCoefficient() {
		assertEquals(0.0, RfMath.mismatchLossDb(1.0), 1.0e-9);
		assertEquals(-10.0 * Math.log10(1.0 - 0.04), RfMath.mismatchLossDb(1.5), 1.0e-9);
		assertEquals(-10.0 * Math.log10(1.0 - Math.pow(2.0 / 3.0, 2)), RfMath.mismatchLossDb(5.0), 1.0e-9);
	}

	@Test
	void foldbackBeginsAboveOnePointFiveAndHasAFloor() {
		assertEquals(1.0, RfMath.swrFoldbackFactor(1.5), 0.0);
		assertEquals(0.5, RfMath.swrFoldbackFactor(3.0), 1.0e-9);
		assertEquals(0.25, RfMath.swrFoldbackFactor(100.0), 0.0);
		assertTrue(RfMath.swrFoldbackFactor(2.0) < RfMath.swrFoldbackFactor(1.6));
	}
}
