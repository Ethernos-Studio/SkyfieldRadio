package skyfield.fabric;

import dev.groundwave.antenna.HfAntennaGeometry;
import dev.groundwave.antenna.YagiGeometry;

/**
 * Antenna catalog. Every electrical model here is backed by NEC-2: SWR curves
 * and three-dimensional gain patterns are generated from the simulated geometry
 * (average ground for ground-mounted antennas, free space for the dual-band
 * Yagis and the handheld whip). Local pattern coordinates are +X east, +Y up,
 * -Z north, matching the block models before mount yaw/pitch are applied.
 */
public enum AntennaKind {
	WHIP, YAGI_U4V7_15, YAGI_U5V3_15, YAGI_U7V4_15,
	HF_DP_070, HF_IV_070, HF_FD_3B, HF_EF_100, HF_LV_070, HF_GP_070;

	public boolean acceptsMount(dev.groundwave.mount.MountKind mount) {
		if (directGroundOnly()) return false;
		return this == WHIP ? mount.acceptsWhip() : mount.acceptsYagi();
	}

	/** Ground-deployed HF antennas: never installed into a tripod/tower/rotator mount. */
	public boolean directGroundOnly() {
		return this == HF_IV_070 || this == HF_GP_070 || this == HF_LV_070 || this == HF_EF_100;
	}

	public boolean isHf() {
		return switch (this) { case HF_DP_070, HF_IV_070, HF_FD_3B, HF_EF_100, HF_LV_070, HF_GP_070 -> true; default -> false; };
	}

	/** Feed-point height above the supporting block, used by the propagation path. */
	public double feedHeightMeters() {
		return switch (this) {
			case WHIP -> 0.08125;
			case YAGI_U4V7_15, YAGI_U5V3_15, YAGI_U7V4_15 -> 1.953;
			case HF_GP_070 -> 2.0;
			case HF_IV_070 -> 5.96;
			case HF_LV_070 -> 0.29;
			case HF_EF_100 -> 6.0;
			case HF_DP_070, HF_FD_3B -> 10.0;
		};
	}

	public HfAntennaGeometry hfGeometry() {
		return switch (this) {
			case HF_DP_070 -> HfAntennaGeometry.FULL_DIPOLE_070;
			case HF_IV_070 -> HfAntennaGeometry.INVERTED_V_070;
			case HF_FD_3B -> HfAntennaGeometry.FAN_3B;
			case HF_EF_100 -> HfAntennaGeometry.END_FED_100;
			case HF_LV_070 -> HfAntennaGeometry.LOADED_VERTICAL_070;
			case HF_GP_070 -> HfAntennaGeometry.GROUND_PLANE_070;
			default -> throw new IllegalStateException("not an HF antenna: " + this);
		};
	}

	private YagiGeometry yagiGeometry() {
		return switch (this) {
			case YAGI_U4V7_15 -> AntennaBlockEntity.YAGI_U4V7_15;
			case YAGI_U5V3_15 -> AntennaBlockEntity.YAGI_U5V3_15;
			case YAGI_U7V4_15 -> AntennaBlockEntity.YAGI_U7V4_15;
			default -> throw new IllegalStateException("not a Yagi: " + this);
		};
	}

	public double swrAt(long frequencyHz) {
		if (this == WHIP) return AntennaBlockEntity.GEOMETRY.swr50(frequencyHz);
		if (isHf()) return hfGeometry().swr50(frequencyHz);
		return yagiGeometry().swr50(frequencyHz);
	}

	public double maxGainDbi(long frequencyHz) {
		if (this == WHIP) return AntennaBlockEntity.GEOMETRY.gainDbi();
		if (isHf()) return hfGeometry().maxGainDbi(frequencyHz);
		return yagiGeometry().maxGainDbi(frequencyHz);
	}

	public double gainDbiToward(long frequencyHz, double dx, double dy, double dz,
			float yawDeg, float pitchDeg) {
		// Rotate the world-to-target displacement into the mount's yaw/pitch frame.
		double yaw = Math.toRadians(-yawDeg);
		double rx = Math.cos(yaw) * dx - Math.sin(yaw) * dz;
		double rz = Math.sin(yaw) * dx + Math.cos(yaw) * dz;
		double pitch = Math.toRadians(-pitchDeg);
		double ry = Math.cos(pitch) * dy - Math.sin(pitch) * rz;
		double rz2 = Math.sin(pitch) * dy + Math.cos(pitch) * rz;

		if (this == WHIP) return AntennaBlockEntity.GEOMETRY.gainDbiToward(rx, ry, rz2);
		if (isHf()) return hfGeometry().gainDbiToward(frequencyHz, rx, ry, rz2);
		// The local Yagi main lobe points north (-Z).
		return yagiGeometry().gainDbiToward(frequencyHz, rx, ry, rz2, 0.0, -1.0);
	}
}
