package skyfield.propagation;

/**
 * ITU-R P.526-13 §3.1.1.2 first-residue smooth spherical-Earth diffraction
 * (practical units), for the vertical-polarized β = 1 case used by the
 * vertical whips. Additional loss relative to free space is
 * -(F(X) + G(βY1) + G(βY2)) dB beyond the k=4/3 radio horizon.
 */
public final class SmoothEarthDiffraction {
	public static final double EFFECTIVE_EARTH_RADIUS_KM = 6_371.0 * 4.0 / 3.0;

	private SmoothEarthDiffraction() {
	}

	public static double lossDb(double distanceMeters, double frequencyHz, double h1Meters, double h2Meters) {
		return lossDb(distanceMeters, frequencyHz, h1Meters, h2Meters, 4.0 / 3.0);
	}

	public static double lossDb(double distanceMeters, double frequencyHz, double h1Meters, double h2Meters, double kFactor) {
		if (!(distanceMeters > 0.0) || !(frequencyHz > 0.0)) {
			return 0.0;
		}
		double horizon = FresnelDiffraction.radioHorizonMeters(h1Meters, h2Meters, kFactor);
		// Blend the residue-series result over the horizon transition. The
		// hard 0/full-loss gate jumped by tens of dB when a handheld moved up or
		// down a few blocks. This is a first-order interpolation; the full
		// ITU-R P.526 §3.2 modified-radius method can replace it later.
		double fade = Math.clamp((distanceMeters / horizon - 0.75) / 0.35, 0.0, 1.0);
		if (fade <= 0.0) {
			return 0.0;
		}
		double dKm = distanceMeters / 1000.0;
		double fMHz = frequencyHz / 1_000_000.0;
		double ae = 6_371.0 * kFactor;
		double beta = 1.0;
		double x = 2.188 * beta * Math.cbrt(fMHz) * dKm / Math.pow(ae, 2.0 / 3.0);
		double y1 = 9.575e-3 * beta * Math.pow(fMHz, 2.0 / 3.0) * h1Meters / Math.cbrt(ae);
		double y2 = 9.575e-3 * beta * Math.pow(fMHz, 2.0 / 3.0) * h2Meters / Math.cbrt(ae);
		double fx;
		if (x >= 1.6) {
			fx = 11.0 + Math.log10(x) - 17.6 * x;
		} else {
			fx = -20.0 * Math.log10(x) - 5.6488 * Math.pow(x, 1.425);
		}
		double fieldDb = fx + heightGainDb(beta * y1) + heightGainDb(beta * y2);
		return Math.max(0.0, -fieldDb) * fade;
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
