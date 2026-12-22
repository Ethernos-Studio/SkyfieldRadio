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
		)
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
		)
	);

	private SkyfieldRadios() {
	}
}
