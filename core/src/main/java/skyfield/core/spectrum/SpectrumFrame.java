package skyfield.core.spectrum;

/**
 * One FFT frame in baseband-offset coordinates (Hz relative to the tuned
 * receiver centre) and power in dB of the project's baseband convention.
 */
public record SpectrumFrame(double[] offsetHz, double[] powerDb) {
	public int size() {
		return this.powerDb.length;
	}
}
