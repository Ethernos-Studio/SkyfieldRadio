package skyfield.propagation;

/**
 * Exponential tropospheric refractivity profile. Standard sea-level refractivity
 * 315 N-units and 8 km scale height give dN/dh ~ -39 N/km near the ground and
 * the usual k = 4/3 effective-Earth factor. Ducting is flagged when the
 * modified refractivity gradient dM/dh = dN/dh + 157 N/km becomes negative.
 */
public record Atmosphere(double surfaceRefractivity, double scaleHeightKm) {
	public static final Atmosphere STANDARD = new Atmosphere(315.0, 8.0);
	private static final double EARTH_RADIUS_KM = 6_371.0;
	private static final double MODIFIED_REFRACTIVITY_GRADIENT_N_KM = 157.0;

	public Atmosphere {
		if (!(surfaceRefractivity > 0.0) || !(scaleHeightKm > 0.0)) {
			throw new IllegalArgumentException("refractivity and scale height must be positive");
		}
	}

	public double refractivity(double heightKm) {
		return this.surfaceRefractivity * Math.exp(-Math.max(0.0, heightKm) / this.scaleHeightKm);
	}

	public double gradientNPerKm(double heightKm) {
		return -this.refractivity(heightKm) / this.scaleHeightKm;
	}

	public double modifiedRefractivity(double heightKm) {
		return this.refractivity(heightKm) + MODIFIED_REFRACTIVITY_GRADIENT_N_KM * heightKm;
	}

	public double modifiedGradientNPerKm(double heightKm) {
		return this.gradientNPerKm(heightKm) + MODIFIED_REFRACTIVITY_GRADIENT_N_KM;
	}

	/** Effective-Earth radius multiplier k at a given height above ground (km). */
	public double kFactorAt(double heightKm) {
		double denominator = 1.0 + EARTH_RADIUS_KM * this.gradientNPerKm(heightKm) * 1.0e-6;
		return 1.0 / denominator;
	}

	/** A surface duct begins where modified refractivity starts decreasing with height. */
	public boolean surfaceDuctPresent() {
		return this.modifiedGradientNPerKm(0.0) < 0.0;
	}
}
