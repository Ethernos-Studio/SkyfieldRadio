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

	private SkyfieldRadios() {
	}

	static double[] powers(RadioDefinition definition) {
		return definition.powerLevelsWatts().stream().mapToDouble(Double::doubleValue).toArray();
	}
}
