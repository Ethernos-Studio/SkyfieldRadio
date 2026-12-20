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
}
