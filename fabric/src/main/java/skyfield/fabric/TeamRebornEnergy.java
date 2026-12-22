package skyfield.fabric;

/**
 * Developer-reference values for Team Reborn Energy. E is the API's abstract
 * energy unit, not a joule; one coal is 4,000 E and one plank is 750 E. These
 * references belong in documentation/tests, not in the player-facing tooltip.
 */
final class TeamRebornEnergy {
	public static final long COAL_E = 4_000L;
	public static final long PLANK_E = 750L;

	private TeamRebornEnergy() {
	}
}
