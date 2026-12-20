package skyfield.propagation;

/**
 * Simplified HF single/multi-hop skywave model. A thin reflecting F2 layer at
 * virtual height h gives elevation angle sin(alpha) = 2h / sqrt(d^2 + (2h)^2)
 * for one hop; the secant law gives MUF = foF2 / sin(alpha). D-region
 * absorption is an explicit empirical term, stronger at lower frequencies.
 */
public final class Skywave {
	public static final long MIN_HF_HZ = 1_500_000L;
	public static final long MAX_HF_HZ = 30_000_000L;
	public static final double MAX_HOP_DISTANCE_METERS = 4_000_000.0;
	public static final int MAX_HOPS = 5;

	public record Ionosphere(double foF2Hz, double virtualHeightMeters, double absorptionDbAt3MHz) {
		public static final Ionosphere DAY = new Ionosphere(5_000_000.0, 300_000.0, 10.0);
		public static final Ionosphere NIGHT = new Ionosphere(2_500_000.0, 320_000.0, 2.0);

		public Ionosphere {
			if (!(foF2Hz > 0.0) || !(virtualHeightMeters > 0.0) || absorptionDbAt3MHz < 0.0) {
				throw new IllegalArgumentException("invalid ionosphere parameters");
			}
		}
	}

	public record Result(boolean supported, double mufHz, double lossDb, int hops) {
		public static Result unsupported() {
			return new Result(false, 0.0, Double.POSITIVE_INFINITY, 0);
		}
	}

	private Skywave() {
	}

	public static Result evaluate(double frequencyHz, double distanceMeters, Ionosphere ionosphere) {
		if (!(distanceMeters > 0.0) || frequencyHz < MIN_HF_HZ || frequencyHz > MAX_HF_HZ) {
			return Result.unsupported();
		}
		int hops = Math.max(1, (int)Math.ceil(distanceMeters / MAX_HOP_DISTANCE_METERS));
		if (hops > MAX_HOPS) {
			return Result.unsupported();
		}
		double hopDistance = distanceMeters / hops;
		double height = ionosphere.virtualHeightMeters();
		double slant = Math.sqrt(hopDistance * hopDistance + 4.0 * height * height);
		double sinAlpha = 2.0 * height / slant;
		double mufHz = ionosphere.foF2Hz() / sinAlpha;
		if (frequencyHz > mufHz) {
			return Result.unsupported();
		}
		// Absorbed D-layer loss falls roughly as 1/f^2; add one ground/ionosphere reflection loss per hop.
		double absorptionDb = ionosphere.absorptionDbAt3MHz() * (3_000_000.0 / frequencyHz) * (3_000_000.0 / frequencyHz);
		double reflectionDb = 4.0 * hops;
		double lossDb = FresnelDiffraction.freeSpaceLossDb(hops * slant, frequencyHz) + absorptionDb + reflectionDb;
		return new Result(true, mufHz, lossDb, hops);
	}
}
