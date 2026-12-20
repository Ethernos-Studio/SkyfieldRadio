package skyfield.antenna;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HalfWaveDipoleTest {
	@Test
	void broadsideGainIsAboutTwoPointFifteenDbi() {
		assertEquals(2.15, HalfWaveDipole.gainDbi(1.0, 0.0, 0.0), 0.01);
		assertEquals(2.15, HalfWaveDipole.gainDbi(0.0, 0.0, -1.0), 0.01);
		assertEquals(HalfWaveDipole.MAX_GAIN_DBI, HalfWaveDipole.gainDbi(0.0, 0.0, 0.0), 1.0e-9);
	}

	@Test
	void patternIsOmnidirectionalAroundTheVerticalAxis() {
		assertEquals(HalfWaveDipole.gainDbi(1.0, 0.8, 0.0),
			HalfWaveDipole.gainDbi(0.6, 0.8, 0.8), 1.0e-9);
		assertEquals(HalfWaveDipole.gainDbi(1.0, 0.0, 0.0),
			HalfWaveDipole.gainDbi(-1.0, 0.0, 0.0), 1.0e-9);
		assertEquals(HalfWaveDipole.gainDbi(1.0, 0.0, 0.0),
			HalfWaveDipole.gainDbi(0.0, 0.0, 1.0), 1.0e-9);
	}

	@Test
	void elevationLowersGainAndAxisIsNull() {
		double broadside = HalfWaveDipole.gainDbi(1.0, 0.0, 0.0);
		double elevated = HalfWaveDipole.gainDbi(1.0, 1.0, 0.0);
		assertTrue(elevated < broadside, "45 degree elevation should be weaker than broadside");
		assertEquals(-120.0, HalfWaveDipole.gainDbi(0.0, 5.0, 0.0), 1.0e-9);
		assertTrue(HalfWaveDipole.gainDbi(1.0, 100.0, 0.0) < -30.0,
			"near-axis direction should be deeply attenuated");
	}

	@Test
	void reciprocalDirectionHasTheSameGain() {
		double forward = HalfWaveDipole.gainDbi(12.0, 3.0, -4.0);
		double backward = HalfWaveDipole.gainDbi(-12.0, -3.0, 4.0);
		assertEquals(forward, backward, 1.0e-9);
	}
}
