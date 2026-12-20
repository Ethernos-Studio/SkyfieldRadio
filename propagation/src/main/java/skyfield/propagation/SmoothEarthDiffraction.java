package skyfield.propagation;

/**
 * ITU-R P.526-13 smooth spherical-Earth diffraction (practical units).
 * Trans-horizon paths use the §3.1.1.2 first residue series; inside the radio
 * horizon the §3.2 modified-effective-Earth-radius interpolation is used, so
 * the result changes smoothly with antenna height instead of switching on/off.
 */
public final class SmoothEarthDiffraction {
	public static final double EFFECTIVE_EARTH_RADIUS_KM = 6_371.0 * 4.0 / 3.0;

	private SmoothEarthDiffraction() {
	}

	public static double lossDb(double distanceMeters, double frequencyHz, double h1Meters, double h2Meters) {
		return lossDb(distanceMeters, frequencyHz, h1Meters, h2Meters, 4.0 / 3.0);
	}

	public static double lossDb(double distanceMeters, double frequencyHz, double h1Meters, double h2Meters, double kFactor) {
		if (!(distanceMeters > 0.0) || !(frequencyHz > 0.0) || !(kFactor > 0.0)) {
			return 0.0;
		}
		double aeKm = 6_371.0 * kFactor;
		double horizon = FresnelDiffraction.radioHorizonMeters(h1Meters, h2Meters, kFactor);
		if (distanceMeters >= horizon) {
			return residueLossDb(distanceMeters, frequencyHz, h1Meters, h2Meters, aeKm);
		}

		// ITU-R P.526-13 §3.2: inside the horizon, find the minimum clearance
		// of the direct ray over the curved Earth, then interpolate between a
		// theoretical LOS radius aem and zero diffraction loss.
		double aeMeters = aeKm * 1000.0;
		double d = distanceMeters;
		double d1 = Math.clamp(d * 0.5 + aeMeters * (h2Meters - h1Meters) / d, 0.0, d);
		double d2 = d - d1;
		if (d1 <= 0.0 || d2 <= 0.0) {
			return 0.0;
		}
		double clearance = h1Meters + (h2Meters - h1Meters) * (d1 / d)
			- d1 * d2 / (2.0 * aeMeters);
		double wavelength = FresnelDiffraction.SPEED_OF_LIGHT / frequencyHz;
		double hReq = 0.552 * Math.sqrt(d1 * d2 * wavelength / d);
		if (hReq <= 0.0 || clearance >= hReq) {
			return 0.0;
		}
		double rootSum = Math.sqrt(Math.max(0.0, h1Meters)) + Math.sqrt(Math.max(0.0, h2Meters));
		if (rootSum <= 0.0) {
			return 0.0;
		}
		double aemKm = 0.5 * Math.pow(d / rootSum, 2.0) / 1000.0;
		if (!(aemKm > 0.0)) {
			return 0.0;
		}
		double ah = residueLossDb(d, frequencyHz, h1Meters, h2Meters, aemKm);
		if (ah <= 0.0) {
			return 0.0;
		}
		return Math.max(0.0, ah * (1.0 - clearance / hReq));
	}

	/** ITU-R P.526-13 §3.1.1.2 first-residue field strength for a given effective Earth radius. */
	private static double residueLossDb(double distanceMeters, double frequencyHz, double h1Meters,
			double h2Meters, double aeKm) {
		double dKm = distanceMeters / 1000.0;
		double fMHz = frequencyHz / 1_000_000.0;
		double beta = 1.0;
		double x = 2.188 * beta * Math.cbrt(fMHz) * dKm / Math.pow(aeKm, 2.0 / 3.0);
		if (!(x > 0.0)) {
			return 0.0;
		}
		double y1 = 9.575e-3 * beta * Math.pow(fMHz, 2.0 / 3.0) * h1Meters / Math.cbrt(aeKm);
		double y2 = 9.575e-3 * beta * Math.pow(fMHz, 2.0 / 3.0) * h2Meters / Math.cbrt(aeKm);
		double fx;
		if (x >= 1.6) {
			fx = 11.0 + Math.log10(x) - 17.6 * x;
		} else {
			fx = -20.0 * Math.log10(x) - 5.6488 * Math.pow(x, 1.425);
		}
		double fieldDb = fx + heightGainDb(beta * y1) + heightGainDb(beta * y2);
		return Math.max(0.0, -fieldDb);
	}

	static double heightGainDb(double b) {
		if (b <= 0.0) {
			return -120.0;
		}
		if (b > 2.0) {
			double root = Math.sqrt(b - 1.1);
			return 17.6 * root - 5.0 * Math.log10(b - 1.1) - 8.0;
		}
		return 20.0 * Math.log10(b + 0.1 * b * b * b);
	}
}
