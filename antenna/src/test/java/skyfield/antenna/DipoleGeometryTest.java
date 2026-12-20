package skyfield.antenna;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DipoleGeometryTest {
	@Test
	void resonantLengthIsAboutHalfWavelengthShortenedByEndEffect() {
		DipoleGeometry oneMeter = new DipoleGeometry(1.0, 0.001);
		assertEquals(0.475 * DipoleGeometry.SPEED_OF_LIGHT, oneMeter.resonantFrequencyHz(), 1.0e-3);
		assertEquals(1.0 / 0.475, 299_792_458.0 / oneMeter.resonantFrequencyHz(), 1.0e-6);
	}

	@Test
	void fiftyOhmSwrIsMinimalAtResonanceAndRisesWhenDetuned() {
		DipoleGeometry dipole = new DipoleGeometry(0.9786, 0.001);
		double f0 = dipole.resonantFrequencyHz();
		double atResonance = dipole.swr50(f0);
		assertEquals(73.1 / 50.0, atResonance, 1.0e-6);
		assertTrue(dipole.swr50(f0 * 1.05) > atResonance);
		assertTrue(dipole.swr50(f0 * 0.95) > atResonance);
		assertTrue(dipole.swr50(f0 * 1.05) < dipole.swr50(f0 * 1.20));
	}

	@Test
	void invalidGeometryIsRejected() {
		assertThrows(IllegalArgumentException.class, () -> new DipoleGeometry(0.0, 0.001));
		assertThrows(IllegalArgumentException.class, () -> new DipoleGeometry(1.0, -0.001));
	}
}
