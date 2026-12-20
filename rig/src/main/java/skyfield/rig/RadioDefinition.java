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
	PanelSpec panel
) {
	public RadioDefinition {
		bands = List.copyOf(bands);
		modes = Set.copyOf(modes);
		if (id == null || id.isBlank() || displayName == null || panel == null) {
			throw new IllegalArgumentException("invalid radio definition");
		}
		if (!(maxPowerWatts > 0.0)) {
			throw new IllegalArgumentException("maxPowerWatts must be > 0");
		}
	}

	public boolean supports(long hz, Mode mode) {
		return this.modes.contains(mode) && this.bands.stream().anyMatch(b -> b.contains(hz));
	}
}
