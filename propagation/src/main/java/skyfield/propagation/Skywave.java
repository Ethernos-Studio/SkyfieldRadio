package skyfield.propagation;

import java.util.List;

/**
 * HF skywave with multiple reflecting layers (E / F1 / F2) and D-region
 * absorption. Each layer is tested by the secant law at its virtual height;
 * the supported mode with the lowest path loss is selected. D absorption is
 * non-deviative: A = A0 * (3 MHz/f)^2 / sin(alpha), with the slant path through
 * the D layer lengthening at low elevation angles.
 *
 * The old single-layer Ionosphere record remains for API compatibility and is
 * mapped to a one-layer Profile.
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

	public record Layer(String name, double virtualHeightMeters, double criticalFrequencyHz, double reflectionLossDb) {
		public Layer {
			if (!(virtualHeightMeters > 0.0) || !(criticalFrequencyHz > 0.0) || reflectionLossDb < 0.0) {
				throw new IllegalArgumentException("invalid ionosphere layer");
			}
		}
	}

	/**
	 * @param dLayerAbsorptionDbAt3MHzAbsorption per-hop vertical D-region absorption at 3 MHz
	 */
	public record Profile(List<Layer> layers, double dLayerAbsorptionDbAt3MHz) {
		public static final Profile DAY = new Profile(List.of(
			new Layer("E", 110_000.0, 3_000_000.0, 1.0),
			new Layer("F1", 200_000.0, 4_500_000.0, 2.0),
			new Layer("F2", 300_000.0, 5_000_000.0, 4.0)
		), 10.0);
		public static final Profile NIGHT = new Profile(List.of(
			new Layer("E", 110_000.0, 2_000_000.0, 1.0),
			new Layer("F2", 320_000.0, 3_000_000.0, 4.0)
		), 2.0);

		public Profile {
			layers = List.copyOf(layers);
			if (layers.isEmpty() || dLayerAbsorptionDbAt3MHz < 0.0) {
				throw new IllegalArgumentException("invalid ionosphere profile");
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

	/** Backwards-compatible single-layer entry point. */
	public static Result evaluate(double frequencyHz, double distanceMeters, Ionosphere ionosphere) {
		Profile profile = new Profile(List.of(new Layer("F2", ionosphere.virtualHeightMeters(),
			ionosphere.foF2Hz(), 4.0)), ionosphere.absorptionDbAt3MHz());
		return evaluate(frequencyHz, distanceMeters, profile);
	}

	public static Result evaluate(double frequencyHz, double distanceMeters, Profile profile) {
		if (!(distanceMeters > 0.0) || frequencyHz < MIN_HF_HZ || frequencyHz > MAX_HF_HZ) {
			return Result.unsupported();
		}
		int hops = Math.max(1, (int)Math.ceil(distanceMeters / MAX_HOP_DISTANCE_METERS));
		if (hops > MAX_HOPS) {
			return Result.unsupported();
		}
		double hopDistance = distanceMeters / hops;
		double maxMuf = 0.0;
		double bestLoss = Double.POSITIVE_INFINITY;
		boolean supported = false;
		for (Layer layer : profile.layers()) {
			double height = layer.virtualHeightMeters();
			double slant = Math.sqrt(hopDistance * hopDistance + 4.0 * height * height);
			double sinAlpha = 2.0 * height / slant;
			double muf = layer.criticalFrequencyHz() / sinAlpha;
			maxMuf = Math.max(maxMuf, muf);
			if (frequencyHz > muf) {
				continue;
			}
			double absorption = profile.dLayerAbsorptionDbAt3MHz()
				* Math.pow(3_000_000.0 / frequencyHz, 2.0) / Math.max(0.05, sinAlpha) * hops;
			double loss = FresnelDiffraction.freeSpaceLossDb(hops * slant, frequencyHz)
				+ absorption + layer.reflectionLossDb() * hops;
			if (loss < bestLoss) {
				bestLoss = loss;
				supported = true;
			}
		}
		if (!supported) {
			return new Result(false, maxMuf, Double.POSITIVE_INFINITY, hops);
		}
		return new Result(true, maxMuf, bestLoss, hops);
	}
}
