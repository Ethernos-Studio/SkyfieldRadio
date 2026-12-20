package skyfield.propagation;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GroundReflectionTest {
	private static final double F = 145_500_000.0;

	@Test
	void reflectedFractionIsBoundedAndRoughnessReducesIt() {
		double smooth = GroundReflection.reflectedPowerFraction(GroundReflection.GRASS, F, 0.05, 0.0);
		double rough = GroundReflection.reflectedPowerFraction(GroundReflection.GRASS, F, 0.05, 2.0);
		assertTrue(smooth >= 0.0 && smooth <= 1.0);
		assertTrue(rough < smooth);
	}

	@Test
	void incoherentGroundGainNeverExceedsThreeDb() {
		for (GroundReflection.Material material : new GroundReflection.Material[]{
			GroundReflection.WATER, GroundReflection.GRASS, GroundReflection.ROCK,
			GroundReflection.SAND, GroundReflection.ICE}) {
			double gain = GroundReflection.reflectionGainDb(material, F, 1000.0, 1.0, 1.0, 0.0);
			assertTrue(gain >= 0.0 && gain <= 3.01);
		}
	}
}
