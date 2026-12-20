package skyfield.core.spectrum;

import skyfield.core.signal.Complex;
import skyfield.core.signal.Fft;

/**
 * Windowed FFT of complex baseband. Input length may differ from the FFT size:
 * the most recent samples are used and the rest zero-filled. The Hann window is
 * compensated for coherent gain so a unit-amplitude tone stays at 0 dB.
 */
public final class SpectrumAnalyzer {
	public enum Window {
		RECTANGULAR,
		HANN
	}

	private final double sampleRate;
	private final int fftSize;
	private final Window window;
	private final double coherentGain;

	public SpectrumAnalyzer(double sampleRate, int fftSize, Window window) {
		if (fftSize < 8 || (fftSize & (fftSize - 1)) != 0) {
			throw new IllegalArgumentException("fftSize must be a power of two >= 8");
		}
		this.sampleRate = sampleRate;
		this.fftSize = fftSize;
		this.window = window;
		this.coherentGain = meanWindow(window, fftSize);
	}

	public SpectrumFrame analyze(Complex[] baseband) {
		Complex[] values = new Complex[this.fftSize];
		int start = Math.max(0, baseband.length - this.fftSize);
		for (int i = 0; i < this.fftSize; i++) {
			int source = start + i;
			double w = this.windowValue(i);
			values[i] = source < baseband.length ? baseband[source].scale(w) : Complex.ZERO;
		}
		double[] powerDb = Fft.complexPowerSpectrumDb(values);
		// coherent-gain compensation: tone power loses mean(w)^2 from windowing
		double correction = -20.0 * Math.log10(this.coherentGain);
		for (int i = 0; i < powerDb.length; i++) {
			powerDb[i] += correction;
		}
		return new SpectrumFrame(Fft.binFrequencies(this.fftSize, this.sampleRate), powerDb);
	}

	public double sampleRate() {
		return this.sampleRate;
	}

	public int fftSize() {
		return this.fftSize;
	}

	private double windowValue(int index) {
		if (this.window == Window.RECTANGULAR) {
			return 1.0;
		}
		return 0.5 - 0.5 * Math.cos(2.0 * Math.PI * index / (this.fftSize - 1));
	}

	private static double meanWindow(Window window, int n) {
		if (window == Window.RECTANGULAR) {
			return 1.0;
		}
		double sum = 0.0;
		for (int i = 0; i < n; i++) {
			sum += 0.5 - 0.5 * Math.cos(2.0 * Math.PI * i / (n - 1));
		}
		return sum / n;
	}
}
