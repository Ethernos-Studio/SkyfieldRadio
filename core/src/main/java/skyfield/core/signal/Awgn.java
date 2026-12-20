package skyfield.core.signal;

import java.util.Random;

/** Deterministic additive white Gaussian noise for tests and calibration. */
public final class Awgn {
	private Awgn() {
	}

	/**
	 * Adds complex noise with mean power {@code noisePower} (E|n|^2) in place.
	 */
	public static void add(Complex[] samples, double noisePower, long seed) {
		Random random = new Random(seed);
		double sigma = Math.sqrt(Math.max(noisePower, 0.0) / 2.0);
		for (int i = 0; i < samples.length; i++) {
			samples[i] = new Complex(
				samples[i].re() + random.nextGaussian() * sigma,
				samples[i].im() + random.nextGaussian() * sigma
			);
		}
	}
}
