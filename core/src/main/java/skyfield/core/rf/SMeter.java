package skyfield.core.rf;

/**
 * IARU-style S meter: S9 is -73 dBm on HF and -93 dBm on VHF/UHF, one S unit
 * is 6 dB. The UI can show the computed dBm and S units side by side.
 */
public record SMeter(double dbm, double sUnits) {
	public static SMeter of(double dbm, boolean vhf) {
		double reference = vhf ? -93.0 : -73.0;
		return new SMeter(dbm, 9.0 + (dbm - reference) / 6.0);
	}

	public String display() {
		if (this.sUnits <= 0.0) {
			return "S0";
		}
		if (this.sUnits < 9.0) {
			return String.format(java.util.Locale.ROOT, "S%.1f", this.sUnits);
		}
		return String.format(java.util.Locale.ROOT, "S9+%.0f", (this.sUnits - 9.0) * 6.0);
	}
}
