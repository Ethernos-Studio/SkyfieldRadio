package skyfield.core.receiver;

/**
 * Hysteresis squelch. The gate opens when SNR reaches {@code thresholdDb} and
 * only closes after SNR drops below {@code thresholdDb - hysteresisDb}; this
 * avoids the on/off chatter a single threshold produces on fading signals.
 */
public final class SquelchGate {
	private final double thresholdDb;
	private final double hysteresisDb;
	private boolean open;

	public SquelchGate(double thresholdDb, double hysteresisDb) {
		this.thresholdDb = thresholdDb;
		this.hysteresisDb = Math.max(0.0, hysteresisDb);
	}

	public boolean update(double snrDb) {
		if (this.open) {
			this.open = snrDb >= this.thresholdDb - this.hysteresisDb;
		} else {
			this.open = snrDb >= this.thresholdDb;
		}
		return this.open;
	}

	public boolean isOpen() {
		return this.open;
	}

	public void reset() {
		this.open = false;
	}
}
