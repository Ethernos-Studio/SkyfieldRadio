package skyfield.fabric;

/**
 * Skyfield-side jitter-tolerant voice buffer (replaces Groundwave MicFramer usage in
 * the Fabric adapter without modifying the shared library).
 *
 * <p>Why: microphone packets are produced on wall-clock audio timing and arrive over
 * UDP/TCP in bursts (especially after a client render hitch or a server TPS dip), while
 * the RF model consumes one 2400-sample (50 ms) frame per game tick. The old 4-frame
 * (200 ms) queue overflowed on any burst larger than 4 packets, permanently dropping
 * 25%+ of speech whenever server TPS ran below 20, and its short 10-tick staleness window
 * caused dropouts during tick catch-up.
 *
 * <p>This buffer holds 20 frames (1.0 second) of audio so bursts are absorbed instead of
 * discarded, consumes at most one frame per game tick, caches that frame for every
 * receiver evaluating in the same tick, and only flushes stale backlog when input has
 * genuinely stopped for longer than {@code staleTicks}. Methods are synchronized so
 * network ingress and server tick consumption never race on ring indices.
 */
final class VoiceBuffer {
	static final int FRAME_SAMPLES = 2_400;
	private final double[] ring;
	private int head;
	private int size;
	private long frameTick = Long.MIN_VALUE;
	private static final int PRIME_SAMPLES = 4 * 2_400; // 200 ms prebuffer before steady playback
	private static final long PRIME_MAX_WAIT_TICKS = 6L;
	private boolean primed;
	private long primeStartTick = Long.MIN_VALUE;
	private long lastInputTick = Long.MIN_VALUE;
	private long acceptedSamples;
	private long underrunSamples;
	private long overflowSamples;
	private final double[] current = new double[FRAME_SAMPLES];

	VoiceBuffer(int capacityFrames) {
		this.ring = new double[FRAME_SAMPLES * Math.max(8, capacityFrames)];
	}

	synchronized void accept(double[] samples, long gameTick) {
		if (samples == null || samples.length == 0) return;
		for (double sample : samples) {
			if (size == ring.length) {
				head = (head + 1) % ring.length;
				size--;
				overflowSamples++;
			}
			ring[(head + size) % ring.length] = sample;
			size++;
			acceptedSamples++;
		}
		lastInputTick = gameTick;
	}

	/** Consumes exactly one 2400-sample frame on the first call in a game tick. Never returns null. */
	synchronized double[] next(long gameTick, int staleTicks) {
		if (frameTick == gameTick) return current.clone();
		frameTick = gameTick;
		// Input genuinely stopped long ago: drop stale leftovers so old words are not replayed later.
		if (lastInputTick != Long.MIN_VALUE && gameTick - lastInputTick > staleTicks && size > 0) {
			clearSamplesOnly();
			primed = false;
		}
		if (!primed) {
			if (size == 0) primeStartTick = gameTick;
			if (size < PRIME_SAMPLES && gameTick - primeStartTick < PRIME_MAX_WAIT_TICKS) {
				java.util.Arrays.fill(current, 0.0);
				return current.clone();
			}
			primed = true;
		}
		for (int i = 0; i < FRAME_SAMPLES; i++) {
			if (size == 0) {
				current[i] = 0.0;
				underrunSamples++;
				primed = false; // re-enter buffering mode after underrun so backlog refills to target
			} else {
				current[i] = take();
			}
		}
		return current.clone();
	}

	synchronized void clear() {
		clearSamplesOnly();
		primed = false;
		lastInputTick = Long.MIN_VALUE;
	}

	private void clearSamplesOnly() {
		java.util.Arrays.fill(current, 0.0);
		head = 0;
		size = 0;
		frameTick = Long.MIN_VALUE;
	}

	private double take() {
		double value = ring[head];
		head = (head + 1) % ring.length;
		size--;
		return value;
	}

	synchronized int queuedSamples() { return size; }
	synchronized long acceptedSamples() { return acceptedSamples; }
	synchronized long underrunSamples() { return underrunSamples; }
	synchronized long overflowSamples() { return overflowSamples; }
}
