package skyfield.rig;

import java.util.List;
import java.util.Set;

/**
 * Static properties of one radio model. PanelSpec is deliberately part of the
 * definition, not chosen by the UI layer.
 */
public record RadioDefinition(
	String id,
	String displayName,
	List<Band> bands,
	Set<Mode> modes,
	double maxPowerWatts,
	double receivePowerWatts,
	PanelSpec panel,
	List<Double> powerLevelsWatts
) {
	public RadioDefinition(String id, String displayName, List<Band> bands, Set<Mode> modes,
			double maxPowerWatts, PanelSpec panel) {
		this(id, displayName, bands, modes, maxPowerWatts, 0.5, panel, List.of(maxPowerWatts));
	}

	public RadioDefinition(String id, String displayName, List<Band> bands, Set<Mode> modes,
			double maxPowerWatts, double receivePowerWatts, PanelSpec panel) {
		this(id, displayName, bands, modes, maxPowerWatts, receivePowerWatts, panel, List.of(maxPowerWatts));
	}

	public RadioDefinition(String id, String displayName, List<Band> bands, Set<Mode> modes,
			double maxPowerWatts, PanelSpec panel, List<Double> powerLevelsWatts) {
		this(id, displayName, bands, modes, maxPowerWatts, 0.5, panel, powerLevelsWatts);
	}

	public RadioDefinition {
		bands = List.copyOf(bands);
		modes = Set.copyOf(modes);
		powerLevelsWatts = List.copyOf(powerLevelsWatts);
		if (id == null || id.isBlank() || displayName == null || panel == null) {
			throw new IllegalArgumentException("invalid radio definition");
		}
		if (!(maxPowerWatts > 0.0)) {
			throw new IllegalArgumentException("maxPowerWatts must be > 0");
		}
		if (!(receivePowerWatts > 0.0)) {
			throw new IllegalArgumentException("receivePowerWatts must be > 0");
		}
		if (powerLevelsWatts.isEmpty()) {
			throw new IllegalArgumentException("powerLevelsWatts must not be empty");
		}
		for (double watts : powerLevelsWatts) {
			if (!(watts > 0.0) || watts > maxPowerWatts + 1.0e-9) {
				throw new IllegalArgumentException("invalid power level " + watts + " for max " + maxPowerWatts);
			}
		}
	}

	public boolean supports(long hz, Mode mode) {
		return this.modes.contains(mode) && this.bands.stream().anyMatch(b -> b.contains(hz));
	}
}
