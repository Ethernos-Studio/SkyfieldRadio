package skyfield.fabric;

import dev.groundwave.antenna.HfAntennaGeometry;
import dev.groundwave.antenna.Polarization;
import dev.groundwave.antenna.WhipGeometry;
import dev.groundwave.antenna.YagiGeometry;

/**
 * Antenna catalog. Every electrical model here is backed by NEC-2: SWR curves
 * and three-dimensional gain patterns are generated from the simulated geometry
 * (average ground for ground-mounted antennas; the dual-band Yagis use
 * free-space SWR but height-dependent average-ground gain patterns; the
 * handheld whip is free space). Local pattern coordinates are +X east, +Y up,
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
			case HF_IV_070 -> 6.5;
			case HF_LV_070 -> 0.29;
			case HF_EF_100 -> 6.0;
			case HF_DP_070, HF_FD_3B -> 10.0;
		};
	}

	/**
	 * Feed-point offset above the mount head seat for the rendered antenna model
	 * (metres). The mount renderer puts the antenna seat 0.53125 m above the
	 * adjustable head origin.
	 */
	public double mountFeedOffsetMeters() {
		return switch (this) {
			case WHIP -> 0.0;
			case YAGI_U4V7_15, YAGI_U5V3_15, YAGI_U7V4_15 -> 1.953;
			case HF_DP_070 -> 0.011;
			case HF_FD_3B -> 0.322;
			default -> 0.0;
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

	public Polarization polarizationAt(long frequencyHz) {
		if (this == WHIP) return Polarization.VERTICAL;
		if (isHf()) return hfGeometry().polarization();
		if (this == YAGI_U4V7_15 || this == YAGI_U5V3_15 || this == YAGI_U7V4_15) {
			return frequencyHz >= 430_000_000L ? Polarization.VERTICAL : Polarization.HORIZONTAL;
		}
		return Polarization.VERTICAL;
	}

	public double maxGainDbi(long frequencyHz) {
		if (this == WHIP) return AntennaBlockEntity.GEOMETRY.gainDbi();
		if (isHf()) return hfGeometry().maxGainDbi(frequencyHz);
		return yagiGeometry().maxGainDbi(frequencyHz);
	}

	public double gainDbiToward(long frequencyHz, double dx, double dy, double dz,
			float yawDeg, float pitchDeg) {
		return gainDbiToward(frequencyHz, dx, dy, dz, yawDeg, pitchDeg, 10.0);
	}

	/**
	 * Gain toward a target with the antenna mounted {@code heightAboveGround}
	 * metres above the local ground. Used by mounts/towers for height-dependent
	 * NEC patterns.
	 */
	public double gainDbiToward(long frequencyHz, double dx, double dy, double dz,
			float yawDeg, float pitchDeg, double heightAboveGround) {
		// Rotate the world-to-target displacement into the mount's yaw/pitch frame.
		double yaw = Math.toRadians(-yawDeg);
		double rx = Math.cos(yaw) * dx - Math.sin(yaw) * dz;
		double rz = Math.sin(yaw) * dx + Math.cos(yaw) * dz;
		double pitch = Math.toRadians(-pitchDeg);
		double ry = Math.cos(pitch) * dy - Math.sin(pitch) * rz;
		double rz2 = Math.sin(pitch) * dy + Math.cos(pitch) * rz;

		if (this == WHIP) return WhipGeometry.A_I_0487_MOUNTED.gainDbiToward(rx, ry, rz2, heightAboveGround);
		if (isHf()) return hfGeometry().gainDbiToward(frequencyHz, rx, ry, rz2, heightAboveGround);
		// The local Yagi main lobe points north (-Z).
		return yagiGeometry().gainDbiToward(frequencyHz, rx, ry, rz2, 0.0, -1.0, heightAboveGround);
	}
}
