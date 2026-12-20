package skyfield.core.signal;

/**
 * Cascaded one-pole complex low-pass filter. Used as a simple, deterministic IF
 * selectivity stage in the first VHF/FM vertical slice. It has a real frequency
 * response, so a signal inside the passband survives and an adjacent channel is
 * attenuated instead of being binary accepted/rejected.
 */
public final class ComplexLowPass {
	private final double alpha;
	private final Complex[] state;

	public ComplexLowPass(double cutoffHz, double sampleRate, int stages) {
		if (!(sampleRate > 0.0) || !(cutoffHz > 0.0) || cutoffHz >= sampleRate / 2.0) {
			throw new IllegalArgumentException("cutoff/sampleRate out of range");
		}
		if (stages < 1) {
			throw new IllegalArgumentException("stages must be >= 1");
		}
		this.alpha = 1.0 - Math.exp(-2.0 * Math.PI * cutoffHz / sampleRate);
		this.sampleRate = sampleRate;
		this.state = new Complex[stages];
		this.reset();
	}

	public void reset() {
		for (int i = 0; i < this.state.length; i++) {
			this.state[i] = Complex.ZERO;
		}
	}

	public Complex process(Complex input) {
		Complex x = input;
		for (int i = 0; i < this.state.length; i++) {
			this.state[i] = this.state[i].add(x.subtract(this.state[i]).scale(this.alpha));
			x = this.state[i];
		}
		return x;
	}

	public Complex[] process(Complex[] input) {
		Complex[] out = new Complex[input.length];
		for (int i = 0; i < input.length; i++) {
			out[i] = this.process(input[i]);
		}
		return out;
	}

	/**
	 * Magnitude gain at a baseband offset in Hz, for calibration and tests.
	 */
	public double magnitudeAt(double offsetHz) {
		double w = 2.0 * Math.PI * offsetHz / this.sampleRate;
		double a = 1.0 - this.alpha;
		double denomRe = 1.0 - a * Math.cos(w);
		double denomIm = a * Math.sin(w);
		double onePole = this.alpha / Math.hypot(denomRe, denomIm);
		return Math.pow(onePole, this.state.length);
	}

	private final double sampleRate;
}
