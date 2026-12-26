package skyfield.fabric;

import java.util.List;
import java.util.Set;
import skyfield.rig.Band;
import skyfield.rig.Mode;
import skyfield.rig.PanelSpec;
import skyfield.rig.RadioDefinition;

final class SkyfieldRadios {
	static final long TUNE_STEP_HZ = 12_500L;
	static final double[] POWERS = {5.0, 10.0};
	static final double[] F3_POWERS = {5.0, 10.0, 25.0, 50.0};
	static final List<Band> F3_BANDS = List.of(
		new Band("2 m", 144_000_000L, 148_000_000L),
		new Band("70 cm", 430_000_000L, 440_000_000L)
	);
	static final RadioDefinition VHF_HANDHELD = new RadioDefinition(
		"skyfield:vhf_handheld",
		"Skyfield™ F1-111",
		List.of(new Band("2 m", 144_000_000L, 148_000_000L)),
		Set.of(Mode.FM, Mode.NFM),
		10.0,
		new PanelSpec(
			"vhf-handheld",
			PanelSpec.Archetype.HANDHELD,
			2,
			16,
			List.of("VFO-", "VFO+", "MODE", "PWR", "PTT")
		),
		List.of(5.0, 10.0)
	);
	static final RadioDefinition VHF_HANDHELD_MO = new RadioDefinition(
		"skyfield:vhf_handheld_mo",
		"Skyfield™ F1-111M",
		List.of(new Band("2 m", 144_000_000L, 148_000_000L)),
		Set.of(Mode.FM, Mode.NFM),
		10.0,
		new PanelSpec(
			"vhf-handheld-mo",
			PanelSpec.Archetype.HANDHELD,
			2,
			16,
			List.of("VFO-", "VFO+", "MODE", "PWR", "PTT")
		),
		List.of(5.0, 10.0)
	);
	static final RadioDefinition F3_151 = new RadioDefinition(
		"skyfield:f3_151",
		"Skyfield™ F3-151",
		F3_BANDS,
		Set.of(Mode.FM, Mode.NFM),
		50.0,
		new PanelSpec("f3-151", PanelSpec.Archetype.BASE, 4, 16,
			List.of("RX-", "RX+", "TX-", "TX+", "MODE", "PWR", "PTT", "MIC")),
		List.of(5.0, 10.0, 25.0, 50.0)
	);
	static final RadioDefinition F3_151_E = new RadioDefinition(
		"skyfield:f3_151e",
		"Skyfield™ F3-151E",
		F3_BANDS,
		Set.of(Mode.FM, Mode.NFM),
		50.0,
		new PanelSpec("f3-151e", PanelSpec.Archetype.BASE, 4, 16,
			List.of("RX-", "RX+", "TX-", "TX+", "MODE", "PWR", "PTT", "MIC")),
		List.of(5.0, 10.0, 25.0, 50.0)
	);
	static final List<Band> HF_QRP_BANDS = List.of(
		new Band("40 m", 7_000_000L, 7_200_000L),
		new Band("20 m", 14_000_000L, 14_350_000L)
	);
	static final RadioDefinition F4_150 = new RadioDefinition(
		"skyfield:f4_150",
		"Skyfield™ F4-150",
		HF_QRP_BANDS,
		Set.of(Mode.USB, Mode.LSB, Mode.CW),
		5.0,
		new PanelSpec("f4-150", PanelSpec.Archetype.BASE, 4, 16,
			List.of("VFO-", "VFO+", "MODE", "PWR", "PTT", "MIC")),
		List.of(1.0, 2.5, 5.0)
	);
	static final List<Band> HF_BASE_BANDS = List.of(
		new Band("80 m", 3_500_000L, 4_000_000L),
		new Band("40 m", 7_000_000L, 7_300_000L),
		new Band("30 m", 10_100_000L, 10_150_000L),
		new Band("20 m", 14_000_000L, 14_350_000L),
		new Band("17 m", 18_068_000L, 18_168_000L),
		new Band("15 m", 21_000_000L, 21_450_000L),
		new Band("12 m", 24_890_000L, 24_990_000L),
		new Band("10 m", 28_000_000L, 29_700_000L)
	);
	static final RadioDefinition F4_112 = new RadioDefinition(
		"skyfield:f4_112",
		"Skyfield™ F4-112",
		HF_BASE_BANDS,
		Set.of(Mode.USB, Mode.LSB, Mode.CW, Mode.AM, Mode.FM),
		100.0,
		new PanelSpec("f4-112", PanelSpec.Archetype.BASE, 4, 16,
			List.of("RX-", "RX+", "TX-", "TX+", "MODE", "PWR", "PTT", "MIC")),
		List.of(10.0, 25.0, 50.0, 100.0)
	);

	private SkyfieldRadios() {
	}

	static double[] powers(RadioDefinition definition) {
		return definition.powerLevelsWatts().stream().mapToDouble(Double::doubleValue).toArray();
	}

	/** Team Reborn energy is an abstract E/t unit, not SI watts. This is our TRE calibration. */
	static final double PA_ENERGY_E_PER_RF_WATT_TICK = 1.5;

	static long paEnergyPerTick(RadioDefinition definition, double foldedPowerWatts) {
		return Math.max(1L, (long)Math.ceil(foldedPowerWatts * PA_ENERGY_E_PER_RF_WATT_TICK));
	}

	/** Sized from the radio's own maximum PA draw (two-tick usable buffer, at least 32 E). */
	static long bufferCapacity(RadioDefinition definition) {
		long maxDraw = paEnergyPerTick(definition, definition.maxPowerWatts());
		return Math.max(32L, maxDraw * 2L);
	}
}
