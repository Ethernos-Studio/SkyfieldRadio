package skyfield.fabric;

import dev.groundwave.antenna.HalfWaveDipole;

/** Types that can be placed on an antenna mount. GP antennas remain direct blocks. */
public enum AntennaKind {
	WHIP, YAGI_U4V7_15, YAGI_U5V3_15, YAGI_U7V4_15;

	public boolean acceptsMount(dev.groundwave.mount.MountKind mount) {
		return this == WHIP ? mount.acceptsWhip() : mount.acceptsYagi();
	}

	public double swrAt(long frequencyHz) {
		return switch (this) {
			case WHIP -> AntennaBlockEntity.GEOMETRY.swr50(frequencyHz);
			case YAGI_U4V7_15 -> AntennaBlockEntity.YAGI_U4V7_15.swr50(frequencyHz);
			case YAGI_U5V3_15 -> AntennaBlockEntity.YAGI_U5V3_15.swr50(frequencyHz);
			case YAGI_U7V4_15 -> AntennaBlockEntity.YAGI_U7V4_15.swr50(frequencyHz);
		};
	}

	public double gainDbiToward(long frequencyHz, double dx, double dy, double dz,
			float yawDeg, float pitchDeg) {
		if (this == WHIP) return HalfWaveDipole.gainDbi(dx, dy, dz);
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
