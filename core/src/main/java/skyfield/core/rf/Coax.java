package skyfield.core.rf;

/**
 * First-order matched coaxial feedline model for the VHF prototype.
 * Loss is expressed in dB and scales with sqrt(frequency), with a placeholder
 * RG-58-class value of 0.12 dB/m at 145 MHz. This is deliberately simple so
 * the rest of the simulator can consume a stable loss number; a measured
 * cable catalogue can replace the constant later.
 */
public final class Coax {
	public static final double REFERENCE_FREQUENCY_HZ = 145_000_000.0;
	public static final double LOSS_DB_PER_METRE_AT_REFERENCE = 0.12;

	private Coax() {
	}

	public static double matchedLossDb(double lengthMetres, double frequencyHz) {
		if (!(lengthMetres > 0.0) || !(frequencyHz > 0.0)) {
			return 0.0;
		}
		return LOSS_DB_PER_METRE_AT_REFERENCE * lengthMetres * Math.sqrt(frequencyHz / REFERENCE_FREQUENCY_HZ);
	}

	public static double deliveredPowerWatts(double inputWatts, double lengthMetres, double frequencyHz) {
		if (!(inputWatts > 0.0)) {
			return 0.0;
		}
		return inputWatts * Math.pow(10.0, -matchedLossDb(lengthMetres, frequencyHz) / 10.0);
	}
}
