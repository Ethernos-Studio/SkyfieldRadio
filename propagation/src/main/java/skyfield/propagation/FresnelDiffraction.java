package skyfield.propagation;

/** Free-space loss, Fresnel parameter and ITU-R P.526 single-knife-edge loss. */
public final class FresnelDiffraction {
	public static final double SPEED_OF_LIGHT = 299_792_458.0;
	public static final double EFFECTIVE_EARTH_RADIUS_METERS = 6_371_000.0 * 4.0 / 3.0;

	private FresnelDiffraction() {
	}

	public static double freeSpaceLossDb(double distanceMeters, double frequencyHz) {
		if (!(distanceMeters > 0.0) || !(frequencyHz > 0.0)) {
			return 0.0;
		}
		return 20.0 * Math.log10(distanceMeters) + 20.0 * Math.log10(frequencyHz) - 147.55;
	}

	public static double wavelengthMeters(double frequencyHz) {
		return SPEED_OF_LIGHT / frequencyHz;
	}

	/**
	 * @param heightMeters obstacle height above the direct ray (positive = blocked)
	 * @param d1Meters distance from transmitter to the obstacle
	 * @param d2Meters distance from the obstacle to the receiver
	 */
	public static double fresnelParameter(double heightMeters, double d1Meters, double d2Meters, double wavelengthMeters) {
		if (!(d1Meters > 0.0) || !(d2Meters > 0.0) || !(wavelengthMeters > 0.0)) {
			return Double.NEGATIVE_INFINITY;
		}
		return heightMeters * Math.sqrt(2.0 * (d1Meters + d2Meters) / (wavelengthMeters * d1Meters * d2Meters));
	}

	/** ITU-R P.526 single knife-edge diffraction loss in dB. */
	public static double knifeEdgeLossDb(double v) {
		if (v <= -0.78) {
			return 0.0;
		}
		double a = Math.sqrt((v - 0.1) * (v - 0.1) + 1.0);
		return Math.max(0.0, 6.9 + 20.0 * Math.log10(a + v - 0.1));
	}

	/** Standard-refraction (k=4/3) radio horizon distance in metres. */
	public static double radioHorizonMeters(double h1Meters, double h2Meters) {
		return radioHorizonMeters(h1Meters, h2Meters, 4.0 / 3.0);
	}

	public static double radioHorizonMeters(double h1Meters, double h2Meters, double kFactor) {
		double earthRadiusMeters = 6_371_000.0 * kFactor;
		return (Math.sqrt(2.0 * earthRadiusMeters * Math.max(0.0, h1Meters))
			+ Math.sqrt(2.0 * earthRadiusMeters * Math.max(0.0, h2Meters)));
	}

}
