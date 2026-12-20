package skyfield.core.rf;

/**
 * ITU-R P.372 median man-made noise figures modified for Skyfield's
 * environment categories, plus a small VHF natural-noise floor.
 * F_am = c - d log10(f_MHz) dB above kT0B (valid 0.3-250 MHz).
 */
public final class RfNoise {
	private static final double D = 27.7;

	public enum Environment {
		RURAL(67.2), SUBURBAN(72.5), CITY(76.8);
		private final double c;

		Environment(double c) {
			this.c = c;
		}
	}

	private RfNoise() {
	}

	public static double manMadeNoiseDb(double frequencyHz, Environment environment) {
		double fMHz = Math.clamp(frequencyHz / 1_000_000.0, 0.3, 250.0);
		return environment.c - D * Math.log10(fMHz);
	}

	public static double naturalNoiseDb(double frequencyHz) {
		// Approximate galactic + atmospheric median floor around the VHF band.
		double fMHz = frequencyHz / 1_000_000.0;
		if (fMHz >= 30.0 && fMHz <= 300.0) {
			return 3.0;
		}
		return fMHz < 30.0 ? 2.0 : 0.0;
	}

	public static double externalNoiseDb(double frequencyHz, Environment environment) {
		double man = manMadeNoiseDb(frequencyHz, environment);
		double natural = naturalNoiseDb(frequencyHz);
		return 10.0 * Math.log10(Math.pow(10.0, man / 10.0) + Math.pow(10.0, natural / 10.0));
	}
}
