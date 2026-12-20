package skyfield.core.signal;

/**
 * Radix-2 Cooley-Tukey FFT for the baseband simulator. This exists so the
 * spectrum/waterfall is computed from the same complex samples as the audio
 * path, not from a list of station metadata.
 */
public final class Fft {
	private Fft() {
	}

	/**
	 * In-place positive-exponent FFT (X[k] = sum x[n] * exp(+j*2*pi*k*n/N)).
	 * The input length must be a power of two.
	 */
	public static void transform(Complex[] values) {
		int n = values.length;
		if (n == 0 || (n & (n - 1)) != 0) {
			throw new IllegalArgumentException("FFT length must be a power of two");
		}

		int j = 0;
		for (int i = 1; i < n; i++) {
			int bit = n >> 1;
			while ((j & bit) != 0) {
				j ^= bit;
				bit >>= 1;
			}
			j ^= bit;
			if (i < j) {
				Complex tmp = values[i];
				values[i] = values[j];
				values[j] = tmp;
			}
		}

		for (int len = 2; len <= n; len <<= 1) {
			double angle = 2.0 * Math.PI / len;
			for (int i = 0; i < n; i += len) {
				for (int k = 0; k < len / 2; k++) {
					Complex w = Complex.expJ(angle * k);
					Complex u = values[i + k];
					Complex v = values[i + k + len / 2].multiply(w);
					values[i + k] = u.add(v);
					values[i + k + len / 2] = u.subtract(v);
				}
			}
		}
	}

	/**
	 * One-sided power spectrum in dB relative to full scale (0 dB = a unit
	 * amplitude sine on both sides). Useful for spectrum/waterfall rendering and
	 * for calibration tests.
	 */
	public static double[] powerSpectrumDb(double[] realSamples) {
		Complex[] values = new Complex[realSamples.length];
		for (int i = 0; i < realSamples.length; i++) {
			values[i] = new Complex(realSamples[i], 0.0);
		}
		transform(values);
		int bins = realSamples.length / 2 + 1;
		double[] out = new double[bins];
		for (int i = 0; i < bins; i++) {
			double power = values[i].absSq() / (realSamples.length * (double)realSamples.length);
			out[i] = 10.0 * Math.log10(Math.max(power, 1e-30));
		}
		return out;
	}

	/**
	 * FFT-shifted two-sided power spectrum of complex baseband samples.
	 * Result index 0 is -sampleRate/2, the middle bin is DC, and the last bin
	 * approaches +sampleRate/2. Power is normalised so a unit-amplitude complex
	 * tone reads 0 dB.
	 */
	public static double[] complexPowerSpectrumDb(Complex[] samples) {
		int n = samples.length;
		Complex[] values = samples.clone();
		transform(values);
		double[] out = new double[n];
		int half = n / 2;
		for (int i = 0; i < n; i++) {
			// transform() uses the positive-exponent convention, so a positive
			// baseband frequency lands at the negative FFT index. Reflect the
			// index when shifting so the displayed axis still increases left→right.
			int source = (n + half - i) % n;
			double power = values[source].absSq() / ((double)n * n);
			out[i] = 10.0 * Math.log10(Math.max(power, 1e-30));
		}
		return out;
	}

	/**
	 * Frequency in Hz for each index of {@link #complexPowerSpectrumDb}.
	 */
	public static double[] binFrequencies(int n, double sampleRate) {
		double[] out = new double[n];
		for (int i = 0; i < n; i++) {
			out[i] = (i - n / 2) * sampleRate / n;
		}
		return out;
	}
}
