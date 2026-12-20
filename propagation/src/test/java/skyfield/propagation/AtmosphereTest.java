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

	@Test
	void surfaceDuctGeometryGivesFiniteDepthDeficitAndTrappingAngle() {
		Atmosphere duct = new Atmosphere(400.0, 2.0);
		double top = duct.surfaceDuctTopKm();
		assertEquals(2.0 * Math.log(400.0 / 314.0), top, 1.0e-9);
		assertTrue(top > 0.0 && top < 0.6);
		double deficit = duct.surfaceDuctDeficitN();
		assertTrue(deficit > 0.0);
		double angle = duct.surfaceDuctTrappingAngleRadians();
		assertEquals(Math.sqrt(2.0 * deficit * 1.0e-6), angle, 1.0e-12);
		assertTrue(duct.trapsRayAtElevation(angle * 0.5));
		assertFalse(duct.trapsRayAtElevation(angle * 2.0 + 0.001));
		assertFalse(Atmosphere.STANDARD.trapsRayAtElevation(0.0));
	}

	@Test
	void stormProfileIsASurfaceDuct() {
		assertTrue(Atmosphere.STORM_DUCT.surfaceDuctPresent());
		assertTrue(Atmosphere.STORM_DUCT.trapsRayAtElevation(0.0));
		assertFalse(Atmosphere.STANDARD.surfaceDuctPresent());
	}
}
