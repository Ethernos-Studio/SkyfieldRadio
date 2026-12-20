package skyfield.core.signal;

/**
 * Minimal complex-baseband FM modulator/discriminator for the first slice.
 * Audio in, complex envelope out; the receiver filters that envelope with an
 * {@link ComplexLowPass} before discriminating.
 */
public final class FmBaseband {
	private FmBaseband() {
	}

	/**
	 * @param audio      normalized audio samples (roughly -1..1)
	 * @param sampleRate sample rate in Hz
	 * @param deviationHz peak frequency deviation in Hz
	 * @param offsetHz   transmitter carrier offset from the receiver centre, Hz
	 */
	public static Complex[] modulate(double[] audio, double sampleRate, double deviationHz, double offsetHz) {
		Complex[] out = new Complex[audio.length];
		double phase = 0.0;
		for (int i = 0; i < audio.length; i++) {
			phase += 2.0 * Math.PI * (deviationHz * audio[i] + offsetHz) / sampleRate;
			out[i] = Complex.expJ(phase);
		}
		return out;
	}

	/**
	 * Phase-difference discriminator. It intentionally does not rescale the
	 * output by the input magnitude: a real FM receiver has a limiter before the
	 * discriminator, so above threshold the recovered audio amplitude is
	 * independent of signal strength. Signal strength affects SNR/quality, not
	 * the discriminator's gain.
	 */
	public static double[] discriminate(Complex[] baseband, double sampleRate, double deviationHz) {
		double[] out = new double[baseband.length];
		for (int i = 1; i < baseband.length; i++) {
			double delta = baseband[i].multiply(baseband[i - 1].conjugate()).phase();
			out[i] = delta * sampleRate / (2.0 * Math.PI * deviationHz);
		}
		return out;
	}

	/**
	 * Filtered signal power in dB relative to the unfiltered unit-amplitude
	 * carrier. This is the number an SNR-calculation layer should use for an
	 * FM signal at a given frequency offset.
	 */
	public static double filteredPowerDb(Complex[] baseband, ComplexLowPass filter) {
		filter.reset();
		double power = 0.0;
		for (Complex sample : baseband) {
			Complex y = filter.process(sample);
			power += y.absSq();
		}
		power /= baseband.length;
		return 10.0 * Math.log10(Math.max(power, 1e-30));
	}

	/**
	 * Wrap a real audio array as a unit-amplitude phase-modulated baseband.
	 * Used by spectrum tests and the FM waterfall path.
	 */
	public static double[] audioTone(int samples, double sampleRate, double toneHz) {
		double[] out = new double[samples];
		for (int i = 0; i < samples; i++) {
			out[i] = Math.sin(2.0 * Math.PI * toneHz * i / sampleRate);
		}
		return out;
	}
}
