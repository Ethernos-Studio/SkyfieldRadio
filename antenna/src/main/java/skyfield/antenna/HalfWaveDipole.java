package skyfield.antenna;

/**
 * Far-field power pattern of an ideal half-wave dipole in free space.
 * The dipole axis is vertical (Y). The pattern is rotationally symmetric around
 * that axis and has its maximum 2.15 dBi broadside, with nulls along the axis.
 */
public final class HalfWaveDipole {
	public static final double MAX_GAIN_DBI = 10.0 * Math.log10(1.64);
	private static final double FLOOR_DBI = -120.0;

	private HalfWaveDipole() {
	}

	/**
	 * Gain toward the displacement (dx, dy, dz) from the antenna feed point,
	 * in dBi. Y is up. A zero-length displacement returns the broadside gain.
	 */
	public static double gainDbi(double dx, double dy, double dz) {
		double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (distance < 1.0e-9) {
			return MAX_GAIN_DBI;
		}
		double horizontal = Math.sqrt(dx * dx + dz * dz);
		if (horizontal < 1.0e-6 * distance) {
			return FLOOR_DBI;
		}
		// theta is measured from the dipole axis (vertical).
		double theta = Math.atan2(horizontal, Math.abs(dy));
		double sin = Math.sin(theta);
		double pattern = Math.cos(Math.PI * 0.5 * Math.cos(theta)) / sin;
		double gain = 1.64 * pattern * pattern;
		return Math.max(FLOOR_DBI, 10.0 * Math.log10(Math.max(gain, 1.0e-12)));
	}
}
