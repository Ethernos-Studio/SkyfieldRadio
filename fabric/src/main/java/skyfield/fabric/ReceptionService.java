package skyfield.fabric;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import java.util.UUID;
import dev.groundwave.core.receiver.FmReceiver;
import dev.groundwave.core.receiver.SMeterAgc;
import java.util.HashMap;
import java.util.Map;
import dev.groundwave.antenna.HalfWaveDipole;
import dev.groundwave.antenna.Polarization;
import dev.groundwave.propagation.FresnelDiffraction;
import dev.groundwave.propagation.Deygout;
import dev.groundwave.propagation.SmoothEarthDiffraction;
import dev.groundwave.propagation.Atmosphere;
import dev.groundwave.propagation.Skywave;
import dev.groundwave.propagation.GroundReflection;
import dev.groundwave.core.rf.Coax;
import dev.groundwave.core.rf.RfMath;
import dev.groundwave.core.rf.SMeter;
import dev.groundwave.core.rf.RfNoise;
import dev.groundwave.noise.ReceiverNoise;
import dev.groundwave.link.LinkEngine;
import dev.groundwave.link.LinkReport;
import dev.groundwave.link.LinkRequest;
import dev.groundwave.space.Vector3;
import dev.groundwave.core.signal.Awgn;
import dev.groundwave.core.signal.Complex;
import dev.groundwave.core.signal.FmBaseband;
import dev.groundwave.core.signal.FmModulator;
import dev.groundwave.core.signal.SsbBaseband;
import dev.groundwave.core.signal.CwBaseband;
import dev.groundwave.core.signal.AmBaseband;
import dev.groundwave.core.signal.ComplexLowPass;
import dev.groundwave.audio.AudioResampler;
import skyfield.rig.Mode;
import java.lang.reflect.Method;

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
	private static final double HF_VIRTUAL_SCALE = 500.0;
	private static final double NOISE_FIGURE_DB = 6.0;
	private static final double EXTERNAL_NOISE_DB = 0.0;
	private static final double PA_EFFICIENCY = 0.5;
	private static final Map<Long, SMeterAgc> BLOCK_METERS = new HashMap<>();
	private static final Map<UUID, SMeterAgc> HANDHELD_METERS = new HashMap<>();
	private static final Map<Long, FmState> FM_STATES = new HashMap<>();
	/** Persistent per-receiver IF filter state; rebuilding it every 50 ms frame caused a 20 Hz boundary click. */
	private static final Map<Long, ComplexLowPass> HF_FILTERS = new HashMap<>();
	private static final double FM_CAPTURE_RATIO_DB = 6.0;
	private static volatile long lastCoChannelLogTick = Long.MIN_VALUE;

	private static final class FmState {
		final FmModulator modulator = new FmModulator();
		long tick = Long.MIN_VALUE;
		long offsetHz = Long.MIN_VALUE;
		Complex[] frame;
	}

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
		double groundReflectionGainDb = 0.0;
		if (horizontal <= FresnelDiffraction.radioHorizonMeters(h1, h2, kFactor)) {
			int midX = (int)Math.floor((tx.x + rx.x) * 0.5);
			int midZ = (int)Math.floor((tx.z + rx.z) * 0.5);
			groundReflectionGainDb = GroundReflection.reflectionGainDb(
				groundMaterial(level, midX, midZ), frequencyHz, horizontal, h1, h2, 0.2);
		}
		int steps = Math.clamp((int)Math.ceil(horizontal / 4.0), 8, 96);
		List<Deygout.ProfilePoint> profile = new ArrayList<>(steps + 1);
		int lastGroundY = level.hasChunkAt(txPos)
			? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, txPos.getX(), txPos.getZ())
			: level.getSeaLevel() + 1;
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
			int gx = (int)Math.floor(px);
			int gz = (int)Math.floor(pz);
			int groundY;
			// Level.getHeight returns seaLevel+1 for unloaded chunks. Using
			// that as real terrain adds a phantom 120-block ridge whenever a
			// distant chunk happens to unload. Keep the last loaded sample
			// instead so a long path does not flicker between S5 and S9.
			if (level.hasChunkAt(new BlockPos(gx, 0, gz))) {
				groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, gx, gz);
				lastGroundY = groundY;
			} else {
				groundY = lastGroundY;
			}
			double d1 = horizontal * t;
			double d2 = horizontal - d1;
			// Standard-refraction effective Earth radius (k = 4/3).
			double bulge = d1 * d2 / (2.0 * 6_371_000.0 * kFactor);
			profile.add(new Deygout.ProfilePoint(d1, groundY + bulge));
		}
		// Terrain edges and smooth-Earth diffraction are alternative loss
		// mechanisms for the same path; take the dominant one instead of
		// double-counting both.
		double deygoutLossDb = Deygout.lossDb(profile, frequencyHz);
		double diffractionLossDb = deygoutLossDb > 0.0 ? deygoutLossDb : smoothEarthLossDb;
		return diffractionLossDb - groundReflectionGainDb;
	}

	private static double antennaHeightAboveGround(Level level, BlockPos antennaPos) {
		int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, antennaPos.getX(), antennaPos.getZ());
		for (net.minecraft.core.Direction direction : net.minecraft.core.Direction.Plane.HORIZONTAL) {
			BlockPos neighbor = antennaPos.offset(direction.getStepX() * 2, 0, direction.getStepZ() * 2);
			if (level.hasChunkAt(neighbor)) {
				ground = Math.min(ground, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
					neighbor.getX(), neighbor.getZ()));
			}
		}
		return Math.max(0.5, antennaPos.getY() + 0.5 - ground);
	}

	/**
	 * A lightweight local-environment estimate from the receiver's loaded
	 * chunk: vanilla-only terrain is rural; machine-dense chunks become
	 * suburban/city for the P.372 man-made-noise term.
	 */
	private static RfNoise.Environment noiseEnvironment(Level level, BlockPos pos) {
		if (!level.hasChunkAt(pos)) {
			return RfNoise.Environment.RURAL;
		}
		int machines = 0;
		for (var be : level.getChunkAt(pos).getBlockEntities().values()) {
			var key = net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType());
			if (key != null && !key.getNamespace().equals("minecraft")) {
				machines++;
			}
		}
		return machines >= 12 ? RfNoise.Environment.CITY
			: machines >= 3 ? RfNoise.Environment.SUBURBAN : RfNoise.Environment.RURAL;
	}

	private static GroundReflection.Material groundMaterial(Level level, int x, int z) {
		if (!level.hasChunkAt(new BlockPos(x, 0, z))) {
			return GroundReflection.GRASS;
		}
		int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		var state = level.getBlockState(new BlockPos(x, groundY - 1, z));
		String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
		if (state.getFluidState().is(net.minecraft.tags.FluidTags.WATER) || path.contains("water")) {
			return GroundReflection.WATER;
		}
		if (path.contains("ice") || path.contains("snow")) {
			return GroundReflection.ICE;
		}
		if (path.contains("sand") || path.contains("gravel")) {
			return GroundReflection.SAND;
		}
		if (path.contains("stone") || path.contains("deepslate") || path.contains("cobble")
			|| path.contains("andesite") || path.contains("diorite") || path.contains("granite")) {
			return GroundReflection.ROCK;
		}
		return GroundReflection.GRASS;
	}

	static Result receive(Level level, TransceiverBlockEntity receiver) {
		return receive(level, receiver, SAMPLES);
	}

	static Result receive(Level level, TransceiverBlockEntity receiver, int samples) {
		if (receiver.transmitting && !receiver.receivesWhileTransmitting()) return null;
		// A receiver needs a connected antenna and at least some energy.
		AntennaEndpoint rxAntenna = receiver.rxAntenna();
		if (rxAntenna == null || receiver.energyStorage.amount <= 0L) {
			return null;
		}
		return receiveAt(level, rxAntenna.feedPoint(), receiver.getBlockPos(), receiver.getBlockPos(),
			receiver.receiveFrequencyHz(), receiver.rxCoaxMeters(), samples, null, receiver.getBlockPos().asLong(), receiver.mode);
	}

	static Result receiveHandheld(ServerPlayer player, ItemStack stack, int samples) {
		if (!HandheldStationService.isHandheld(stack) || !HandheldStationService.hasAntenna(stack)
			|| HandheldStationService.batteryEnergy(stack) <= 0L || HandheldStationService.transmitting(stack)) {
			return null;
		}
		return receiveAt(player.level(), player.getEyePosition(), player.blockPosition(), null,
			HandheldStationService.frequency(stack), 0, samples, player.getUUID(),
		0x48414E44L + player.getUUID().getLeastSignificantBits(), Mode.FM);
	}

	private static Result receiveAt(Level level, Vec3 rxAntenna, BlockPos rxHeightPos, BlockPos receiverBlockPos,
	long receiverFrequencyHz, int receiverCoaxMeters, int samples, UUID excludePlayer, long noiseSeed, Mode receiverMode) {
		int environmentIndex = switch (noiseEnvironment(level, rxHeightPos)) {
			case RURAL -> 1;
			case SUBURBAN -> 2;
			case CITY -> 3;
		};
		double noiseFloorDbm = ReceiverNoise.floor(receiverFrequencyHz, (int)receiverMode.ifBandwidthHz(),
			environmentIndex, level.getSkyDarken() < 4 ? 1.0 : 0.0, 0.0,
			level.isThundering() ? 1.0 : 0.0);
		double receiverCoaxLossDb = Coax.matchedLossDb(receiverCoaxMeters, receiverFrequencyHz);
		if (receiverBlockPos != null && level.getBlockEntity(receiverBlockPos) instanceof TransceiverBlockEntity receiverStation
			&& receiverStation.hasSharedDuplexer()) {
			receiverCoaxLossDb += dev.groundwave.core.rf.DuplexerModel.RX_INSERTION_LOSS_DB;
		}
		List<Transmitter> transmitters = new ArrayList<>();
		for (BlockPos pos : CoaxLinkIndex.radios(level)) {
			if (pos.equals(receiverBlockPos)) {
				continue;
			}
			if (!level.hasChunkAt(pos)) {
				continue;
			}
			if (!(level.getBlockEntity(pos) instanceof TransceiverBlockEntity tx) || !tx.transmitting
				|| tx.txAntenna() == null) {
				continue;
			}
			AntennaEndpoint txAnt = tx.txAntenna();
			long offsetHz = tx.frequencyHz - receiverFrequencyHz;
			if (Math.abs(offsetHz) > SAMPLE_RATE * 0.45) {
				continue;
			}
		Vec3 txAntenna = txAnt.feedPoint();
			double dx = rxAntenna.x - txAntenna.x;
			double dy = rxAntenna.y - txAntenna.y;
			double dz = rxAntenna.z - txAntenna.z;
			double distance = Math.max(1.0, Math.sqrt(dx * dx + dy * dy + dz * dz));
			double txGainDbi = txAnt.gainDbiToward(dx, dy, dz, tx.frequencyHz);
			double rxGainDbi = receiverAntennaGainDbi(level, receiverBlockPos, -dx, -dy, -dz, receiverFrequencyHz);
			Skywave.Result hfSky = tx.frequencyHz >= Skywave.MIN_HF_HZ && tx.frequencyHz <= Skywave.MAX_HF_HZ
				? skywaveFor(level, txAntenna, rxAntenna, tx.frequencyHz) : null;
			if (hfSky != null && hfSky.supported()) {
				double horizontal = Math.hypot(dx, dz);
				if (horizontal > 1.0e-6) {
					double el = hfSky.takeoffElevationRad();
					double ux = dx / horizontal, uz = dz / horizontal;
					double sx = ux * Math.cos(el), sy = Math.sin(el), sz = uz * Math.cos(el);
					txGainDbi = txAnt.gainDbiToward(sx * 32.0, sy * 32.0, sz * 32.0, tx.frequencyHz);
					rxGainDbi = receiverAntennaGainDbi(level, receiverBlockPos,
						-sx * 32.0, sy * 32.0, -sz * 32.0, receiverFrequencyHz);
				}
			}
			double pathLossDb;
			if (tx.frequencyHz >= Skywave.MIN_HF_HZ && tx.frequencyHz <= Skywave.MAX_HF_HZ) {
				pathLossDb = hfSky != null && hfSky.supported() ? hfSky.lossDb()
					: hfPathLoss(level, txAntenna, rxAntenna, txAnt.getBlockPos(), rxHeightPos,
						tx.frequencyHz, tx.foldedPowerWatts());
			} else {
				Double gatewayLoss = groundwaveVhfLoss(level, txAntenna, rxAntenna, rxHeightPos,
					tx.frequencyHz, tx.foldedPowerWatts());
				pathLossDb = gatewayLoss != null ? gatewayLoss
					: FresnelDiffraction.freeSpaceLossDb(distance, tx.frequencyHz)
						+ terrainDiffractionLossDb(level, txAntenna, rxAntenna, txAnt.getBlockPos(), rxHeightPos, tx.frequencyHz);
			}
			double txSwr = txAnt.swrAtCurrentModel(tx.frequencyHz);
			double tunerLossDb = txAnt instanceof At100BlockEntity atu ? atu.insertionLossDb(tx.frequencyHz) : 0.0;
			Polarization txPol = txAnt.polarizationAt(tx.frequencyHz);
			Polarization rxPol = receiverPolarization(level, receiverBlockPos, receiverFrequencyHz);
			double polLossDb = hfSky != null && hfSky.supported() ? 0.0 : polarizationLossDb(txPol, rxPol);
			double eirpDbm = RfMath.wattsToDbm(tx.foldedPowerWatts())
				- Coax.matchedLossDb(tx.txCoaxMeters(), tx.frequencyHz) - RfMath.mismatchLossDb(txSwr)
				- tx.duplexerLossDb() - tunerLossDb
				+ txGainDbi - polLossDb;
			double receivedDbm = eirpDbm - pathLossDb + rxGainDbi - receiverCoaxLossDb;
			double[] audio = tx.mode == Mode.CW ? tx.cwKeying(samples) : tx.transmitAudio(samples);
			if (audio == null) {
				// PTT without microphone/WAV data is an unmodulated carrier, not a hidden beep.
				audio = new double[samples];
			}
			if (!modesCompatible(receiverMode, tx.mode)) continue;
			transmitters.add(new Transmitter(offsetHz, receivedDbm, audio, tx.getBlockPos().asLong(), tx.mode));
		}
		if (level instanceof ServerLevel serverLevel) {
			for (ServerPlayer player : serverLevel.getServer().getPlayerList().getPlayers()) {
				if (player.level() != level || player.getUUID().equals(excludePlayer)) {
					continue;
				}
				ItemStack handheld = player.getMainHandItem();
				if (!HandheldStationService.isHandheld(handheld) || !HandheldStationService.transmitting(handheld)
					|| !HandheldStationService.hasAntenna(handheld)
					|| HandheldStationService.batteryEnergy(handheld) <= 0L) {
					continue;
				}
				long txFrequency = HandheldStationService.frequency(handheld);
				long offsetHz = txFrequency - receiverFrequencyHz;
				if (Math.abs(offsetHz) > SAMPLE_RATE * 0.45) {
					continue;
				}
				Vec3 txAntenna = player.getEyePosition();
				double dx = rxAntenna.x - txAntenna.x;
				double dy = rxAntenna.y - txAntenna.y;
				double dz = rxAntenna.z - txAntenna.z;
			double distance = Math.max(1.0, Math.sqrt(dx * dx + dy * dy + dz * dz));
			double txGainDbi = AntennaBlockEntity.handheldGainDbiToward(dx, dy, dz);
			double rxGainDbi = receiverAntennaGainDbi(level, receiverBlockPos, -dx, -dy, -dz, receiverFrequencyHz);
				double pathLossDb;
				if (txFrequency >= Skywave.MIN_HF_HZ && txFrequency <= Skywave.MAX_HF_HZ) {
					pathLossDb = hfPathLoss(level, txAntenna, rxAntenna, player.blockPosition(), rxHeightPos,
						txFrequency, HandheldStationService.foldedPowerWatts(handheld));
				} else {
					Double gatewayLoss = groundwaveVhfLoss(level, txAntenna, rxAntenna, rxHeightPos,
						txFrequency, HandheldStationService.foldedPowerWatts(handheld));
					pathLossDb = gatewayLoss != null ? gatewayLoss
						: FresnelDiffraction.freeSpaceLossDb(distance, txFrequency)
							+ terrainDiffractionLossDb(level, txAntenna, rxAntenna, player.blockPosition(), rxHeightPos, txFrequency);
				}
				double txSwr = AntennaBlockEntity.handheldSwrAt(txFrequency);
				boolean skywavePath = txFrequency >= Skywave.MIN_HF_HZ && txFrequency <= Skywave.MAX_HF_HZ
					&& skywaveFor(level, txAntenna, rxAntenna, txFrequency).supported();
				double polLossDb = skywavePath ? 0.0
					: polarizationLossDb(Polarization.VERTICAL, receiverPolarization(level, receiverBlockPos, receiverFrequencyHz));
				double eirpDbm = RfMath.wattsToDbm(HandheldStationService.foldedPowerWatts(handheld))
					- RfMath.mismatchLossDb(txSwr) + txGainDbi - polLossDb;
				double receivedDbm = eirpDbm - pathLossDb + rxGainDbi - receiverCoaxLossDb;
				double[] audio = HandheldStationService.transmitAudio(player, samples);
				if (audio == null) {
					audio = new double[samples];
				}
				if (!modesCompatible(receiverMode, Mode.FM)) continue;
				transmitters.add(new Transmitter(offsetHz, receivedDbm, audio,
					player.getUUID().getMostSignificantBits() ^ player.getUUID().getLeastSignificantBits(), Mode.FM));
			}
		}
		if (level instanceof ServerLevel serverLevel) {
			addHamRadioTransmitters(serverLevel, rxAntenna, rxHeightPos, receiverFrequencyHz,
				receiverCoaxLossDb, samples, transmitters);
			addCwBeacons(serverLevel, rxAntenna, rxHeightPos, receiverBlockPos, receiverFrequencyHz,
				receiverMode, receiverCoaxLossDb, samples, transmitters);
		}
		if (transmitters.isEmpty()) {
			return null;
		}
		if (transmitters.stream().allMatch(t -> t.mode() == Mode.FM || t.mode() == Mode.NFM)) {
			transmitters = applyFmCapture(transmitters, level.getGameTime());
		}

		Complex[] baseband = new Complex[samples];
		Arrays.fill(baseband, Complex.ZERO);
		long gameTick = level.getGameTime();
		if (FM_STATES.size() > 8192) FM_STATES.clear();
		for (Transmitter transmitter : transmitters) {
			long phaseKey = noiseSeed ^ Long.rotateLeft(transmitter.key(), 23);
			FmState state = FM_STATES.computeIfAbsent(phaseKey, ignored -> new FmState());
			Complex[] signal;
			if (transmitter.mode() == Mode.FM || transmitter.mode() == Mode.NFM) {
				if (state.tick == gameTick && state.frame != null && state.offsetHz == transmitter.offsetHz()
					&& state.frame.length == transmitter.audio().length) {
					signal = state.frame;
				} else {
					signal = state.modulator.modulate(transmitter.audio(), SAMPLE_RATE, DEVIATION_HZ, transmitter.offsetHz());
					state.tick = gameTick;
					state.offsetHz = transmitter.offsetHz();
					state.frame = signal;
				}
			} else {
				signal = switch (transmitter.mode()) {
					case USB -> SsbBaseband.modulate(voiceBandLimitTx(transmitter.audio()), SAMPLE_RATE, transmitter.offsetHz(), true);
					case LSB -> SsbBaseband.modulate(voiceBandLimitTx(transmitter.audio()), SAMPLE_RATE, transmitter.offsetHz(), false);
					case CW -> CwBaseband.modulate(transmitter.audio(), SAMPLE_RATE, transmitter.offsetHz());
					case AM -> AmBaseband.modulate(transmitter.audio(), SAMPLE_RATE, transmitter.offsetHz(), 0.8);
					default -> new Complex[samples];
				};
			}
			double amplitude = Math.pow(10.0, transmitter.receivedDbm() / 20.0);
			for (int i = 0; i < samples; i++) {
				baseband[i] = baseband[i].add(signal[i].scale(amplitude));
			}
		}
		Awgn.add(baseband, Math.pow(10.0, noiseFloorDbm / 10.0), 0x5EEDL + noiseSeed + receiverFrequencyHz);
		// Audio/IF path must pass the full 5 kHz deviation plus SSTV/data sidebands.
		// The legacy 15 kHz setting was a 7.5 kHz three-pole ComplexLowPass and
		// removed several dB of 5-7 kHz sidebands, breaking SSTV decoding.
		SMeterAgc agc = receiverBlockPos != null
			? BLOCK_METERS.computeIfAbsent(receiverBlockPos.asLong(), ignored -> new SMeterAgc())
			: HANDHELD_METERS.computeIfAbsent(excludePlayer, ignored -> new SMeterAgc());
		if (receiverMode == Mode.FM || receiverMode == Mode.NFM) {
			if (level.getGameTime() % 20L == 0L) org.slf4j.LoggerFactory.getLogger("Skyfield Radio").info(
				"Skyfield dsp path=FM receiverMode={} frequencyHz={} txCount={} txModes={}",
				receiverMode, receiverFrequencyHz, transmitters.size(),
				transmitters.stream().map(t -> t.mode().name() + "@" + t.offsetHz() + "Hz/" + String.format(java.util.Locale.ROOT, "%.1fdBm", t.receivedDbm())).toList());
			FmReceiver.Result result = new FmReceiver(SAMPLE_RATE, DEVIATION_HZ,
				FM_AUDIO_IF_HZ, 8.0, 2.0, 1024).receive(baseband, noiseFloorDbm);
			double smoothedDbm = agc.update(result.signalPowerDbm());
			SMeter meter = SMeter.of(smoothedDbm, true);
			return new Result(true, smoothedDbm, result.snrDb(), meter.sUnits(), meter.display(), result.squelched(), result.audio());
		}
		// HF narrowband modes: SSB product detection, CW BFO product detection,
		// or AM envelope detection. The receiver mode was already checked against
		// every transmitter before they were added to the baseband sum.
		double ifCutoff = switch (receiverMode) {
			case USB, LSB -> 2_400.0;
			case CW -> 1_000.0;      // passes the 700 Hz BFO sidetone and keying sidebands
			case AM -> 4_500.0;
			default -> receiverMode.ifBandwidthHz() / 2.0;
		};
		// AM is envelope-detected around its carrier. The steep 4-pole low-pass
		// used for SSB/CW has strong phase shift between carrier and audio
		// sidebands (0..4.5 kHz), which distorts the envelope at zero beat.
		// Keep the pre-envelope AM path nearly flat; reject adjacent channels
		// gently after envelope detection instead.
		if (HF_FILTERS.size() > 512) HF_FILTERS.clear();
		long hfFilterKey = noiseSeed * 0x9E3779B97F4A7C15L + receiverMode.ordinal();
		ComplexLowPass ifFilter = HF_FILTERS.computeIfAbsent(hfFilterKey,
			ignored -> receiverMode == Mode.AM
				? new ComplexLowPass(8_000.0, SAMPLE_RATE, 1)
				: new ComplexLowPass(ifCutoff, SAMPLE_RATE, 4));
		Complex[] filtered = ifFilter.process(baseband);
		// AM envelope detection is defined for a unit-amplitude carrier. The
		// received baseband is scaled to real dBm power, so normalise by its
		// mean carrier magnitude before calling AmBaseband.demodulate.
		double carrierMagnitude = 0.0;
		if (receiverMode == Mode.AM) {
			for (Complex sample : filtered) carrierMagnitude += sample.abs();
			carrierMagnitude = Math.max(1.0e-12, carrierMagnitude / Math.max(1, filtered.length));
		}
		double[] demod = switch (receiverMode) {
			case USB, LSB -> SsbBaseband.demodulate(filtered, SAMPLE_RATE, 0.0);
			case CW -> CwBaseband.demodulate(filtered, SAMPLE_RATE, CwBaseband.SIDETONE_HZ);
			case AM -> {
				// Slow carrier reference per sample avoids frame-boundary gain jumps
				// (which sounded like periodic clicks) and still follows real fading.
				double[] am = new double[filtered.length];
				for (int i = 0; i < filtered.length; i++) {
					double env = filtered[i].abs();
					// Use the frame's measured carrier average; do not run an
					// envelope tracker here, because it would remove the voice
					// envelope itself. Frame-boundary clicks came from the old
					// RMS/DC-block stage, which AM no longer goes through.
					am[i] = Math.clamp((env / Math.max(1.0e-12, carrierMagnitude) - 1.0) / 0.8, -1.0, 1.0);
				}
				yield am;
			}
			default -> new double[samples];
		};
		double power = 0.0;
		for (int i = 0; i < samples; i++) power += filtered[i].abs() * filtered[i].abs();
		double powerDbm = 10.0 * Math.log10(Math.max(1.0e-20, power / Math.max(1, samples)));
		double snrDb = Math.max(0.0, powerDbm - noiseFloorDbm);
		double smoothedDbm = agc.update(powerDbm);
		SMeter meter = SMeter.of(smoothedDbm, true);
		if (receiverMode == Mode.USB || receiverMode == Mode.LSB) demod = conditionHfAudio(demod);
		if (receiverMode == Mode.AM) demod = lowPassAudio(demod, 4_500.0, 1);
		if (level.getGameTime() % 20L == 0L) {
			double demodRms = 0.0;
			for (double v : demod) demodRms += v * v;
			demodRms = Math.sqrt(demodRms / Math.max(1, demod.length));
			org.slf4j.LoggerFactory.getLogger("Skyfield Radio").info(
				"Skyfield dsp path=HF receiverMode={} frequencyHz={} txCount={} txModes={} carrier={} demodRms={} powerDbm={} snrDb={}",
				receiverMode, receiverFrequencyHz, transmitters.size(),
				transmitters.stream().map(t -> t.mode().name() + "@" + t.offsetHz() + "Hz/" + String.format(java.util.Locale.ROOT, "%.1fdBm", t.receivedDbm())).toList(),
				carrierMagnitude, demodRms, powerDbm, snrDb);
		}
		for (int i = 0; i < demod.length; i++) demod[i] = Math.clamp(demod[i], -1.0, 1.0);
		return new Result(true, smoothedDbm, snrDb, meter.sUnits(), meter.display(), snrDb < 6.0, demod);
	}

	/**
	 * Wideband FM capture effect: a co-channel signal dominating the combined
	 * interference by at least 6 dB captures the detector. Otherwise the
	 * signals interfere; a tiny deterministic oscillator offset makes two
	 * otherwise identical carriers beat instead of adding as one clean carrier.
	 */
	private static List<Transmitter> applyFmCapture(List<Transmitter> all, long gameTick) {
		if (all.size() <= 1) return all;
		Transmitter strongest = null;
		double strongestPower = 0.0, totalPower = 0.0;
		for (Transmitter transmitter : all) {
			double power = Math.pow(10.0, transmitter.receivedDbm() / 10.0);
			totalPower += power;
			if (power > strongestPower) {
				strongestPower = power;
				strongest = transmitter;
			}
		}
		double restPower = Math.max(0.0, totalPower - strongestPower);
		boolean captured = strongest != null && restPower > 0.0
			&& 10.0 * Math.log10(strongestPower / restPower) >= FM_CAPTURE_RATIO_DB;
		if (gameTick % 20L == 0L && lastCoChannelLogTick != gameTick) {
			lastCoChannelLogTick = gameTick;
			org.slf4j.LoggerFactory.getLogger("Skyfield Radio").info(
				"Skyfield co-channel tx={} strongestDbm={} restDbm={} capture={}",
				all.size(), strongest == null ? 0.0 : strongest.receivedDbm(), restPower <= 0.0 ? -200.0
					: 10.0 * Math.log10(restPower), captured);
		}
		if (captured) return List.of(strongest);
		List<Transmitter> interfered = new ArrayList<>(all.size());
		for (Transmitter transmitter : all) {
			long oscillatorOffset = Math.floorMod(transmitter.key(), 5L) - 2L;
			interfered.add(new Transmitter(transmitter.offsetHz() + oscillatorOffset,
				transmitter.receivedDbm(), transmitter.audio(), transmitter.key(), transmitter.mode()));
		}
		return interfered;
	}

	private static void addHamRadioTransmitters(ServerLevel level, Vec3 rxAntenna, BlockPos rxHeightPos,
			long receiverFrequencyHz, double receiverCoaxLossDb, int samples, List<Transmitter> out) {
		List<Object[]> rows;
		try {
			Class<?> c = Class.forName("radio.RadioInterop");
			Method m = c.getMethod("externalTransmitters", ServerLevel.class);
			@SuppressWarnings("unchecked") List<Object[]> value = (List<Object[]>)m.invoke(null, level);
			rows = value;
		} catch (Throwable absentOrIncompatible) {
			return;
		}
		if (!rows.isEmpty() && !HAMRADIO_BRIDGE_LOGGED) {
			HAMRADIO_BRIDGE_LOGGED = true;
			org.slf4j.LoggerFactory.getLogger("Skyfield Radio").info(
				"Cross-mod bridge received {} HamRadio FM transmitter(s)", rows.size());
		}
		for (Object[] row : rows) {
			try {
				long txFrequency = ((Number)row[5]).longValue();
				long offsetHz = txFrequency - receiverFrequencyHz;
				if (Math.abs(offsetHz) > SAMPLE_RATE * 0.45) continue;
				Vec3 txAntenna = new Vec3(((Number)row[2]).doubleValue(), ((Number)row[3]).doubleValue(),
					((Number)row[4]).doubleValue());
				double dx = rxAntenna.x - txAntenna.x;
				double dy = rxAntenna.y - txAntenna.y;
				double dz = rxAntenna.z - txAntenna.z;
				double distance = Math.max(1.0, Math.sqrt(dx * dx + dy * dy + dz * dz));
				double txGainDbi = HalfWaveDipole.gainDbi(dx, dy, dz);
				double rxGainDbi = HalfWaveDipole.gainDbi(-dx, -dy, -dz);
				double watts = ((Number)row[6]).doubleValue();
				double pathLossDb;
				if (txFrequency >= Skywave.MIN_HF_HZ && txFrequency <= Skywave.MAX_HF_HZ) {
					pathLossDb = hfPathLoss(level, txAntenna, rxAntenna, BlockPos.containing(txAntenna), rxHeightPos, txFrequency, watts);
				} else {
					Double gatewayLoss = groundwaveVhfLoss(level, txAntenna, rxAntenna, rxHeightPos, txFrequency, watts);
					pathLossDb = gatewayLoss != null ? gatewayLoss
						: FresnelDiffraction.freeSpaceLossDb(distance, txFrequency)
							+ terrainDiffractionLossDb(level, txAntenna, rxAntenna,
								BlockPos.containing(txAntenna), rxHeightPos, txFrequency);
				}
				double receivedDbm = RfMath.wattsToDbm(watts) + txGainDbi - pathLossDb + rxGainDbi - receiverCoaxLossDb;
				double[] audio = ((double[])row[7]).clone();
				if (audio.length != samples) audio = AudioResampler.linear(audio, samples);
				Mode txMode = Mode.FM;
				if (row.length > 8 && row[8] instanceof String modeName) {
					try { txMode = Mode.valueOf(modeName); } catch (IllegalArgumentException ignored) { }
				}
				out.add(new Transmitter(offsetHz, receivedDbm, audio,
					((UUID)row[0]).getMostSignificantBits() ^ ((UUID)row[0]).getLeastSignificantBits(), txMode));
			} catch (RuntimeException ignored) {
			}
		}
	}

	private static void addCwBeacons(ServerLevel level, Vec3 rxAntenna, BlockPos rxHeightPos, BlockPos receiverBlockPos,
			long receiverFrequencyHz, Mode receiverMode, double receiverCoaxLossDb, int samples,
			List<Transmitter> out) {
		if (receiverMode != Mode.CW) return;
		long offsetHz = CwBeaconBlockEntity.FREQUENCY_HZ - receiverFrequencyHz;
		if (Math.abs(offsetHz) > SAMPLE_RATE * 0.45) return;
		for (BlockPos pos : BeaconIndex.beacons(level)) {
			if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof CwBeaconBlockEntity beacon) || !beacon.enabled) continue;
			Vec3 txPoint = new Vec3(pos.getX() + 0.5, pos.getY() + 1.7, pos.getZ() + 0.5);
			double dx = rxAntenna.x - txPoint.x;
			double dy = rxAntenna.y - txPoint.y;
			double dz = rxAntenna.z - txPoint.z;
			double txGainDbi = 1.5; // built-in low-power vertical wire element
			double rxGainDbi = receiverAntennaGainDbi(level, receiverBlockPos, -dx, -dy, -dz, receiverFrequencyHz);
			double pathLossDb = hfPathLoss(level, txPoint, rxAntenna, pos, rxHeightPos,
				CwBeaconBlockEntity.FREQUENCY_HZ, 5.0);
			boolean skywavePath = skywaveFor(level, txPoint, rxAntenna, CwBeaconBlockEntity.FREQUENCY_HZ).supported();
			double polLossDb = skywavePath ? 0.0
				: polarizationLossDb(Polarization.VERTICAL, receiverPolarization(level, receiverBlockPos, receiverFrequencyHz));
			double receivedDbm = RfMath.wattsToDbm(5.0) + txGainDbi - pathLossDb + rxGainDbi - receiverCoaxLossDb - polLossDb;
			out.add(new Transmitter(offsetHz, receivedDbm, beacon.keying(samples, level.getGameTime()),
				pos.asLong(), Mode.CW));
		}
	}

	private static double antennaSwr(Level level, BlockPos antennaPos, long frequencyHz) {
		return level.getBlockEntity(antennaPos) instanceof AntennaEndpoint antenna
			? antenna.swrAtCurrentModel(frequencyHz)
			: AntennaBlockEntity.swrAt(frequencyHz);
	}

	/**
	 * HF: skywave uses a virtual globe scale so ordinary map distances are not
	 * interpreted as hundreds of kilometres. Day/night ionosphere comes from
	 * the world clock. When no skywave hop is supported (the near range or an
	 * above-MUF frequency), fall back to the groundwave/terrain path instead of
	 * silencing the whole band.
	 */
	private static double hfPathLoss(Level level, Vec3 tx, Vec3 rx, BlockPos txPos, BlockPos rxPos,
			long frequencyHz, double foldedPowerWatts) {
		double dx = rx.x - tx.x;
		double dy = rx.y - tx.y;
		double dz = rx.z - tx.z;
		Skywave.Result sky = skywaveFor(level, tx, rx, frequencyHz);
		if (sky.supported()) return sky.lossDb();
		Double gatewayLoss = groundwaveVhfLoss(level, tx, rx, rxPos, frequencyHz, foldedPowerWatts);
		if (gatewayLoss != null) return gatewayLoss;
		double distance = Math.max(1.0, Math.sqrt(dx * dx + dy * dy + dz * dz));
		return FresnelDiffraction.freeSpaceLossDb(distance, frequencyHz)
			+ terrainDiffractionLossDb(level, tx, rx, txPos, rxPos, frequencyHz);
	}

	private static Skywave.Result skywaveFor(Level level, Vec3 tx, Vec3 rx, long frequencyHz) {
		double horizontalDistance = Math.hypot(rx.x - tx.x, rx.z - tx.z);
		Skywave.Profile profile = level.getSkyDarken() < 4 ? Skywave.Profile.DAY : Skywave.Profile.NIGHT;
		return Skywave.evaluate(frequencyHz, horizontalDistance * HF_VIRTUAL_SCALE, profile);
	}

	private static double blockAntennaGainDbi(Level level, BlockPos antennaPos, double dx, double dy, double dz, long frequencyHz) {
		if (antennaPos != null && level.getBlockEntity(antennaPos) instanceof AntennaEndpoint antenna) {
			return antenna.gainDbiToward(dx, dy, dz, frequencyHz);
		}
		return HalfWaveDipole.gainDbi(dx, dy, dz);
	}

	private static double receiverAntennaGainDbi(Level level, BlockPos receiverBlockPos, double dx, double dy, double dz, long frequencyHz) {
		if (receiverBlockPos != null
			&& level.getBlockEntity(receiverBlockPos) instanceof TransceiverBlockEntity receiver
			&& receiver.rxAntenna() != null) {
			AntennaEndpoint antenna = receiver.rxAntenna();
			return antenna.gainDbiToward(dx, dy, dz, frequencyHz);
		}
		if (receiverBlockPos == null) return AntennaBlockEntity.handheldGainDbiToward(dx, dy, dz);
		return HalfWaveDipole.gainDbi(dx, dy, dz);
	}

	private static final double CROSS_POLARIZATION_ISOLATION_DB = 20.0;

	private static double polarizationLossDb(Polarization tx, Polarization rx) {
		return tx == rx ? 0.0 : CROSS_POLARIZATION_ISOLATION_DB;
	}

	private static Polarization receiverPolarization(Level level, BlockPos receiverBlockPos, long frequencyHz) {
		if (receiverBlockPos != null) {
			if (level.getBlockEntity(receiverBlockPos) instanceof TransceiverBlockEntity receiver
				&& receiver.rxAntenna() != null) {
				return receiver.rxAntenna().polarizationAt(frequencyHz);
			}
			if (level.getBlockEntity(receiverBlockPos) instanceof AntennaEndpoint antenna) {
				return antenna.polarizationAt(frequencyHz);
			}
		}
		return Polarization.VERTICAL;
	}
	private static volatile boolean HAMRADIO_BRIDGE_LOGGED;

	private static Double groundwaveVhfLoss(Level level, Vec3 txAntenna, Vec3 rxAntenna, BlockPos rxHeightPos,
			long frequencyHz, double transmitPowerWatts) {
		if (!(level instanceof ServerLevel serverLevel)
			|| frequencyHz < 30_000_000L || frequencyHz > 3_000_000_000L) {
			return null;
		}
		LinkReport report = LinkEngine.evaluate(new SkyfieldGroundwaveWorld(serverLevel, rxHeightPos),
			new LinkRequest(toVector(txAntenna), toVector(rxAntenna), frequencyHz, transmitPowerWatts, 0.0, 0.0,
				(int)IF_BANDWIDTH_HZ, 0.0, level.isThundering() ? 1.0 : 0.0));
		return report.supported() ? report.pathLossDb() : null;
	}

	private static Vector3 toVector(Vec3 point) {
		return new Vector3(point.x, point.y, point.z);
	}

	record Result(boolean hasSignal, double signalDbm, double snrDb, double sUnits, String sMeterText, boolean squelched, double[] audio) {
	}

	private static boolean modesCompatible(Mode receiver, Mode transmitter) {
		if (receiver == Mode.FM || receiver == Mode.NFM) return transmitter == Mode.FM || transmitter == Mode.NFM;
		return receiver == transmitter;
	}

	private static double[] lowPassAudio(double[] input, double cutoffHz, int stages) {
		double alpha = 1.0 - Math.exp(-2.0 * Math.PI * cutoffHz / SAMPLE_RATE);
		double[] state = new double[Math.max(1, stages)];
		double[] out = new double[input.length];
		if (input.length > 0) java.util.Arrays.fill(state, input[0]);
		for (int i = 0; i < input.length; i++) {
			double x = input[i];
			for (int s = 0; s < state.length; s++) {
				state[s] += (x - state[s]) * alpha;
				x = state[s];
			}
			out[i] = x;
		}
		return out;
	}

	/** Transmit-side 300–2400 Hz voice band limit, removing DC before the Hilbert SSB modulator. */
	private static double[] voiceBandLimitTx(double[] input) {
		double[] out = new double[input.length];
		double hp = 0.0, lp = 0.0;
		double hpAlpha = 1.0 / (1.0 + 2.0 * Math.PI * 300.0 / SAMPLE_RATE);
		double lpAlpha = 1.0 - Math.exp(-2.0 * Math.PI * 2_400.0 / SAMPLE_RATE);
		for (int i = 0; i < input.length; i++) {
			hp = hpAlpha * (hp + input[i] - (i > 0 ? input[i - 1] : 0.0));
			lp += (hp - lp) * lpAlpha;
			out[i] = lp;
		}
		return out;
	}

	/** Voice-band DC block + RMS normalisation for SSB/AM after product detection. */
	private static double[] conditionHfAudio(double[] input) {
		double[] out = new double[input.length];
		double prevIn = input.length > 0 ? input[0] : 0.0, prevOut = 0.0;
		double sum = 0.0;
		for (int i = 0; i < input.length; i++) {
			double y = input[i] - prevIn + 0.997 * prevOut;
			prevIn = input[i]; prevOut = y; out[i] = y; sum += y * y;
		}
		double rms = Math.sqrt(sum / Math.max(1, input.length));
		if (rms < 1.0e-8) return new double[input.length];
		double gain = Math.min(1.0e6, 0.18 / rms);
		for (int i = 0; i < out.length; i++) out[i] *= gain;
		return out;
	}

	private record Transmitter(long offsetHz, double receivedDbm, double[] audio, long key, Mode mode) {
	}

	private static final double FM_AUDIO_IF_HZ = 46_000.0;
}
