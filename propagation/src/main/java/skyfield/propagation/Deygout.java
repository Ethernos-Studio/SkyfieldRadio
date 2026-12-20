package skyfield.propagation;

import java.util.List;

/**
 * Recursive knife-edge diffraction over an arbitrary terrain profile
 * (Deygout-style construction). Heights are absolute Y; the caller includes
 * Earth-curvature bulge in the interior samples. The first dominant edge is
 * evaluated against the direct ray, then the two sub-paths are solved
 * recursively. This is the multiple-edge terrain solver; smooth-Earth
 * trans-horizon loss is handled separately by the caller.
 */
public final class Deygout {
	private Deygout() {
	}

	public record ProfilePoint(double distanceMeters, double heightMeters) {
	}

	public static double lossDb(List<ProfilePoint> profile, double frequencyHz) {
		if (profile.size() < 3 || !(frequencyHz > 0.0)) {
			return 0.0;
		}
		double wavelength = FresnelDiffraction.wavelengthMeters(frequencyHz);
		return recurse(profile, 0, profile.size() - 1, wavelength, 0);
	}

	private static double recurse(List<ProfilePoint> profile, int first, int last, double wavelength, int depth) {
		if (last - first < 2 || depth > 12) {
			return 0.0;
		}
		ProfilePoint a = profile.get(first);
		ProfilePoint b = profile.get(last);
		// Only terrain actually above the local straight ray is a knife edge.
		// Flat ground a little below the ray must not be treated as a ridge.
		double bestV = 0.0;
		int edge = -1;
		for (int i = first + 1; i < last; i++) {
			double v = fresnelV(profile, first, i, last, wavelength);
			if (v > bestV) {
				bestV = v;
				edge = i;
			}
		}
		if (edge < 0) {
			return 0.0;
		}
		return FresnelDiffraction.knifeEdgeLossDb(bestV)
			+ recurse(profile, first, edge, wavelength, depth + 1)
			+ recurse(profile, edge, last, wavelength, depth + 1);
	}

	private static double fresnelV(List<ProfilePoint> profile, int first, int mid, int last, double wavelength) {
		ProfilePoint a = profile.get(first);
		ProfilePoint b = profile.get(mid);
		ProfilePoint c = profile.get(last);
		double total = c.distanceMeters() - a.distanceMeters();
		double d1 = b.distanceMeters() - a.distanceMeters();
		double d2 = c.distanceMeters() - b.distanceMeters();
		if (!(total > 0.0) || !(d1 > 0.0) || !(d2 > 0.0)) {
			return Double.NEGATIVE_INFINITY;
		}
		double lineY = a.heightMeters() + (c.heightMeters() - a.heightMeters()) * (d1 / total);
		double obstruction = b.heightMeters() - lineY;
		return FresnelDiffraction.fresnelParameter(obstruction, d1, d2, wavelength);
	}
}
