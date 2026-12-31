package skyfield.fabric;

import dev.groundwave.antenna.NecPattern;

/**
 * NEC-2 droop-angle tables for the large HF ground plane A-GP-070 (7 MHz, 4x10.5 m radials)
 * over average ground (epsr=13, sigma=0.005).
 *
 * <p>Mechanics: at the default 9.5 deg droop the feed hub sits at 2.0 m and radial tips are
 * 0.267 m above ground. When droop exceeds 9.5 deg the middle radial hub, feed point and
 * vertical radiator all rise together by lift = L*(sin(droop) - sin(9.5 deg)) while the
 * lower mast telescopes to meet the hub. Radial tips therefore never drop below 0.267 m
 * and never enter the ground. Below 9.5 deg the hub stays at 2.0 m and tips rise higher.
 *
 * <p>Simulated with the exact Groundwave calibration geometry: 6.0 m lower rod (r=18 mm,
 * 48 segments) + 4.4 m upper rod (r=12 mm, 38 segments) above the feed point and four 10.5 m
 * radials (r=17 mm, 41 segments). Generated with nec2-wasm in nec-harness/gp070/droop_sweep.mjs.
 */
public final class HfGpDroopModel {
	public static final double DEFAULT_DROOP_DEG = 9.5;
	public static final double MIN_DROOP_DEG = 0.0;
	public static final double MAX_DROOP_DEG = 45.0;
	public static final double[] SUPPORTED_DROOP_DEG = {0, 5, 9.5, 15, 20, 25, 30, 35, 40, 45};
	public static final double RADIAL_LENGTH_METERS = 10.5;
	public static final double BASE_FEED_HEIGHT_METERS = 2.0;
	public static final double RADIATOR_LENGTH_METERS = 10.4;
	private static final double[] BAND_MHZ = {7.0, 7.05, 7.1, 7.15, 7.2, 7.25, 7.3};

	private static final double[][] SWR = {
		{1.906, 1.724, 1.577, 1.469, 1.410, 1.407, 1.457}, // 0 deg
		{1.470, 1.339, 1.243, 1.202, 1.233, 1.318, 1.433}, // 5 deg
		{1.103, 1.056, 1.138, 1.249, 1.373, 1.506, 1.649}, // 9.5 deg (default)
		{1.038, 1.073, 1.176, 1.289, 1.410, 1.540, 1.677}, // 15 deg
		{1.092, 1.153, 1.246, 1.353, 1.470, 1.595, 1.728}, // 20 deg
		{1.174, 1.241, 1.330, 1.432, 1.543, 1.664, 1.792}, // 25 deg
		{1.262, 1.332, 1.419, 1.517, 1.626, 1.742, 1.866}, // 30 deg
		{1.353, 1.425, 1.511, 1.608, 1.714, 1.827, 1.947}, // 35 deg
		{1.446, 1.521, 1.607, 1.703, 1.807, 1.918, 2.035}, // 40 deg
		{1.541, 1.619, 1.706, 1.802, 1.905, 2.014, 2.128} // 45 deg
	};

	private static final double[][] EL_GAIN = {
		{-120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -6.205, -2.493, -1.033, -0.466, -0.401, -0.679, -1.223, -1.992, -2.965, -4.134, -5.500, -7.083, -8.924, -11.110, -13.828, -17.520, -23.649, -120.000},
		{-120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -6.269, -2.545, -1.065, -0.468, -0.365, -0.596, -1.084, -1.790, -2.691, -3.780, -5.063, -6.561, -8.318, -10.428, -13.079, -16.720, -22.817, -120.000},
		{-120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -6.350, -2.616, -1.119, -0.498, -0.363, -0.556, -0.999, -1.653, -2.497, -3.525, -4.743, -6.176, -7.871, -9.923, -12.525, -16.129, -22.202, -120.000},
		{-120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -6.077, -2.362, -0.895, -0.317, -0.236, -0.493, -1.010, -1.746, -2.678, -3.798, -5.111, -6.635, -8.417, -10.547, -13.214, -16.867, -22.971, -120.000},
		{-120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -5.848, -2.150, -0.713, -0.175, -0.147, -0.466, -1.055, -1.872, -2.893, -4.106, -5.514, -7.134, -9.006, -11.217, -13.953, -17.658, -23.795, -120.000},
		{-120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -5.632, -1.953, -0.545, -0.050, -0.076, -0.461, -1.127, -2.030, -3.145, -4.460, -5.973, -7.698, -9.671, -11.974, -14.787, -18.551, -24.724, -120.000},
		{-120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -5.429, -1.768, -0.391, 0.061, -0.020, -0.473, -1.218, -2.211, -3.427, -4.850, -6.477, -8.316, -10.400, -12.804, -15.703, -19.532, -25.745, -120.000},
		{-120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -5.238, -1.595, -0.249, 0.160, 0.024, -0.497, -1.323, -2.409, -3.729, -5.267, -7.014, -8.977, -11.180, -13.693, -16.683, -20.580, -26.835, -120.000},
		{-120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -5.058, -1.433, -0.117, 0.250, 0.059, -0.529, -1.436, -2.616, -4.042, -5.698, -7.572, -9.664, -11.993, -14.620, -17.703, -21.668, -27.964, -120.000},
		{-120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -120.000, -4.890, -1.282, 0.006, 0.332, 0.089, -0.565, -1.550, -2.822, -4.356, -6.130, -8.133, -10.359, -12.818, -15.559, -18.733, -22.759, -29.088, -120.000}
	};

	private static final NecPattern[] PATTERNS = buildPatterns();

	private HfGpDroopModel() { }

	private static NecPattern[] buildPatterns() {
		NecPattern[] out = new NecPattern[EL_GAIN.length];
		for (int a = 0; a < EL_GAIN.length; a++) {
			float[] grid = new float[37 * 72];
			for (int e = 0; e < 37; e++) {
				float g = (float) EL_GAIN[a][e];
				for (int az = 0; az < 72; az++) grid[e * 72 + az] = g;
			}
			out[a] = new NecPattern(grid);
		}
		return out;
	}

	public static int nearestIndex(double droopDeg) {
		double a = Double.isFinite(droopDeg) ? droopDeg : DEFAULT_DROOP_DEG;
		int best = 0;
		double bestDist = Math.abs(SUPPORTED_DROOP_DEG[0] - a);
		for (int i = 1; i < SUPPORTED_DROOP_DEG.length; i++) {
			double dist = Math.abs(SUPPORTED_DROOP_DEG[i] - a);
			if (dist < bestDist) { bestDist = dist; best = i; }
		}
		return best;
	}

	public static double normalizeDroopDeg(double droopDeg) {
		return SUPPORTED_DROOP_DEG[nearestIndex(droopDeg)];
	}

	/** Upward shift of the radial hub and feed point in metres relative to the 9.5 deg default. */
	public static double hubLiftMeters(double droopDeg) {
		double a = Math.toRadians(Double.isFinite(droopDeg) ? droopDeg : DEFAULT_DROOP_DEG);
		double lift = RADIAL_LENGTH_METERS * (Math.sin(a) - Math.sin(Math.toRadians(DEFAULT_DROOP_DEG)));
		return Math.max(0.0, lift);
	}

	/** Height of the radial hub / feed point above the block base in metres. */
	public static double feedHeightMeters(double droopDeg) {
		return BASE_FEED_HEIGHT_METERS + hubLiftMeters(droopDeg);
	}

	/** Height of the radial tips above the block base in metres (never below the default 0.267 m). */
	public static double tipHeightMeters(double droopDeg) {
		double a = Math.toRadians(Double.isFinite(droopDeg) ? droopDeg : DEFAULT_DROOP_DEG);
		return feedHeightMeters(droopDeg) - RADIAL_LENGTH_METERS * Math.sin(a);
	}

	public static double swr50(double droopDeg, long frequencyHz) {
		double mhz = frequencyHz / 1.0e6;
		if (mhz < BAND_MHZ[0] || mhz > BAND_MHZ[BAND_MHZ.length - 1]) return 99.0;
		double[] row = SWR[nearestIndex(droopDeg)];
		for (int i = 0; i < BAND_MHZ.length - 1; i++) {
			if (mhz <= BAND_MHZ[i + 1]) {
				double t = (mhz - BAND_MHZ[i]) / (BAND_MHZ[i + 1] - BAND_MHZ[i]);
				return row[i] + t * (row[i + 1] - row[i]);
			}
		}
		return row[row.length - 1];
	}

	public static double gainDbiToward(double droopDeg, double dx, double dy, double dz) {
		return PATTERNS[nearestIndex(droopDeg)].gainDbiToward(dx, dy, dz);
	}

	public static double maxGainDbi(double droopDeg) {
		return PATTERNS[nearestIndex(droopDeg)].maxGainDbi();
	}
}
