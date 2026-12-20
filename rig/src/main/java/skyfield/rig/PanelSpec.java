package skyfield.rig;

import java.util.List;

/**
 * Data-driven per-radio control surface. A renderer interprets the archetype
 * and rows/controls; radios never share a hard-coded Screen.
 */
public record PanelSpec(String id, Archetype archetype, int displayRows, int displayColumns, List<String> controls) {
	public enum Archetype {
		HANDHELD,
		MOBILE,
		BASE,
		SDR
	}

	public PanelSpec {
		if (archetype == null || displayRows < 1 || displayColumns < 1 || controls == null) {
			throw new IllegalArgumentException("invalid panel spec");
		}
		controls = List.copyOf(controls);
	}
}
