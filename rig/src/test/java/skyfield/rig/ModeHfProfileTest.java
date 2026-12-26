package skyfield.rig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class ModeHfProfileTest {
	@Test void hfModesUseNarrowIfAndFineTuning() {
		assertEquals(2_400.0, Mode.USB.ifBandwidthHz(), 0.001);
		assertEquals(2_400.0, Mode.LSB.ifBandwidthHz(), 0.001);
		assertEquals(500.0, Mode.CW.ifBandwidthHz(), 0.001);
		assertEquals(9_000.0, Mode.AM.ifBandwidthHz(), 0.001);
		assertEquals(100L, Mode.USB.tuneStepHz());
		assertEquals(10L, Mode.CW.tuneStepHz());
		assertEquals(1_000L, Mode.AM.tuneStepHz());
		assertEquals(12_500L, Mode.FM.tuneStepHz());
		assertTrue(Mode.USB.isSingleSideband());
	}
}
