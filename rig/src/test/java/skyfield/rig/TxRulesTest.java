package skyfield.rig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TxRulesTest {
	private static final RadioDefinition VHF = new RadioDefinition(
		"vhf-test", "VHF Test", List.of(new Band("2 m", 144_000_000L, 148_000_000L)), Set.of(Mode.FM, Mode.NFM),
		10.0, new PanelSpec("vhf-panel", PanelSpec.Archetype.HANDHELD, 2, 12, List.of("ptt", "vfo", "menu"))
	);

	private static TxRequest request(long hz, Mode mode, double w, boolean ant, double swr, boolean tuner, double avail) {
		return new TxRequest(VHF, hz, mode, w, ant, swr, tuner, avail, 0.5);
	}

	@Test
	void okWhenEverythingIsWithinLimits() {
		TxEvaluation e = TxRules.evaluate(request(145_500_000L, Mode.FM, 5.0, true, 3.0, false, 20.0));
		assertTrue(e.allowed());
		assertEquals(TxEvaluation.Code.OK, e.code());
	}

	@Test
	void outOfBandIsRejectedWithMeasuredFrequency() {
		TxEvaluation e = TxRules.evaluate(request(99_500_000L, Mode.FM, 5.0, true, 1.0, false, 20.0));
		assertFalse(e.allowed());
		assertEquals(TxEvaluation.Code.FREQUENCY_NOT_ALLOWED, e.code());
		assertEquals(99_500_000.0, e.measured(), 1e-6);
	}

	@Test
	void powerLimitAndUnsupportedModeHaveDistinctCodes() {
		assertEquals(TxEvaluation.Code.POWER_TOO_HIGH, TxRules.evaluate(request(145_500_000L, Mode.FM, 11.0, true, 1.0, false, 99.0)).code());
		assertEquals(TxEvaluation.Code.MODE_NOT_ALLOWED, TxRules.evaluate(request(145_500_000L, Mode.USB, 5.0, true, 1.0, false, 99.0)).code());
	}

	@Test
	void missingAntennaAndHighSwrAreDistinct() {
		assertEquals(TxEvaluation.Code.NO_ANTENNA, TxRules.evaluate(request(145_500_000L, Mode.FM, 5.0, false, 1.0, false, 99.0)).code());
		TxEvaluation swr = TxRules.evaluate(new TxRequest(
			new RadioDefinition(
				"hf-test", "HF Test", List.of(new Band("20 m", 14_000_000L, 14_350_000L)), Set.of(Mode.USB), 100.0,
				new PanelSpec("hf-panel", PanelSpec.Archetype.BASE, 4, 20, List.of("ptt", "vfo", "tuner"))
			),
			14_200_000L, Mode.USB, 50.0, true, 6.0, false, 1000.0, 0.5
		));
		assertEquals(TxEvaluation.Code.SWR_TOO_HIGH, swr.code());
		assertEquals(6.0, swr.measured(), 1e-9);
		assertEquals(5.0, swr.limit(), 1e-9);
	}

	@Test
	void mismatchBelowHardLimitIsAllowedForFoldback() {
		TxEvaluation e = TxRules.evaluate(new TxRequest(
			new RadioDefinition("hf-foldback", "HF Foldback", List.of(new Band("20 m", 14_000_000L, 14_350_000L)),
				Set.of(Mode.USB), 100.0, new PanelSpec("hf-panel", PanelSpec.Archetype.BASE, 4, 20, List.of("ptt"))),
			14_200_000L, Mode.USB, 100.0, true, 4.0, false, 1000.0, 0.5));
		assertTrue(e.allowed());
	}

	@Test
	void tunerMatchAllowsHighSwrAndEnergyCheckUsesEfficiency() {
		TxEvaluation hfOk = TxRules.evaluate(new TxRequest(
			new RadioDefinition(
				"hf-test", "HF Test", List.of(new Band("20 m", 14_000_000L, 14_350_000L)), Set.of(Mode.USB), 100.0,
				new PanelSpec("hf-panel", PanelSpec.Archetype.BASE, 4, 20, List.of("ptt", "vfo", "tuner"))
			),
			14_200_000L, Mode.USB, 50.0, true, 3.2, true, 1000.0, 0.5
		));
		assertTrue(hfOk.allowed());
		TxEvaluation noPower = TxRules.evaluate(request(145_500_000L, Mode.FM, 10.0, true, 1.0, false, 19.9));
		assertEquals(TxEvaluation.Code.NO_POWER, noPower.code());
		assertEquals(20.0, noPower.measured(), 1e-9);
	}
}
