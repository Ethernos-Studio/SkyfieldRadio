package skyfield.propagation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AtmosphereTest {
	@Test
	void standardProfileGivesAboutFourThirdsEffectiveEarthRadius() {
		Atmosphere standard = Atmosphere.STANDARD;
		assertEquals(1.333, standard.kFactorAt(0.0), 0.01);
		assertEquals(315.0, standard.refractivity(0.0), 1.0e-9);
		assertEquals(Math.exp(-1.0), standard.refractivity(8.0) / standard.refractivity(0.0), 0.01);
		assertEquals(-39.375, standard.gradientNPerKm(0.0), 1.0e-6);
		assertFalse(standard.surfaceDuctPresent());
	}

	@Test
	void strongSurfaceTrappingIsDetectedAsADuct() {
		// N decreases faster than the 157 N/km terrestrial gradient.
		Atmosphere duct = new Atmosphere(400.0, 2.0);
		assertTrue(duct.surfaceDuctPresent());
		assertTrue(duct.modifiedGradientNPerKm(0.0) < 0.0);
		assertTrue(duct.kFactorAt(0.0) < 0.0, "super-refractive duct gives a non-physical negative flat-Earth k");
	}
}
