package skyfield.fabric;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import skyfield.core.receiver.FmReceiver;
import skyfield.antenna.HalfWaveDipole;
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
			double fsplDb = 20.0 * Math.log10(distance) + 20.0 * Math.log10(tx.frequencyHz) - 147.55;
			double eirpDbm = RfMath.wattsToDbm(tx.powerWatts())
				- Coax.matchedLossDb(tx.coaxMeters, tx.frequencyHz)
				+ txGainDbi;
			double receivedDbm = eirpDbm - fsplDb + rxGainDbi - receiverCoaxLossDb;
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
