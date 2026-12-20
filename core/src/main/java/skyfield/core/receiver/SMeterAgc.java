package skyfield.core.receiver;

/** AGC-style S-meter ballistics: fast attack, slower release. */
public final class SMeterAgc {
	private double value;
	private boolean initialised;

	public double update(double dbm) {
		if (!this.initialised) {
			this.value = dbm;
			this.initialised = true;
		} else {
			double alpha = dbm > this.value ? 0.35 : 0.08;
			this.value += alpha * (dbm - this.value);
		}
		return this.value;
	}

	public void reset() {
		this.initialised = false;
	}
}
