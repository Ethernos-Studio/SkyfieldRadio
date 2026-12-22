package skyfield.fabric;

import java.util.Locale;

/**
 * Team Reborn Energy reference values. E is the API's abstract energy unit,
 * not a joule; one coal is 4,000 E and one plank is 750 E.
 */
final class TeamRebornEnergy {
	public static final long COAL_E = 4_000L;
	public static final long PLANK_E = 750L;

	private TeamRebornEnergy() {
	}

	static String equivalent(long energyE) {
		return String.format(Locale.ROOT, "≈ %.2f 个煤炭 / %.1f 个木板",
			energyE / (double)COAL_E, energyE / (double)PLANK_E);
	}
}
