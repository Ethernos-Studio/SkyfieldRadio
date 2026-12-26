package skyfield.rig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class HfRadioDefinitionsTest {
	@Test
	void modelNamingAndPowerLevelsFollowTheCatalog() {
		RadioDefinition qrp = new RadioDefinition("skyfield:f4_150", "Skyfield™ F4-150",
			java.util.List.of(new Band("40 m", 7_000_000L, 7_200_000L), new Band("20 m", 14_000_000L, 14_350_000L)),
			java.util.Set.of(Mode.USB, Mode.LSB, Mode.CW), 5.0, new PanelSpec("f4-150", PanelSpec.Archetype.BASE, 4, 16, java.util.List.of("PTT")),
			java.util.List.of(1.0, 2.5, 5.0));
		assertEquals(5.0, qrp.maxPowerWatts(), 1e-9);
		assertEquals(java.util.List.of(1.0, 2.5, 5.0), qrp.powerLevelsWatts());
		assertTrue(qrp.supports(7_050_000L, Mode.USB));
		assertTrue(qrp.supports(14_100_000L, Mode.CW));
		assertFalse(qrp.supports(3_600_000L, Mode.LSB));
		assertFalse(qrp.supports(7_050_000L, Mode.FM));
		RadioDefinition base = new RadioDefinition("skyfield:f4_112", "Skyfield™ F4-112",
			java.util.List.of(new Band("80 m", 3_500_000L, 4_000_000L)), java.util.Set.of(Mode.USB, Mode.LSB, Mode.CW, Mode.AM, Mode.FM),
			100.0, new PanelSpec("f4-112", PanelSpec.Archetype.BASE, 4, 16, java.util.List.of("PTT")),
			java.util.List.of(10.0, 25.0, 50.0, 100.0));
		assertEquals(100.0, base.maxPowerWatts(), 1e-9);
		assertEquals(4, base.powerLevelsWatts().size());
	}
}
