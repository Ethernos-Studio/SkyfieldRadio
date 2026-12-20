package skyfield.propagation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SkywaveTest {
	@Test
	void aboveMufIsUnsupported() {
		// 1000 km one hop, h=300 km => sin(alpha)=0.5145, MUF~9.72 MHz for foF2=5 MHz
		Skywave.Result result = Skywave.evaluate(15_000_000.0, 1_000_000.0, Skywave.Ionosphere.DAY);
		assertFalse(result.supported());
	}

	@Test
	void belowMufIsSupportedAndLossIsPositive() {
		Skywave.Result result = Skywave.evaluate(7_000_000.0, 1_000_000.0, Skywave.Ionosphere.DAY);
		assertTrue(result.supported());
		assertEquals(1, result.hops());
		assertTrue(result.mufHz() > 9_000_000.0);
		assertTrue(result.lossDb() > 100.0);
	}

	@Test
	void longPathUsesMultipleHopsAndNightAbsorptionIsLower() {
		Skywave.Result day = Skywave.evaluate(7_000_000.0, 5_000_000.0, Skywave.Ionosphere.DAY);
		Skywave.Result night = Skywave.evaluate(7_000_000.0, 5_000_000.0, Skywave.Ionosphere.NIGHT);
		assertEquals(2, day.hops());
		assertTrue(night.supported());
		assertTrue(night.lossDb() < day.lossDb() || !day.supported());
	}

	@Test
	void outOfBandOrImpossibleDistanceIsRejected() {
		assertFalse(Skywave.evaluate(145_500_000.0, 1_000_000.0, Skywave.Ionosphere.DAY).supported());
		assertFalse(Skywave.evaluate(7_000_000.0, 30_000_000.0, Skywave.Ionosphere.DAY).supported());
	}

	@Test
	void multiLayerProfileUsesLowerEAndF1LayersAboveF2Muf() {
		Skywave.Result result = Skywave.evaluate(12_000_000.0, 1_000_000.0, Skywave.Profile.DAY);
		assertTrue(result.supported());
		assertTrue(result.mufHz() > 12_000_000.0);
		assertTrue(result.hops() == 1);
	}

	@Test
	void multiLayerDayAbsorptionIsHigherThanNight() {
		Skywave.Result day = Skywave.evaluate(7_000_000.0, 1_000_000.0, Skywave.Profile.DAY);
		Skywave.Result night = Skywave.evaluate(7_000_000.0, 1_000_000.0, Skywave.Profile.NIGHT);
		assertTrue(day.supported() && night.supported());
		assertTrue(day.lossDb() > night.lossDb());
	}
}
