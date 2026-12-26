package skyfield.rig;

public enum Mode {
	FM,
	NFM,
	AM,
	USB,
	LSB,
	CW,
	FT8;

	/** Receiver/transmitter IF bandwidth for this mode in hertz. */
	public double ifBandwidthHz() {
		return switch (this) {
			case USB, LSB -> 2_400.0;
			case CW -> 500.0;
			case AM -> 9_000.0;
			case FM -> 15_000.0;
			case NFM -> 6_250.0;
			case FT8 -> 3_000.0;
		};
	}

	/** Default tuning step for this mode in hertz. */
	public long tuneStepHz() {
		return switch (this) {
			case USB, LSB -> 100L;
			case CW -> 10L;
			case AM, FT8 -> 1_000L;
			case FM, NFM -> 12_500L;
		};
	}

	/** Coarse tuning step for quick band/mode tuning. */
	public long coarseTuneStepHz() {
		return switch (this) {
			case USB, LSB, CW -> 1_000L;
			case AM, FT8 -> 5_000L;
			case FM, NFM -> 25_000L;
		};
	}

	public boolean isSingleSideband() {
		return this == USB || this == LSB;
	}
}
