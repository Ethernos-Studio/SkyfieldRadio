package skyfield.fabric;

import dev.groundwave.antenna.HalfWaveDipole;

/** Types that can be placed on an antenna mount. GP antennas remain direct blocks. */
public enum AntennaKind {
	WHIP, YAGI_U4V7_15, YAGI_U5V3_15, YAGI_U7V4_15,
	HF_DP_070, HF_IV_070, HF_FD_3B, HF_EF_100, HF_LV_070, HF_GP_070;

	public boolean acceptsMount(dev.groundwave.mount.MountKind mount) {
		return this == WHIP ? mount.acceptsWhip() : mount.acceptsYagi();
	}

	public double swrAt(long frequencyHz) {
		return switch (this) {
			case WHIP -> AntennaBlockEntity.GEOMETRY.swr50(frequencyHz);
			case YAGI_U4V7_15 -> AntennaBlockEntity.YAGI_U4V7_15.swr50(frequencyHz);
			case YAGI_U5V3_15 -> AntennaBlockEntity.YAGI_U5V3_15.swr50(frequencyHz);
			case YAGI_U7V4_15 -> AntennaBlockEntity.YAGI_U7V4_15.swr50(frequencyHz);
			case HF_DP_070 -> {
				double ratio = frequencyHz / 7_050_000.0;
				double x = 73.0 * 28.0 * (ratio - 1.0 / ratio);
				double gamma = Math.hypot(73.0 - 50.0, x) / Math.hypot(73.0 + 50.0, x);
				yield (1.0 + gamma) / Math.max(1.0e-9, 1.0 - gamma);
			}
			case HF_IV_070 -> resonantSwr(frequencyHz, 7_050_000.0, 52.0, 24.0);
			case HF_FD_3B -> Math.min(resonantSwr(frequencyHz, 7_050_000.0, 52.0, 32.0),
				Math.min(resonantSwr(frequencyHz, 14_200_000.0, 50.0, 36.0),
					resonantSwr(frequencyHz, 28_500_000.0, 55.0, 40.0)));
			case HF_EF_100 -> 4.0 + 16.0 * (0.5 + 0.5 * Math.sin(frequencyHz / 3_500_000.0 * Math.PI * 1.7));
			case HF_LV_070 -> resonantSwr(frequencyHz, 7_050_000.0, 38.0, 180.0);
			case HF_GP_070 -> resonantSwr(frequencyHz, 7_050_000.0, 36.0, 42.0);
		};
	}

	private static double resonantSwr(long frequencyHz, double f0, double r, double q) {
		double ratio = frequencyHz / f0;
		double x = r * q * (ratio - 1.0 / ratio);
		double gamma = Math.hypot(r - 50.0, x) / Math.hypot(r + 50.0, x);
		return (1.0 + gamma) / Math.max(1.0e-9, 1.0 - gamma);
	}

	public double gainDbiToward(long frequencyHz, double dx, double dy, double dz,
			float yawDeg, float pitchDeg) {
		if (this == WHIP) return HalfWaveDipole.gainDbi(dx, dy, dz);
		if (this == HF_DP_070) {
			double horizontal = Math.hypot(dx, dz);
			double el = Math.atan2(Math.abs(dy), Math.max(1.0e-9, horizontal));
			return 2.14 + 10.0 * Math.log10(Math.max(0.05,
				Math.pow(Math.cos(Math.PI / 2.0 * Math.cos(el)), 2.0) / Math.max(1.0e-9, Math.sin(el))));
		}
		if (this == HF_IV_070) {
			double horizontal = Math.hypot(dx, dz);
			double el = Math.atan2(Math.abs(dy), Math.max(1.0e-9, horizontal));
			return 2.0 + 3.0 * Math.sin(el);
		}
		if (this == HF_FD_3B) {
			double horizontal = Math.hypot(dx, dz);
			double el = Math.atan2(Math.abs(dy), Math.max(1.0e-9, horizontal));
			return 2.1 + 10.0 * Math.log10(Math.max(0.05,
				Math.pow(Math.cos(Math.PI / 2.0 * Math.cos(el)), 2.0) / Math.max(1.0e-9, Math.sin(el))));
		}
		if (this == HF_EF_100) {
			double horizontal = Math.hypot(dx, dz);
			double el = Math.atan2(Math.abs(dy), Math.max(1.0e-9, horizontal));
			return 0.5 + 1.2 * Math.cos(el * 2.0);
		}
		if (this == HF_LV_070) return -3.0;
		if (this == HF_GP_070) {
			double horizontal = Math.hypot(dx, dz);
			double el = Math.atan2(Math.abs(dy), Math.max(1.0e-9, horizontal));
			return 2.1 - 5.0 * Math.pow(el / (Math.PI / 2.0), 2.0);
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
}
