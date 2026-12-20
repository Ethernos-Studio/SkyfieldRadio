package skyfield.propagation;

/**
 * Exponential tropospheric refractivity profile. Standard sea-level refractivity
 * 315 N-units and 8 km scale height give dN/dh ~ -39 N/km near the ground and
 * the usual k = 4/3 effective-Earth factor. Ducting is flagged when the
 * modified refractivity gradient dM/dh = dN/dh + 157 N/km becomes negative.
 */
public record Atmosphere(double surfaceRefractivity, double scaleHeightKm) {
	public static final Atmosphere STANDARD = new Atmosphere(315.0, 8.0);
	/** Temporary storm-driven surface-duct profile used to exercise duct propagation. */
	public static final Atmosphere STORM_DUCT = new Atmosphere(400.0, 2.0);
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

	/** Height where the modified refractivity minimum ends a surface duct (km). */
	public double surfaceDuctTopKm() {
		if (!this.surfaceDuctPresent()) {
			return 0.0;
		}
		// dM/dh = 0 at the duct top: (N0/H) exp(-h/H) = 157.
		return this.scaleHeightKm * Math.log(this.surfaceRefractivity
			/ (MODIFIED_REFRACTIVITY_GRADIENT_N_KM * this.scaleHeightKm));
	}

	/** Modified-refractivity deficit between the surface and the duct top (N-units). */
	public double surfaceDuctDeficitN() {
		if (!this.surfaceDuctPresent()) {
			return 0.0;
		}
		return this.modifiedRefractivity(0.0) - this.modifiedRefractivity(this.surfaceDuctTopKm());
	}

	/**
	 * Critical elevation angle of rays trapped in the surface duct:
	 * theta_c = sqrt(2 * deficit * 1e-6) radians from Snell's law in M units.
	 */
	public double surfaceDuctTrappingAngleRadians() {
		double deficit = this.surfaceDuctDeficitN();
		return deficit > 0.0 ? Math.sqrt(2.0 * deficit * 1.0e-6) : 0.0;
	}

	public boolean trapsRayAtElevation(double elevationRadians) {
		return this.surfaceDuctPresent()
			&& Math.abs(elevationRadians) <= this.surfaceDuctTrappingAngleRadians();
	}
}
