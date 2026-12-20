package skyfield.fabric;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import skyfield.core.receiver.FmReceiver;
import skyfield.antenna.HalfWaveDipole;
import skyfield.propagation.FresnelDiffraction;
import skyfield.propagation.Deygout;
import skyfield.propagation.SmoothEarthDiffraction;
import skyfield.propagation.Atmosphere;
import skyfield.propagation.Skywave;
import skyfield.core.rf.Coax;
import skyfield.core.rf.RfMath;
import skyfield.core.rf.SMeter;
import skyfield.core.signal.Awgn;
import skyfield.core.signal.Complex;
import skyfield.core.signal.FmBaseband;

/**
 * First real receive measurement for the VARadio-style vertical slice.
 * Every transmitting transceiver in the same loaded dimension is turned into
 * an FM test tone at its own carrier offset, mixed in complex baseband, then
 * passed through the real FmReceiver (IF filter, discriminator, SNR, squelch).
 * The microphone/audio sink comes later; this slice proves frequency-selective
 * reception and gives the UI a real S-meter reading.
 */
final class ReceptionService {
	private static final double SAMPLE_RATE = 48_000.0;
	private static final int SAMPLES = 4_800;
	private static final double DEVIATION_HZ = 5_000.0;
	private static final double IF_BANDWIDTH_HZ = 15_000.0;
	private static final double NOISE_FIGURE_DB = 6.0;
	private static final double EXTERNAL_NOISE_DB = 0.0;
	private static final double PA_EFFICIENCY = 0.5;

	private ReceptionService() {
	}

	/**
	 * Terrain diffraction over the effective-Earth bulge plus ITU-R P.526
	 * smooth-Earth diffraction. During a thunderstorm the temporary storm duct
	 * traps low-elevation rays, bypassing the horizon/terrain diffraction path.
	 */
	private static double terrainDiffractionLossDb(Level level, Vec3 tx, Vec3 rx, BlockPos txPos, BlockPos rxPos, long frequencyHz) {
		double dx = rx.x - tx.x;
		double dz = rx.z - tx.z;
		double horizontal = Math.sqrt(dx * dx + dz * dz);
		if (horizontal < 8.0) {
			return 0.0;
		}
		double h1 = antennaHeightAboveGround(level, txPos);
		double h2 = antennaHeightAboveGround(level, rxPos);
		Atmosphere atmosphere = level.isThundering() ? Atmosphere.STORM_DUCT : Atmosphere.STANDARD;
		double elevation = Math.atan2(rx.y - tx.y, horizontal);
		if (atmosphere.surfaceDuctPresent() && atmosphere.trapsRayAtElevation(elevation)) {
			return 0.0;
		}
		double kFactor = atmosphere.surfaceDuctPresent() ? 4.0 / 3.0
			: atmosphere.kFactorAt((h1 + h2) * 0.0005);
		double smoothEarthLossDb = SmoothEarthDiffraction.lossDb(horizontal, frequencyHz, h1, h2, kFactor);
		int steps = Math.clamp((int)Math.ceil(horizontal / 4.0), 8, 96);
		List<Deygout.ProfilePoint> profile = new ArrayList<>(steps + 1);
		for (int i = 0; i <= steps; i++) {
			double t = i / (double)steps;
			if (i == 0) {
				profile.add(new Deygout.ProfilePoint(0.0, tx.y));
				continue;
			}
			if (i == steps) {
				profile.add(new Deygout.ProfilePoint(horizontal, rx.y));
				continue;
			}
			double px = tx.x + dx * t;
			double pz = tx.z + dz * t;
			int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				(int)Math.floor(px), (int)Math.floor(pz));
			double d1 = horizontal * t;
			double d2 = horizontal - d1;
			// Standard-refraction effective Earth radius (k = 4/3).
			double bulge = d1 * d2 / (2.0 * 6_371_000.0 * kFactor);
			profile.add(new Deygout.ProfilePoint(d1, groundY + bulge));
		}
		// Terrain edges and smooth-Earth diffraction are alternative loss
		// mechanisms for the same path; take the dominant one instead of
		// double-counting both.
		return Math.max(Deygout.lossDb(profile, frequencyHz), smoothEarthLossDb);
	}

	private static double antennaHeightAboveGround(Level level, BlockPos antennaPos) {
		int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, antennaPos.getX(), antennaPos.getZ());
		for (net.minecraft.core.Direction direction : net.minecraft.core.Direction.Plane.HORIZONTAL) {
			ground = Math.min(ground, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				antennaPos.getX() + direction.getStepX() * 2, antennaPos.getZ() + direction.getStepZ() * 2));
		}
		return Math.max(0.5, antennaPos.getY() + 0.5 - ground);
	}

	static Result receive(Level level, TransceiverBlockEntity receiver) {
		return receive(level, receiver, SAMPLES);
	}

	static Result receive(Level level, TransceiverBlockEntity receiver, int samples) {
		// A receiver needs a connected antenna and at least some energy.
		if (receiver.antennaPos == null || receiver.energyStorage.amount <= 0L
			|| !(level.getBlockEntity(receiver.antennaPos) instanceof AntennaBlockEntity)) {
			return null;
		}
		double noiseFloorDbm = RfMath.noiseFloorDbm(IF_BANDWIDTH_HZ, NOISE_FIGURE_DB, EXTERNAL_NOISE_DB);
		double receiverCoaxLossDb = Coax.matchedLossDb(receiver.coaxMeters, receiver.frequencyHz);
		List<Transmitter> transmitters = new ArrayList<>();
		for (BlockPos pos : CoaxLinkIndex.radios(level)) {
			if (pos.equals(receiver.getBlockPos())) {
				continue;
			}
			if (!level.hasChunkAt(pos)) {
				continue;
			}
			if (!(level.getBlockEntity(pos) instanceof TransceiverBlockEntity tx) || !tx.transmitting
				|| tx.antennaPos == null || !(level.getBlockEntity(tx.antennaPos) instanceof AntennaBlockEntity)) {
				continue;
			}
			long offsetHz = tx.frequencyHz - receiver.frequencyHz;
			if (Math.abs(offsetHz) > SAMPLE_RATE * 0.45) {
				continue;
			}
			Vec3 txAntenna = Vec3.atCenterOf(tx.antennaPos);
			Vec3 rxAntenna = Vec3.atCenterOf(receiver.antennaPos);
			double dx = rxAntenna.x - txAntenna.x;
			double dy = rxAntenna.y - txAntenna.y;
			double dz = rxAntenna.z - txAntenna.z;
			double distance = Math.max(1.0, Math.sqrt(dx * dx + dy * dy + dz * dz));
			double txGainDbi = HalfWaveDipole.gainDbi(dx, dy, dz);
			double rxGainDbi = HalfWaveDipole.gainDbi(-dx, -dy, -dz);
			double pathLossDb;
			if (tx.frequencyHz >= Skywave.MIN_HF_HZ && tx.frequencyHz <= Skywave.MAX_HF_HZ) {
				Skywave.Result sky = Skywave.evaluate(tx.frequencyHz, Math.sqrt(dx * dx + dz * dz), Skywave.Ionosphere.DAY);
				if (!sky.supported()) {
					continue;
				}
				pathLossDb = sky.lossDb();
			} else {
				pathLossDb = FresnelDiffraction.freeSpaceLossDb(distance, tx.frequencyHz)
					+ terrainDiffractionLossDb(level, txAntenna, rxAntenna, tx.antennaPos, receiver.antennaPos, tx.frequencyHz);
			}
			double eirpDbm = RfMath.wattsToDbm(tx.powerWatts())
				- Coax.matchedLossDb(tx.coaxMeters, tx.frequencyHz)
				+ txGainDbi;
			double receivedDbm = eirpDbm - pathLossDb + rxGainDbi - receiverCoaxLossDb;
			double[] audio = tx.transmitAudio(samples);
			if (audio == null) {
				// PTT without microphone/WAV data is an unmodulated carrier, not a hidden beep.
				audio = new double[samples];
			}
			transmitters.add(new Transmitter(offsetHz, receivedDbm, audio));
		}
		if (transmitters.isEmpty()) {
			return null;
		}

		Complex[] baseband = new Complex[samples];
		Arrays.fill(baseband, Complex.ZERO);
		for (Transmitter transmitter : transmitters) {
			Complex[] signal = FmBaseband.modulate(transmitter.audio(), SAMPLE_RATE, DEVIATION_HZ, transmitter.offsetHz());
			double amplitude = Math.pow(10.0, transmitter.receivedDbm() / 20.0);
			for (int i = 0; i < samples; i++) {
				baseband[i] = baseband[i].add(signal[i].scale(amplitude));
			}
		}
		Awgn.add(baseband, Math.pow(10.0, noiseFloorDbm / 10.0), 0x5EEDL + receiver.getBlockPos().asLong() + receiver.frequencyHz);
		FmReceiver.Result result = new FmReceiver(SAMPLE_RATE, DEVIATION_HZ, IF_BANDWIDTH_HZ, 8.0, 2.0, 1024).receive(baseband, noiseFloorDbm);
		SMeter meter = SMeter.of(result.signalPowerDbm(), true);
		return new Result(true, result.signalPowerDbm(), result.snrDb(), meter.sUnits(), meter.display(), result.squelched(), result.audio());
	}

	record Result(boolean hasSignal, double signalDbm, double snrDb, double sUnits, String sMeterText, boolean squelched, double[] audio) {
	}

	private record Transmitter(long offsetHz, double receivedDbm, double[] audio) {
	}
}
