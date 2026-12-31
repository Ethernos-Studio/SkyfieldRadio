package skyfield.fabric;

/**
 * EIA/TIA-603 CTCSS sub-audio continuous tone squelch support (67.0-254.1 Hz).
 * Self-contained in Skyfield adapter; Groundwave library is not modified.
 *
 * <p>Encoding mixes a 0.10 full-scale sine into FM audio before modulation, which
 * at 5 kHz full-scale FM deviation gives the standard ~500 Hz peak CTCSS deviation.
 * Decoding uses a 0.5 s Hann-windowed three-frequency Goertzel estimate on the
 * discriminator baseband and compares target tone energy with the adjacent
 * standard tones to reject off-frequency audio and leakage.</p>
 */
public final class Ctcss {
	public static final double MIN_HZ = 67.0;
	public static final double MAX_HZ = 254.1;
	public static final double TX_TONE_AMPLITUDE = 0.10; // ~500 Hz peak deviation at DEVIATION_HZ=5000

	public static final double[] STANDARD_HZ = {
		67.0, 71.9, 74.4, 77.0, 79.7, 82.5, 85.4, 88.5, 91.5, 94.8, 97.4, 100.0, 103.5,
		107.2, 110.9, 114.8, 118.8, 123.0, 127.3, 131.8, 136.5, 141.3, 146.2, 151.4, 156.7,
		162.2, 167.9, 173.8, 179.9, 186.2, 192.8, 203.5, 210.7, 218.1, 225.7, 233.6, 241.8,
		250.3, 254.1
	};

	private static final int WINDOW_SAMPLES = 24_000; // 500 ms at 48 kHz
	private static final float[] HANN = buildHann(WINDOW_SAMPLES);
	private static final double MIN_TONE_AMPLITUDE = 0.010; // >= ~50 Hz peak deviation

	private Ctcss() { }

	private static float[] buildHann(int n) {
		float[] w = new float[n];
		for (int i = 0; i < n; i++) w[i] = (float)(0.5 - 0.5 * Math.cos(2.0 * Math.PI * i / (n - 1)));
		return w;
	}

	/** Sanitize a CTCSS setting: 0 = OFF, otherwise a valid sub-audio frequency rounded to 0.1 Hz. */
	public static double sanitizeHz(double hz) {
		if (!Double.isFinite(hz) || hz <= 0.0) return 0.0;
		if (hz < MIN_HZ || hz > MAX_HZ) return -1.0; // out of range marker for callers
		return Math.round(hz * 10.0) / 10.0;
	}

	/** Step through OFF and the standard EIA tones in a wrap-around ring. */
	public static double stepStandardHz(double currentHz, int direction) {
		int n = STANDARD_HZ.length;
		if (currentHz <= 0.0 || !Double.isFinite(currentHz)) {
			return direction >= 0 ? STANDARD_HZ[0] : STANDARD_HZ[n - 1];
		}
		int nearest = 0;
		double best = Math.abs(STANDARD_HZ[0] - currentHz);
		for (int i = 1; i < n; i++) {
			double d = Math.abs(STANDARD_HZ[i] - currentHz);
			if (d < best) { best = d; nearest = i; }
		}
		if (best > 0.25) {
			// Custom frequency between standard tones: move to next standard tone above/below.
			if (direction >= 0) {
				for (int i = 0; i < n; i++) if (STANDARD_HZ[i] > currentHz + 0.05) return STANDARD_HZ[i];
				return 0.0; // wrap to OFF
			} else {
				for (int i = n - 1; i >= 0; i--) if (STANDARD_HZ[i] < currentHz - 0.05) return STANDARD_HZ[i];
				return 0.0;
			}
		}
		int next = nearest + (direction >= 0 ? 1 : -1);
		if (next < 0 || next >= n) return 0.0; // step past end wraps to OFF
		return STANDARD_HZ[next];
	}

	public static String formatHz(double hz) {
		return hz <= 0.0 ? "OFF" : String.format(java.util.Locale.ROOT, "%.1f Hz", hz);
	}

	/**
	 * Returns a new array with the CTCSS tone mixed in and advances phaseState[0].
	 * Original input array is never mutated.
	 */
	public static double[] mixTone(double[] audio, double toneHz, double sampleRate, double[] phaseState) {
		double[] out = new double[audio.length];
		System.arraycopy(audio, 0, out, 0, audio.length);
		if (toneHz <= 0.0 || !Double.isFinite(toneHz)) return out;
		double phase = phaseState[0];
		double step = 2.0 * Math.PI * toneHz / sampleRate;
		for (int i = 0; i < out.length; i++) {
			phase += step;
			out[i] += TX_TONE_AMPLITUDE * Math.sin(phase);
		}
		phaseState[0] = phase % (2.0 * Math.PI);
		return out;
	}

	/** Stateful per-receiver sub-audio tone detector. Feed discriminator output every 50 ms frame. */
	public static final class Detector {
		private final float[] ring = new float[WINDOW_SAMPLES];
		private int head;
		private int filled;
		private long lastEvalTick = Long.MIN_VALUE;
		private double lastEvalHz = -1.0;
		private boolean cachedResult;

		public void push(double[] samples) {
			if (samples == null) return;
			for (double v : samples) {
				if (!Double.isFinite(v)) v = 0.0;
				ring[head] = (float) Math.clamp(v, -4.0, 4.0);
				head = (head + 1) % WINDOW_SAMPLES;
			}
			filled = Math.min(WINDOW_SAMPLES, filled + samples.length);
		}

		public void reset() {
			java.util.Arrays.fill(ring, 0f);
			head = 0;
			filled = 0;
			cachedResult = false;
			lastEvalTick = Long.MIN_VALUE;
		}

		/** Returns true when matching CTCSS tone is present (cached once per game tick). */
		public boolean detected(double toneHz, long gameTick) {
			if (toneHz <= 0.0) return true;
			if (lastEvalTick == gameTick && Math.abs(lastEvalHz - toneHz) < 1e-9) return cachedResult;
			lastEvalTick = gameTick;
			lastEvalHz = toneHz;
			if (filled < WINDOW_SAMPLES) { cachedResult = false; return false; }
			double a0 = toneAmplitude(toneHz);
			double lower = neighborBelow(toneHz);
			double upper = neighborAbove(toneHz);
			double aL = toneAmplitude(lower);
			double aU = toneAmplitude(upper);
			double p0 = a0 * a0, pN = Math.max(aL * aL, aU * aU);
			cachedResult = a0 >= MIN_TONE_AMPLITUDE && p0 >= 4.0 * pN;
			return cachedResult;
		}

		private double neighborBelow(double hz) {
			double b = Math.max(40.0, hz - 6.0);
			for (int i = STANDARD_HZ.length - 1; i >= 0; i--) {
				if (STANDARD_HZ[i] < hz - 1.5) { b = STANDARD_HZ[i]; break; }
			}
			return b;
		}

		private double neighborAbove(double hz) {
			double u = hz + 6.0;
			for (double s : STANDARD_HZ) {
				if (s > hz + 1.5) { u = s; break; }
			}
			return u;
		}

		/** Estimated peak amplitude of the sine component at frequency f over the Hann window. */
		private double toneAmplitude(double f) {
			double omega = 2.0 * Math.PI * f / 48_000.0;
			double coeff = 2.0 * Math.cos(omega);
			double s1 = 0.0, s2 = 0.0;
			int idx = head; // oldest sample when buffer is full
			double sumW = 0.0;
			for (int i = 0; i < WINDOW_SAMPLES; i++) {
				float w = HANN[i];
				sumW += w;
				double x = ring[idx] * w;
				idx = (idx + 1) % WINDOW_SAMPLES;
				double s = x + coeff * s1 - s2;
				s2 = s1;
				s1 = s;
			}
			double power = s1 * s1 + s2 * s2 - coeff * s1 * s2;
			return 2.0 * Math.sqrt(Math.max(0.0, power)) / Math.max(1.0, sumW);
		}
	}
}
