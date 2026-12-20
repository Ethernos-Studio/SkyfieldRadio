package skyfield.core.rf;

/**
 * Power / dB / noise-floor conversions. Baseband amplitudes in this project
 * follow the convention that a unit-amplitude complex envelope has 0 dBm
 * (10*log10(mean(|z|^2))), which keeps the DSP core independent from any
 * Minecraft-specific power unit.
 */
public final class RfMath {
	private RfMath() {
	}

	public static double dbmToWatts(double dbm) {
		return Math.pow(10.0, dbm / 10.0) / 1000.0;
	}

	public static double wattsToDbm(double watts) {
		return 10.0 * Math.log10(Math.max(watts, 1e-30) * 1000.0);
	}

	public static double thermalNoiseDbm(double bandwidthHz, double noiseFigureDb) {
		return -174.0 + 10.0 * Math.log10(Math.max(bandwidthHz, 1.0)) + noiseFigureDb;
	}

	public static double noiseFloorDbm(double bandwidthHz, double noiseFigureDb, double externalNoiseDb) {
		return thermalNoiseDbm(bandwidthHz, noiseFigureDb) + externalNoiseDb;
	}

	public static double complexPowerDbm(double meanComplexPower) {
		return 10.0 * Math.log10(Math.max(meanComplexPower, 1e-300));
	}

	public static double amplitudeForComplexPowerDbm(double dbm) {
		return Math.pow(10.0, dbm / 20.0);
	}

	/** Reflection coefficient magnitude from a 50-ohm VSWR reading. */
	public static double reflectionCoefficient(double swr) {
		if (!(swr > 1.0)) {
			return 0.0;
		}
		return (swr - 1.0) / (swr + 1.0);
	}

	/** Additional loss caused by mismatch: -10 log10(1 - |Gamma|^2). */
	public static double mismatchLossDb(double swr) {
		double gamma = reflectionCoefficient(swr);
		return -10.0 * Math.log10(Math.max(1.0E-12, 1.0 - gamma * gamma));
	}

	/**
	 * PA foldback protection: a high VSWR reduces the requested PA output
	 * (never below 25% of the requested setting). This is in addition to the
	 * physical mismatch loss; 1.5:1 is the first point where foldback starts.
	 */
	public static double swrFoldbackFactor(double swr) {
		if (!(swr > 1.5)) {
			return 1.0;
		}
		return Math.clamp(1.5 / swr, 0.25, 1.0);
	}
}
