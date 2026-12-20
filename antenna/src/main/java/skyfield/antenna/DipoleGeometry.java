package skyfield.antenna;

/**
 * A center-fed thin-wire half-wave dipole with a first-order series-resonance
 * feed model. The physical shortening factor 0.95 gives a resonant total length
 * of 0.475 wavelength. This is the starting geometry model; a MoM solver can
 * replace the feed-impedance approximation without changing callers.
 */
public final class DipoleGeometry {
	public static final double SPEED_OF_LIGHT = 299_792_458.0;
	public static final double HALF_WAVE_SHORTENING = 0.95;
	public static final double HALF_WAVE_IMPEDANCE_OHMS = 73.1;
	public static final double Q_FACTOR = 8.0;
	private static final double MATCH_IMPEDANCE_OHMS = 50.0;

	private final double lengthMeters;
	private final double wireRadiusMeters;

	public DipoleGeometry(double lengthMeters, double wireRadiusMeters) {
		if (!(lengthMeters > 0.0) || !(wireRadiusMeters > 0.0)) {
			throw new IllegalArgumentException("dipole length and wire radius must be positive");
		}
		this.lengthMeters = lengthMeters;
		this.wireRadiusMeters = wireRadiusMeters;
	}

	public double lengthMeters() {
		return this.lengthMeters;
	}

	public double wireRadiusMeters() {
		return this.wireRadiusMeters;
	}

	/** Frequency at which the shortened half-wave dipole is series-resonant. */
	public double resonantFrequencyHz() {
		return HALF_WAVE_SHORTENING * 0.5 * SPEED_OF_LIGHT / this.lengthMeters;
	}

	/** Feedpoint impedance R + jX in ohms, using the local series-resonance approximation. */
	public double resistanceOhms() {
		return HALF_WAVE_IMPEDANCE_OHMS;
	}

	public double reactanceOhms(double frequencyHz) {
		if (!(frequencyHz > 0.0)) {
			throw new IllegalArgumentException("frequency must be positive");
		}
		double ratio = frequencyHz / this.resonantFrequencyHz();
		return HALF_WAVE_IMPEDANCE_OHMS * Q_FACTOR * (ratio - 1.0 / ratio);
	}

	/** Voltage standing-wave ratio seen by an ideal 50 ohm feedline. */
	public double swr50(double frequencyHz) {
		double r = this.resistanceOhms();
		double x = this.reactanceOhms(frequencyHz);
		double rMinus = r - MATCH_IMPEDANCE_OHMS;
		double rPlus = r + MATCH_IMPEDANCE_OHMS;
		double gammaSquared = (rMinus * rMinus + x * x) / (rPlus * rPlus + x * x);
		double gamma = Math.sqrt(gammaSquared);
		return (1.0 + gamma) / Math.max(1.0e-12, 1.0 - gamma);
	}
}
