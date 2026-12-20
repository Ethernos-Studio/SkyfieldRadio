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

	@Test
	void matchedLineInputStaysFiftyOhmsAndHasElectricalLength() {
		Coax.Impedance zin = Coax.inputImpedance(50.0, 0.0, 10.0, 145_000_000.0);
		assertEquals(50.0, zin.resistanceOhms(), 1.0e-6);
		assertEquals(0.0, zin.reactanceOhms(), 1.0e-6);
		assertTrue(Coax.electricalLengthRadians(10.0, 145_000_000.0) > 0.0);
	}

	@Test
	void inputSwrIsReducedByLineLossButMismatchStillExists() {
		assertEquals(3.0, Coax.inputSwr(3.0, 0.0), 1.0e-9);
		double withLoss = Coax.inputSwr(3.0, Coax.matchedLossDb(10.0, 145_000_000.0));
		assertTrue(withLoss > 1.0 && withLoss < 3.0);
		assertEquals(1.0, Coax.inputSwr(1.0, 1.2), 0.0);
	}
}
