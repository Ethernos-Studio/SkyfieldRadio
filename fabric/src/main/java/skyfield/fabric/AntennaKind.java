package skyfield.fabric;

import dev.groundwave.antenna.HalfWaveDipole;

/**
 * Mounted/direct antenna catalog. HF electrical data below comes from NEC-2
 * (nec2-wasm) runs over average ground (epsr=13, sigma=0.005 S/m), not from
 * idealised R/Q guesses. Sweeps use the physical geometries in the models.
 */
public enum AntennaKind {
	WHIP, YAGI_U4V7_15, YAGI_U5V3_15, YAGI_U7V4_15,
	HF_DP_070, HF_IV_070, HF_FD_3B, HF_EF_100, HF_LV_070, HF_GP_070;

	public boolean acceptsMount(dev.groundwave.mount.MountKind mount) {
		return this == WHIP ? mount.acceptsWhip() : mount.acceptsYagi();
	}

	public boolean isHf() {
		return switch (this) { case HF_DP_070, HF_IV_070, HF_FD_3B, HF_EF_100, HF_LV_070, HF_GP_070 -> true; default -> false; };
	}

	public double swrAt(long frequencyHz) {
		return switch (this) {
			case WHIP -> AntennaBlockEntity.GEOMETRY.swr50(frequencyHz);
			case YAGI_U4V7_15 -> AntennaBlockEntity.YAGI_U4V7_15.swr50(frequencyHz);
			case YAGI_U5V3_15 -> AntennaBlockEntity.YAGI_U5V3_15.swr50(frequencyHz);
			case YAGI_U7V4_15 -> AntennaBlockEntity.YAGI_U7V4_15.swr50(frequencyHz);
			case HF_DP_070 -> interp(frequencyHz / 1e6, new double[]{7, 7.05, 7.10, 7.15, 7.20},
				new double[]{1.82, 1.66, 1.59, 1.62, 1.73});
			case HF_IV_070 -> interp(frequencyHz / 1e6, new double[]{7, 7.05, 7.10, 7.15, 7.20},
				new double[]{1.19, 1.18, 1.39, 1.67, 2.00});
			case HF_GP_070 -> interp(frequencyHz / 1e6, new double[]{7, 7.05, 7.10, 7.15, 7.20},
				new double[]{1.31, 1.38, 1.54, 1.74, 1.98});
			case HF_LV_070 -> interp(frequencyHz / 1e6, new double[]{7, 7.05, 7.10, 7.15, 7.20},
				new double[]{5.45, 4.75, 5.42, 7.39, 10.60});
			case HF_FD_3B -> {
				double f = frequencyHz / 1e6;
				if (f >= 6.8 && f <= 7.35) yield interp(f, new double[]{7, 7.05, 7.10, 7.15, 7.20},
					new double[]{1.60, 1.59, 1.68, 1.86, 2.09});
				if (f >= 13.7 && f <= 14.45) yield interp(f, new double[]{14.0, 14.10, 14.20, 14.30, 14.35},
					new double[]{1.59, 1.44, 1.40, 1.49, 1.57});
				if (f >= 27.8 && f <= 29.8) yield interp(f, new double[]{28.0, 28.50, 29.00, 29.50, 29.70},
					new double[]{1.64, 1.42, 1.76, 2.42, 2.75});
				yield 25.0;
			}
			case HF_EF_100 -> interp(frequencyHz / 1e6,
				new double[]{3.5, 7.0, 7.05, 10.1, 14.1, 18.1, 21.1, 24.9, 28.5, 29.7},
				new double[]{499.85, 1.18, 1.29, 60.88, 2.61, 36.02, 6.01, 25.49, 6.95, 1.51});
		};
	}

	public double maxGainDbi(long frequencyHz) {
		return switch (this) {
			case HF_DP_070 -> 6.02; case HF_IV_070 -> 2.02; case HF_GP_070 -> -0.45;
			case HF_FD_3B -> frequencyHz >= 27_000_000L ? 7.68 : frequencyHz >= 13_000_000L ? 7.30 : 6.03;
			case HF_EF_100 -> frequencyHz < 10_000_000L ? 5.67 : frequencyHz < 18_000_000L ? 6.34
				: frequencyHz < 25_000_000L ? 7.84 : 9.62;
			case HF_LV_070 -> -8.56;
			default -> 0.0;
		};
	}

	public double gainDbiToward(long frequencyHz, double dx, double dy, double dz,
			float yawDeg, float pitchDeg) {
		if (this == WHIP) return HalfWaveDipole.gainDbi(dx, dy, dz);
		if (this.isHf()) {
			double elevation = Math.toDegrees(Math.atan2(Math.abs(dy), Math.max(1.0e-9, Math.hypot(dx, dz))));
			return hfElevationGain(frequencyHz, elevation);
		}
		// Rotate the world-to-target displacement into the mount's yaw/pitch frame.
		double yaw = Math.toRadians(-yawDeg);
		double rx = Math.cos(yaw) * dx - Math.sin(yaw) * dz;
		double rz = Math.sin(yaw) * dx + Math.cos(yaw) * dz;
		double pitch = Math.toRadians(-pitchDeg);
		double ry = Math.cos(pitch) * dy - Math.sin(pitch) * rz;
		double rz2 = Math.sin(pitch) * dy + Math.cos(pitch) * rz;
		dev.groundwave.antenna.YagiGeometry yagi = switch (this) {
			case YAGI_U4V7_15 -> AntennaBlockEntity.YAGI_U4V7_15;
			case YAGI_U5V3_15 -> AntennaBlockEntity.YAGI_U5V3_15;
			case YAGI_U7V4_15 -> AntennaBlockEntity.YAGI_U7V4_15;
			default -> throw new IllegalStateException();
		};
		// local main lobe is -Z (north) after the rotations above
		return yagi.gainDbiToward(frequencyHz, rx, ry, rz2, 0.0, -1.0);
	}

	/** Elevation pattern in dBi from NEC-2 runs over average ground. */
	private double hfElevationGain(long frequencyHz, double elevationDeg) {
		return switch (this) {
			case HF_IV_070 -> interp(elevationDeg, new double[]{0, 15, 30, 45, 60, 75, 90},
				new double[]{-6.5, -5.59, -2.36, 0.14, 1.26, 1.87, 2.02});
			case HF_DP_070 -> interp(elevationDeg, new double[]{0, 15, 30, 45, 60, 75, 90},
				new double[]{-1.5, -0.32, 3.80, 5.55, 5.98, 6.01, 5.80});
			case HF_GP_070 -> interp(elevationDeg, new double[]{0, 15, 26, 30, 45, 60, 75, 90},
				new double[]{-2.0, -1.18, -0.45, -0.55, -1.95, -5.37, -10.82, -15.0});
			case HF_LV_070 -> interp(elevationDeg, new double[]{0, 15, 30, 45, 60, 75, 90},
				new double[]{-15.0, -9.58, -8.56, -9.43, -12.21, -17.24, -22.0});
			case HF_FD_3B -> {
				double f = frequencyHz / 1e6;
				if (f >= 27.0) yield interp(elevationDeg, new double[]{0, 15, 30, 45, 60, 75, 90},
					new double[]{-3.0, 7.68, -8.40, 6.62, 3.52, -4.07, -9.0});
				if (f >= 13.0) yield interp(elevationDeg, new double[]{0, 15, 30, 45, 60, 75, 90},
					new double[]{-2.0, 5.37, 7.28, 5.29, -0.05, -4.67, -8.0});
				yield interp(elevationDeg, new double[]{0, 15, 30, 45, 60, 75, 90},
					new double[]{-1.0, -0.35, 3.78, 5.54, 5.99, 6.03, 6.0});
			}
			case HF_EF_100 -> {
				double f = frequencyHz / 1e6;
				if (f >= 25.0) yield interp(elevationDeg, new double[]{0, 15, 30, 45, 60, 75, 90},
					new double[]{-3.0, 8.96, 8.75, 3.26, -7.14, -2.48, -4.0});
				if (f >= 19.0) yield interp(elevationDeg, new double[]{0, 15, 30, 45, 60, 75, 90},
					new double[]{-3.0, 5.83, 7.84, 6.54, 1.60, -0.87, -3.0});
				if (f >= 11.0) yield interp(elevationDeg, new double[]{0, 15, 30, 45, 60, 75, 90},
					new double[]{-3.0, 1.90, 5.40, 6.34, 5.95, 2.60, 0.0});
				yield interp(elevationDeg, new double[]{0, 15, 30, 45, 60, 75, 90},
					new double[]{-4.0, -2.87, 1.64, 4.01, 5.03, 5.55, 5.50});
			}
			default -> 0.0;
		};
	}

	private static double interp(double x, double[] xs, double[] ys) {
		if (xs.length == 0) return 0.0;
		if (x <= xs[0]) return ys[0];
		if (x >= xs[xs.length - 1]) return ys[ys.length - 1];
		for (int i = 1; i < xs.length; i++) {
			if (x <= xs[i]) {
				double t = (x - xs[i - 1]) / (xs[i] - xs[i - 1]);
				return ys[i - 1] + t * (ys[i] - ys[i - 1]);
			}
		}
		return ys[ys.length - 1];
	}
}
