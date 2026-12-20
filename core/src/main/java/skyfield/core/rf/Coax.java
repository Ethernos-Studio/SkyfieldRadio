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
	public static final double CHARACTERISTIC_IMPEDANCE_OHMS = 50.0;
	public static final double VELOCITY_FACTOR = 0.66;
	public static final double SPEED_OF_LIGHT = 299_792_458.0;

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

	/** One-way electrical length of a line in radians (beta * length). */
	public static double electricalLengthRadians(double lengthMetres, double frequencyHz) {
		if (!(lengthMetres > 0.0) || !(frequencyHz > 0.0)) {
			return 0.0;
		}
		return 2.0 * Math.PI * frequencyHz * lengthMetres / (SPEED_OF_LIGHT * VELOCITY_FACTOR);
	}

	/** VSWR visible at the transmitter end after two-way feedline attenuation. */
	public static double inputSwr(double loadSwr, double matchedLossDb) {
		if (!(loadSwr > 1.0)) {
			return 1.0;
		}
		double gammaLoad = (loadSwr - 1.0) / (loadSwr + 1.0);
		double gammaIn = gammaLoad * Math.pow(10.0, -Math.max(0.0, matchedLossDb) / 10.0);
		return (1.0 + gammaIn) / Math.max(1.0e-12, 1.0 - gammaIn);
	}

	public record Impedance(double resistanceOhms, double reactanceOhms) {
	}

	/**
	 * Lossy transmission-line input impedance for a load R+jX. gamma is the
	 * complex propagation constant alpha+j*beta; only beta and matched
	 * attenuation are needed here.
	 */
	public static Impedance inputImpedance(double loadR, double loadX, double lengthMetres, double frequencyHz) {
		if (!(lengthMetres > 0.0) || !(frequencyHz > 0.0)) {
			return new Impedance(loadR, loadX);
		}
		double z0 = CHARACTERISTIC_IMPEDANCE_OHMS;
		double dR = loadR - z0;
		double dX = loadX;
		double sR = loadR + z0;
		double gammaDen = sR * sR + dX * dX;
		double gR = (dR * sR + dX * dX) / gammaDen;
		double gX = (dX * sR - dR * dX) / gammaDen;
		double alpha = matchedLossDb(lengthMetres, frequencyHz) / 8.685889638 / lengthMetres;
		double e2 = Math.exp(-2.0 * alpha * lengthMetres);
		double beta = electricalLengthRadians(lengthMetres, frequencyHz);
		double cos = Math.cos(-2.0 * beta);
		double sin = Math.sin(-2.0 * beta);
		double inR = gR * cos - gX * sin;
		double inX = gR * sin + gX * cos;
		inR *= e2;
		inX *= e2;
		double numR = 1.0 + inR;
		double numX = inX;
		double denR = 1.0 - inR;
		double denX = -inX;
		double den = denR * denR + denX * denX;
		return new Impedance(z0 * (numR * denR + numX * denX) / den,
			z0 * (numX * denR - numR * denX) / den);
	}

	public static double inputSwrFromImpedance(double resistanceOhms, double reactanceOhms) {
		double z0 = CHARACTERISTIC_IMPEDANCE_OHMS;
		double dr = resistanceOhms - z0;
		double dx = reactanceOhms;
		double sr = resistanceOhms + z0;
		double gamma = Math.sqrt((dr * dr + dx * dx) / (sr * sr + dx * dx));
		return (1.0 + gamma) / Math.max(1.0e-12, 1.0 - gamma);
	}
}
