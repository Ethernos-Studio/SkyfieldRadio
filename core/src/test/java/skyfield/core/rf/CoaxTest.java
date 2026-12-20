package skyfield.core.rf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class CoaxTest {
	@Test
	void zeroLengthAndInvalidFrequencyHaveNoLoss() {
		assertEquals(0.0, Coax.matchedLossDb(0.0, 145_000_000.0));
		assertEquals(0.0, Coax.matchedLossDb(-5.0, 145_000_000.0));
		assertEquals(0.0, Coax.matchedLossDb(10.0, 0.0));
	}

	@Test
	void tenMetresAt145MHzIsOnePointTwoDb() {
		assertEquals(1.2, Coax.matchedLossDb(10.0, 145_000_000.0), 1.0e-9);
	}

	@Test
	void lossScalesWithLengthAndRootFrequency() {
		assertEquals(0.6, Coax.matchedLossDb(5.0, 145_000_000.0), 1.0e-9);
		assertTrue(Coax.matchedLossDb(10.0, 290_000_000.0) > Coax.matchedLossDb(10.0, 145_000_000.0));
	}

	@Test
	void deliveredPowerDropsByLossDb() {
		double delivered = Coax.deliveredPowerWatts(10.0, 10.0, 145_000_000.0);
		assertEquals(10.0 * Math.pow(10.0, -1.2 / 10.0), delivered, 1.0e-9);
		assertEquals(7.58577575, delivered, 1.0e-6);
	}
}
