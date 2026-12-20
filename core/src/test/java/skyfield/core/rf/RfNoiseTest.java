package skyfield.core.rf;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RfNoiseTest {
	@Test
	void cityIsNoisierThanSuburbanAndRural() {
		double rural = RfNoise.externalNoiseDb(145_500_000.0, RfNoise.Environment.RURAL);
		double suburban = RfNoise.externalNoiseDb(145_500_000.0, RfNoise.Environment.SUBURBAN);
		double city = RfNoise.externalNoiseDb(145_500_000.0, RfNoise.Environment.CITY);
		assertTrue(rural < suburban && suburban < city);
	}

	@Test
	void manMadeNoiseFallsWithFrequency() {
		assertTrue(RfNoise.manMadeNoiseDb(3_000_000.0, RfNoise.Environment.RURAL)
			> RfNoise.manMadeNoiseDb(145_500_000.0, RfNoise.Environment.RURAL));
	}

	@Test
	void naturalFloorAddsToManMadeNoise() {
		double man = RfNoise.manMadeNoiseDb(145_500_000.0, RfNoise.Environment.RURAL);
		double all = RfNoise.externalNoiseDb(145_500_000.0, RfNoise.Environment.RURAL);
		assertTrue(all > man);
	}
}
