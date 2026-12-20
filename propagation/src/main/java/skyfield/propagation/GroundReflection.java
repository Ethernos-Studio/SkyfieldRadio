package skyfield.propagation;

/**
 * Fresnel ground reflection for vertical polarization (the polarization of the
 * vertical whip/dipole). It returns the reflected power fraction relative to
 * the direct ray; the receiver uses 10 log10(1 + fraction) as an incoherent
 * power-sum ground-reflection gain. Roughness attenuates the coherent bounce.
 */
public final class GroundReflection {
	public static final double EPSILON_0 = 8.8541878128e-12;
	public static final Material WATER = new Material(80.0, 5.0);
	public static final Material GRASS = new Material(15.0, 0.01);
	public static final Material ROCK = new Material(7.0, 0.001);
	public static final Material SAND = new Material(3.0, 0.001);
	public static final Material ICE = new Material(3.2, 1.0e-5);

	public record Material(double relativePermittivity, double conductivitySPerM) {
	}

	private GroundReflection() {
	}

	public static double reflectedPowerFraction(Material material, double frequencyHz,
			double grazingAngleRadians, double roughnessMeters) {
		if (!(frequencyHz > 0.0)) {
			return 0.0;
		}
		double epsR = material.relativePermittivity();
		double epsI = material.conductivitySPerM() / (2.0 * Math.PI * frequencyHz * EPSILON_0);
		double sin = Math.max(1.0e-6, Math.abs(Math.sin(grazingAngleRadians)));
		double cos = Math.abs(Math.cos(grazingAngleRadians));
		// Complex epsilon = epsR - j epsI.
		double a = epsR - cos * cos;
		double b = -epsI;
		double magnitude = Math.hypot(a, b);
		double sqrtRe = Math.sqrt(Math.max(0.0, (magnitude + a) * 0.5));
		double sqrtIm = Math.signum(b) * Math.sqrt(Math.max(0.0, (magnitude - a) * 0.5));
		// (eps - cos^2 theta)^0.5
		double nRe = epsR * sin - sqrtRe;
		double nIm = -epsI * sin - sqrtIm;
		double dRe = epsR * sin + sqrtRe;
		double dIm = -epsI * sin + sqrtIm;
		double den = dRe * dRe + dIm * dIm;
		double gammaRe = (nRe * dRe + nIm * dIm) / den;
		double gammaIm = (nIm * dRe - nRe * dIm) / den;
		double gamma = Math.hypot(gammaRe, gammaIm);
		double wavelength = FresnelDiffraction.SPEED_OF_LIGHT / frequencyHz;
		double roughness = Math.exp(-2.0 * Math.pow(2.0 * Math.PI * roughnessMeters * sin / wavelength, 2.0));
		double rho = Math.clamp(gamma * roughness, 0.0, 0.999999);
		return rho * rho;
	}

	/** Incoherent power-sum gain: 0 to 3 dB. */
	public static double reflectionGainDb(Material material, double frequencyHz, double distanceMeters,
			double height1Meters, double height2Meters, double roughnessMeters) {
		if (!(distanceMeters > 0.0)) {
			return 0.0;
		}
		double grazing = Math.atan2(height1Meters + height2Meters, distanceMeters);
		double reflected = reflectedPowerFraction(material, frequencyHz, grazing, roughnessMeters);
		return 10.0 * Math.log10(1.0 + reflected);
	}
}
