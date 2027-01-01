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
import dev.groundwave.core.receiver.SquelchGate;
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
import dev.groundwave.propagation.GroundWave;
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
	/** Parallel signal-only IF filters used to measure true post-IF signal power (excluding noise). */
	private static final Map<Long, ComplexLowPass> HF_SIGNAL_FILTERS = new HashMap<>();
	private static final Map<Long, Double> HF_NOISE_FACTORS = new HashMap<>();
	/** Persistent per-receiver FM IF filters and squelch gates (must survive across 50 ms frames). */
	private static final Map<Long, ComplexLowPass> FM_IF_FILTERS = new HashMap<>();
	private static final Map<Long, ComplexLowPass> FM_SIGNAL_FILTERS = new HashMap<>();
	private static final Map<Long, SquelchGate> FM_SQUELCH_GATES = new HashMap<>();
	private static final Map<Long, Ctcss.Detector> RX_CTCSS_DETECTORS = new HashMap<>();
	private static final Map<Long, Long> RX_CTCSS_LAST_HIT = new HashMap<>();
	private static final Map<Long, CachedEnv> ENV_CACHE = new HashMap<>();
	private static final long CTCSS_HOLD_TICKS = 10L; // 500 ms sub-audio tone squelch hang

	/** One authoritative receive evaluation per station per game tick (stateful DSP filters/CTCSS run once). */
	private record StationRxCacheKey(long posKey, long tick, int samples, long freqHz, double ctcssHz) { }
	private static final Map<StationRxCacheKey, Result> STATION_RX_CACHE = new HashMap<>();

	/** Short-lived path-loss cache so LinkEngine terrain/voxel tracing is not re-run for every listener every tick. */
	private record PathLossKey(long txKey, long rxKey, long freqHz, long powerKey, boolean thunder) { }
	private record PathLossVal(long tick, double lossDb) { }
	private static final long PATH_LOSS_TTL_TICKS = 10L;
	private static final Map<PathLossKey, PathLossVal> PATH_LOSS_CACHE = new HashMap<>();
	private static final double FM_CAPTURE_RATIO_DB = 6.0;
	private static volatile long lastCoChannelLogTick = Long.MIN_VALUE;

	private static final class FmState {
		final FmModulator modulator = new FmModulator();
		long tick = Long.MIN_VALUE;
		long offsetHz = Long.MIN_VALUE;
		double ctcssHz = -1.0;
		double ctcssPhase;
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
	 * Local man-made noise environment index for ITU-R P.372 tables, aligned
	 * with HamRadio's 0=quiet, 1=rural, 2=suburban, 3=urban rows. Samples ground
	 * surface blocks rather than block entities, so a field of antennas is not
	 * mistaken for an urban noise source. Cached per chunk for 10 seconds.
	 */
	static int noiseEnvironmentIndex(Level level, BlockPos pos) {
		long key = ((long)(pos.getX() >> 4) << 32) ^ (pos.getZ() >> 4) & 0xFFFFFFFFL;
		long now = level.getGameTime();
		CachedEnv cached = ENV_CACHE.get(key);
		if (cached != null && now - cached.tick() < 200L) return cached.index();
		int index = computeEnvironmentIndex(level, pos);
		if (ENV_CACHE.size() > 1024) ENV_CACHE.clear();
		ENV_CACHE.put(key, new CachedEnv(now, index));
		return index;
	}

	private record CachedEnv(long tick, int index) {
	}

	private static int computeEnvironmentIndex(Level level, BlockPos pos) {
		if (!level.hasChunkAt(pos)) return 0;
		BlockPos block = BlockPos.containing(pos.getX(), pos.getY(), pos.getZ());
		int[] counts = {0, 0};
		for (int dx = -64; dx <= 64; dx += 8) {
			for (int dz = -64; dz <= 64; dz += 8) {
				if (dx * dx + dz * dz <= 64 * 64) {
					sampleSurfaceNoise(level, block.getX() + dx, block.getZ() + dz, counts);
				}
			}
		}
		int hit = counts[0], loaded = counts[1];
		if (loaded < 4) return 0;
		// 0 = quiet rural (manMade row 0), 1 = rural (row 1), 2 = suburban (row 2), 3 = urban (row 3).
		return hit * 2 >= loaded ? 3 : hit * 5 >= loaded ? 2 : hit > 0 ? 1 : 0;
	}

	private static void sampleSurfaceNoise(Level level, int x, int z, int[] counts) {
		if (!level.hasChunkAt(new BlockPos(x, level.getSeaLevel(), z))) return;
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
		var state = level.getBlockState(new BlockPos(x, y, z));
		var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock());
		String path = id.getPath();
		counts[1]++;
		if (!id.getNamespace().equals("minecraft") || path.contains("brick") || path.contains("concrete")
			|| path.contains("planks") || path.contains("terracotta") || path.contains("glass")
			|| path.contains("redstone") || path.startsWith("cut_copper")) {
			counts[0]++;
		}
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
		if (receiver.isRadiatingNow() && !receiver.receivesWhileTransmitting()) return null;
		// A receiver needs a connected antenna and at least some energy.
		AntennaEndpoint rxAntenna = receiver.rxAntenna();
		if (rxAntenna == null || receiver.energyStorage.amount <= 0L) {
			return null;
		}
		StationRxCacheKey cacheKey = new StationRxCacheKey(receiver.getBlockPos().asLong(),
			level.getGameTime(), samples, receiver.receiveFrequencyHz(), receiver.ctcssRxHz);
		if (STATION_RX_CACHE.size() > 512) STATION_RX_CACHE.clear();
		Result cached = STATION_RX_CACHE.get(cacheKey);
		if (cached != null) return cached;
		Result computed = receiveAt(level, rxAntenna.feedPoint(), receiver.getBlockPos(), receiver.getBlockPos(),
			receiver.receiveFrequencyHz(), receiver.rxCoaxMeters(), samples, null, receiver.getBlockPos().asLong(), receiver.mode);
		STATION_RX_CACHE.put(cacheKey, computed);
		return computed;
	}

	/** Clears per-receiver CTCSS detector/hold state when squelch settings change. */
	static void resetCtcssState(long receiverPosKey) {
		RX_CTCSS_DETECTORS.remove(receiverPosKey);
		RX_CTCSS_LAST_HIT.remove(receiverPosKey);
	}

	static double vhfPathLossCached(Level level, Vec3 txAntenna, Vec3 rxAntenna, BlockPos rxHeightPos,
			long frequencyHz, double powerWatts) {
		long now = level.getGameTime();
		PathLossKey key = new PathLossKey(BlockPos.containing(txAntenna).asLong(),
			(BlockPos.containing(rxAntenna).asLong() * 31L) ^ rxHeightPos.asLong(),
			frequencyHz, Math.round(powerWatts * 10.0), level.isThundering());
		PathLossVal pv = PATH_LOSS_CACHE.get(key);
		if (pv != null && now - pv.tick() >= 0L && now - pv.tick() < PATH_LOSS_TTL_TICKS) return pv.lossDb();
		if (PATH_LOSS_CACHE.size() > 4096) PATH_LOSS_CACHE.clear();
		Double gatewayLoss = groundwaveVhfLoss(level, txAntenna, rxAntenna, rxHeightPos, frequencyHz, powerWatts);
		double loss = gatewayLoss != null ? gatewayLoss
			: FresnelDiffraction.freeSpaceLossDb(Math.max(1.0, txAntenna.distanceTo(rxAntenna)), frequencyHz)
				+ terrainDiffractionLossDb(level, txAntenna, rxAntenna, BlockPos.containing(txAntenna), rxHeightPos, frequencyHz);
		PATH_LOSS_CACHE.put(key, new PathLossVal(now, loss));
		return loss;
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
		int environmentIndex = noiseEnvironmentIndex(level, rxHeightPos);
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
			if (!(level.getBlockEntity(pos) instanceof TransceiverBlockEntity tx) || !tx.isRadiatingNow()
				|| tx.txAntenna() == null) {
				continue;
			}
			AntennaEndpoint txAnt = tx.txAntenna();
			long offsetHz = tx.frequencyHz - receiverFrequencyHz;
			if (Math.abs(offsetHz) > SAMPLE_RATE * 0.45) {
				continue;
			}
			if (!modesCompatible(receiverMode, tx.mode)) continue;
		Vec3 txAntenna = txAnt.feedPoint();
			double dx = rxAntenna.x - txAntenna.x;
			double dy = rxAntenna.y - txAntenna.y;
			double dz = rxAntenna.z - txAntenna.z;
			double distance = Math.max(1.0, Math.sqrt(dx * dx + dy * dy + dz * dz));
			boolean hfBand = tx.frequencyHz >= Skywave.MIN_HF_HZ && tx.frequencyHz <= Skywave.MAX_HF_HZ;
			Skywave.Result hfSky = hfBand
				? skywaveFor(level, txAntenna, rxAntenna, tx.frequencyHz) : null;
			boolean skywavePath = hfSky != null && hfSky.supported();
			double txGainDbi, rxGainDbi;
			if (skywavePath) {
				txGainDbi = txAnt.gainDbiToward(dx, dy, dz, tx.frequencyHz);
				rxGainDbi = receiverAntennaGainDbi(level, receiverBlockPos, -dx, -dy, -dz, receiverFrequencyHz);
				double horizontal = Math.hypot(dx, dz);
				if (horizontal > 1.0e-6) {
					double el = hfSky.takeoffElevationRad();
					double ux = dx / horizontal, uz = dz / horizontal;
					double sx = ux * Math.cos(el), sy = Math.sin(el), sz = uz * Math.cos(el);
					txGainDbi = txAnt.gainDbiToward(sx * 32.0, sy * 32.0, sz * 32.0, tx.frequencyHz);
					rxGainDbi = receiverAntennaGainDbi(level, receiverBlockPos,
						-sx * 32.0, sy * 32.0, -sz * 32.0, receiverFrequencyHz);
				}
			} else if (hfBand) {
				// Terrestrial HF groundwave: use relative azimuth pattern at a valid sky
				// elevation instead of far-field pattern values below the horizon.
				txGainDbi = groundWaveAzimuthGainDbi(txAnt, dx, dz, tx.frequencyHz);
				rxGainDbi = groundWaveAzimuthGainDbi(
					level, receiverBlockPos, -dx, -dz, receiverFrequencyHz);
			} else {
				// Terrestrial VHF/UHF: ground reflection/diffraction is already modeled in
				// LinkEngine path loss. NEC far-field ground patterns have deep grazing-angle
				// nulls (-120 dBi at <=0 deg, and elevation null lobes at specific angles), so
				// looking up raw/clamped elevation caused total signal loss whenever antennas
				// were level or one antenna lay slightly below the other. Use azimuth-only
				// directivity relative to the antenna's best azimuth at a reference elevation.
				txGainDbi = vhfTerrestrialGainDbi(txAnt, dx, dz, tx.frequencyHz);
				rxGainDbi = vhfTerrestrialReceiverGainDbi(level, receiverBlockPos, -dx, -dy, -dz, receiverFrequencyHz);
			}
			Polarization txPol = txAnt.polarizationAt(tx.frequencyHz);
			Polarization rxPol = receiverPolarization(level, receiverBlockPos, receiverFrequencyHz);
			double pathLossDb;
			if (hfBand) {
				pathLossDb = skywavePath ? hfSky.lossDb()
					: hfGroundWaveLoss(level, txAntenna, rxAntenna, tx.frequencyHz, txPol, rxPol);
			} else {
				pathLossDb = vhfPathLossCached(level, txAntenna, rxAntenna, rxHeightPos,
					tx.frequencyHz, tx.foldedPowerWatts());
			}
			double txSwr = txAnt.swrAtCurrentModel(tx.frequencyHz);
			double tunerLossDb = txAnt instanceof At100BlockEntity atu ? atu.insertionLossDb(tx.frequencyHz) : 0.0;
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
			double txCtcss = (tx.mode == Mode.FM || tx.mode == Mode.NFM) ? tx.activeCtcssTxHz(level.getGameTime()) : 0.0;
			transmitters.add(new Transmitter(offsetHz, receivedDbm, audio, tx.getBlockPos().asLong(), tx.mode, txCtcss));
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
			boolean hhSky = txFrequency >= Skywave.MIN_HF_HZ && txFrequency <= Skywave.MAX_HF_HZ
				&& skywaveFor(level, txAntenna, rxAntenna, txFrequency).supported();
			double rxGainDbi = hhSky
				? receiverAntennaGainDbi(level, receiverBlockPos, -dx, -dy, -dz, receiverFrequencyHz)
				: vhfTerrestrialReceiverGainDbi(level, receiverBlockPos, -dx, -dy, -dz, receiverFrequencyHz);
				double pathLossDb;
				if (txFrequency >= Skywave.MIN_HF_HZ && txFrequency <= Skywave.MAX_HF_HZ) {
					pathLossDb = hhSky
						? skywaveFor(level, txAntenna, rxAntenna, txFrequency).lossDb()
						: hfGroundWaveLoss(level, txAntenna, rxAntenna, txFrequency,
							Polarization.VERTICAL, receiverPolarization(level, receiverBlockPos, receiverFrequencyHz));
				} else {
					pathLossDb = vhfPathLossCached(level, txAntenna, rxAntenna, rxHeightPos,
						txFrequency, HandheldStationService.foldedPowerWatts(handheld));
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
					player.getUUID().getMostSignificantBits() ^ player.getUUID().getLeastSignificantBits(), Mode.FM, 0.0));
			}
		}
		if (level instanceof ServerLevel serverLevel) {
			addHamRadioTransmitters(serverLevel, rxAntenna, rxHeightPos, receiverFrequencyHz,
				receiverCoaxLossDb, samples, receiverMode, transmitters);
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
					&& state.ctcssHz == transmitter.ctcssHz() && state.frame.length == transmitter.audio().length) {
					signal = state.frame;
				} else {
					double[] modAudio = transmitter.audio();
					if (transmitter.ctcssHz() > 0.0) {
						double[] ph = { state.ctcssPhase };
						modAudio = Ctcss.mixTone(modAudio, transmitter.ctcssHz(), SAMPLE_RATE, ph);
						state.ctcssPhase = ph[0];
					}
					signal = state.modulator.modulate(modAudio, SAMPLE_RATE, DEVIATION_HZ, transmitter.offsetHz());
					state.tick = gameTick;
					state.offsetHz = transmitter.offsetHz();
					state.ctcssHz = transmitter.ctcssHz();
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
		// Audio/IF path must pass the full 5 kHz deviation plus SSTV/data sidebands.
		// The legacy 15 kHz setting was a 7.5 kHz three-pole ComplexLowPass and
		// removed several dB of 5-7 kHz sidebands, breaking SSTV decoding.
		SMeterAgc agc = receiverBlockPos != null
			? BLOCK_METERS.computeIfAbsent(receiverBlockPos.asLong(), ignored -> new SMeterAgc())
			: HANDHELD_METERS.computeIfAbsent(excludePlayer, ignored -> new SMeterAgc());
		if (receiverMode == Mode.FM || receiverMode == Mode.NFM) {
			// Measure signal-only power through a persistent IF filter before adding noise.
			// Passing noiseFloorDbm (noise in mode.ifBandwidthHz) directly to FmReceiver while
			// injecting unscaled full-band white noise made it subtract the wrong noise power
			// from post-filter total power; weak signals went negative, got floored at 1e-300
			// and produced absurd SNR values like -2879 dB plus false squelch lockout.
			long fmKey = receiverBlockPos != null ? receiverBlockPos.asLong() : noiseSeed;
			if (FM_IF_FILTERS.size() > 512) {
				FM_IF_FILTERS.clear();
				FM_SIGNAL_FILTERS.clear();
				FM_SQUELCH_GATES.clear();
			}
			ComplexLowPass ifFilter = FM_IF_FILTERS.computeIfAbsent(fmKey,
				ignored -> new ComplexLowPass(FM_AUDIO_IF_HZ / 2.0, SAMPLE_RATE, 3));
			ComplexLowPass signalFilter = FM_SIGNAL_FILTERS.computeIfAbsent(fmKey,
				ignored -> new ComplexLowPass(FM_AUDIO_IF_HZ / 2.0, SAMPLE_RATE, 3));
			SquelchGate squelch = FM_SQUELCH_GATES.computeIfAbsent(fmKey,
				ignored -> new SquelchGate(FM_SQUELCH_THRESHOLD_DB, FM_SQUELCH_HYSTERESIS_DB));
			Complex[] sigOnly = signalFilter.process(baseband);
			double signalPower = 0.0;
			for (int i = 0; i < sigOnly.length; i++) signalPower += sigOnly[i].abs() * sigOnly[i].abs();
			signalPower /= Math.max(1, sigOnly.length);
			double powerDbm = 10.0 * Math.log10(Math.max(1.0e-20, signalPower));
			double snrDb = Math.clamp(powerDbm - noiseFloorDbm, -60.0, 80.0);
			boolean open = squelch.update(snrDb);

			// White noise variance per complex sample matching noiseFloorDbm in the channel BW.
			double noiseDensity = Math.pow(10.0, noiseFloorDbm / 10.0) / Math.max(100.0, receiverMode.ifBandwidthHz());
			Awgn.add(baseband, noiseDensity * SAMPLE_RATE, 0x5EEDL + noiseSeed + receiverFrequencyHz);
			Complex[] filtered = ifFilter.process(baseband);
			// Demodulate baseband unconditionally (sub-audio CTCSS rides on it); AudioStreamService
			// and repeater gate audio output using result.squelched(). Receiver CTCSS squelch adds
			// a tone-present requirement on top of the SNR squelch gate when configured.
			double[] audio = FmBaseband.discriminate(filtered, SAMPLE_RATE, DEVIATION_HZ);
			double rxCtcssHz = receiverBlockPos != null
				&& level.getBlockEntity(receiverBlockPos) instanceof TransceiverBlockEntity rst ? rst.ctcssRxHz : 0.0;
			if (rxCtcssHz > 0.0) {
				if (RX_CTCSS_DETECTORS.size() > 512) RX_CTCSS_DETECTORS.clear();
				Ctcss.Detector det = RX_CTCSS_DETECTORS.computeIfAbsent(receiverBlockPos.asLong(), ignored -> new Ctcss.Detector());
				det.push(audio);
				boolean toneNow = det.detected(rxCtcssHz, gameTick);
				if (toneNow) RX_CTCSS_LAST_HIT.put(receiverBlockPos.asLong(), gameTick);
				Long lastHit = RX_CTCSS_LAST_HIT.get(receiverBlockPos.asLong());
				boolean ctcssOpen = lastHit != null && gameTick - lastHit <= CTCSS_HOLD_TICKS;
				open = open && ctcssOpen;
			}
			double smoothedDbm = agc.update(powerDbm);
			SMeter meter = SMeter.of(smoothedDbm, true);
			return new Result(true, smoothedDbm, snrDb, meter.sUnits(), meter.display(), !open, audio);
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
		if (HF_FILTERS.size() > 512) {
			HF_FILTERS.clear();
			HF_SIGNAL_FILTERS.clear();
			HF_NOISE_FACTORS.clear();
		}
		long hfFilterKey = noiseSeed * 0x9E3779B97F4A7C15L + receiverMode.ordinal();
		ComplexLowPass ifFilter = HF_FILTERS.computeIfAbsent(hfFilterKey,
			ignored -> receiverMode == Mode.AM
				? new ComplexLowPass(8_000.0, SAMPLE_RATE, 1)
				: new ComplexLowPass(ifCutoff, SAMPLE_RATE, 4));
		ComplexLowPass signalFilter = HF_SIGNAL_FILTERS.computeIfAbsent(hfFilterKey,
			ignored -> receiverMode == Mode.AM
				? new ComplexLowPass(8_000.0, SAMPLE_RATE, 1)
				: new ComplexLowPass(ifCutoff, SAMPLE_RATE, 4));
		// Equivalent noise bandwidth factor (enbw / sampleRate) via Parseval integration.
		double noiseFactor = HF_NOISE_FACTORS.computeIfAbsent(hfFilterKey, key -> {
			ComplexLowPass probe = receiverMode == Mode.AM
				? new ComplexLowPass(8_000.0, SAMPLE_RATE, 1)
				: new ComplexLowPass(ifCutoff, SAMPLE_RATE, 4);
			double sum = 0.0;
			int bins = 4096;
			for (int k = 0; k < bins; k++) {
				double m = probe.magnitudeAt(k * (SAMPLE_RATE / bins));
				sum += m * m;
			}
			return sum / bins;
		});
		// Signal-only power through the same IF filter (before adding noise).
		Complex[] sigOnly = signalFilter.process(baseband);
		double signalPower = 0.0;
		for (int i = 0; i < samples; i++) signalPower += sigOnly[i].abs() * sigOnly[i].abs();
		signalPower /= Math.max(1, samples);
		// White noise variance per complex sample so that pre-filter noise spectral
		// density matches ReceiverNoise's power in the nominal IF bandwidth.
		double bwHz = Math.max(100.0, receiverMode.ifBandwidthHz());
		double noiseSpectralDensity = Math.pow(10.0, noiseFloorDbm / 10.0) / bwHz;
		Awgn.add(baseband, noiseSpectralDensity * SAMPLE_RATE, 0x5EEDL + noiseSeed + receiverFrequencyHz);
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
		double noiseInIfPower = noiseSpectralDensity * (noiseFactor * SAMPLE_RATE);
		double powerDbm = 10.0 * Math.log10(Math.max(1.0e-20, signalPower));
		double snrDb = powerDbm - 10.0 * Math.log10(Math.max(1.0e-20, noiseInIfPower));
		double smoothedDbm = agc.update(powerDbm);
		SMeter meter = SMeter.of(smoothedDbm, false);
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
		double squelchThresholdDb = switch (receiverMode) {
			case CW -> 0.0;
			case AM, USB, LSB -> 3.0;
			default -> 3.0;
		};
		return new Result(true, smoothedDbm, snrDb, meter.sUnits(), meter.display(), snrDb < squelchThresholdDb, demod);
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
				transmitter.receivedDbm(), transmitter.audio(), transmitter.key(), transmitter.mode(), transmitter.ctcssHz()));
		}
		return interfered;
	}

	private static void addHamRadioTransmitters(ServerLevel level, Vec3 rxAntenna, BlockPos rxHeightPos,
			long receiverFrequencyHz, double receiverCoaxLossDb, int samples, Mode receiverMode, List<Transmitter> out) {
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
				"Cross-mod bridge received {} HamRadio transmitter(s)", rows.size());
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
					Skywave.Result sky = skywaveFor(level, txAntenna, rxAntenna, txFrequency);
					pathLossDb = sky.supported() ? sky.lossDb()
						: hfGroundWaveLoss(level, txAntenna, rxAntenna, txFrequency, Polarization.HORIZONTAL, receiverPolarization(level, rxHeightPos, receiverFrequencyHz));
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
				if (!modesCompatible(receiverMode, txMode)) continue;
				out.add(new Transmitter(offsetHz, receivedDbm, audio,
					((UUID)row[0]).getMostSignificantBits() ^ ((UUID)row[0]).getLeastSignificantBits(), txMode, 0.0));
			} catch (RuntimeException ignored) {
			}
		}
	}

	private static double antennaSwr(Level level, BlockPos antennaPos, long frequencyHz) {
		return level.getBlockEntity(antennaPos) instanceof AntennaEndpoint antenna
			? antenna.swrAtCurrentModel(frequencyHz)
			: AntennaBlockEntity.swrAt(frequencyHz);
	}

	/**
	 * Terrestrial HF groundwave path loss between feed points. Uses coherent
	 * two-ray ground reflection plus near-field coupling (GroundWave) instead of
	 * free-space loss combined with underground far-field pattern nulls.
	 */
	static double hfGroundWaveLoss(Level level, Vec3 tx, Vec3 rx, long frequencyHz,
			Polarization txPol, Polarization rxPol) {
		double horizontal = Math.max(0.5, Math.hypot(rx.x - tx.x, rx.z - tx.z));
		double hTx = feedHeightAboveGround(level, tx);
		double hRx = feedHeightAboveGround(level, rx);
		boolean horizontalPol = !(txPol == Polarization.VERTICAL && rxPol == Polarization.VERTICAL);
		return GroundWave.pathLossDb(horizontal, hTx, hRx, frequencyHz, horizontalPol);
	}

	private static double feedHeightAboveGround(Level level, Vec3 point) {
		int bx = (int)Math.floor(point.x), bz = (int)Math.floor(point.z);
		if (!level.hasChunkAt(new BlockPos(bx, 0, bz))) return 2.0;
		double groundSurfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
		return Math.max(0.3, point.y - groundSurfaceY);
	}

	/**
	 * Azimuth directivity relative to the antenna's best direction at a 15° sky
	 * elevation, bounded to [-10, 0] dB. Preserves Yagi forward preference on
	 * groundwave links without applying near-field/grazing ground nulls.
	 */
	static double groundWaveAzimuthGainDbi(AntennaEndpoint ant, double dx, double dz, long frequencyHz) {
		if (ant == null) return 0.0;
		double dh = Math.hypot(dx, dz);
		double ux = dh < 1.0e-9 ? 0.0 : dx / dh, uz = dh < 1.0e-9 ? -1.0 : dz / dh;
		double el = Math.toRadians(15.0), ce = Math.cos(el), se = Math.sin(el);
		double gTarget = ant.gainDbiToward(ux * ce * 32.0, se * 32.0, uz * ce * 32.0, frequencyHz);
		double maxG = -200.0;
		for (int i = 0; i < 16; i++) {
			double a = i * (2.0 * Math.PI / 16.0);
			double g = ant.gainDbiToward(Math.cos(a) * ce * 32.0, se * 32.0, Math.sin(a) * ce * 32.0, frequencyHz);
			if (g > maxG) maxG = g;
		}
		if (!Double.isFinite(gTarget) || !Double.isFinite(maxG)) return 0.0;
		return Math.clamp(gTarget - maxG, -10.0, 0.0);
	}

	static double groundWaveAzimuthGainDbi(Level level, BlockPos receiverBlockPos, double dx, double dz, long frequencyHz) {
		if (receiverBlockPos != null && level.getBlockEntity(receiverBlockPos) instanceof TransceiverBlockEntity receiver
			&& receiver.rxAntenna() != null) {
			return groundWaveAzimuthGainDbi(receiver.rxAntenna(), dx, dz, frequencyHz);
		}
		return 0.0;
	}

	static Skywave.Result skywaveFor(Level level, Vec3 tx, Vec3 rx, long frequencyHz) {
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

	static double polarizationLossDb(Polarization tx, Polarization rx) {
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

	private record Transmitter(long offsetHz, double receivedDbm, double[] audio, long key, Mode mode, double ctcssHz) {
	}

	private static final double FM_AUDIO_IF_HZ = 46_000.0;
	private static final double FM_SQUELCH_THRESHOLD_DB = 8.0;
	private static final double FM_SQUELCH_HYSTERESIS_DB = 2.0;
	/** Reference sky elevation for terrestrial VHF azimuth directivity (avoids grazing/null lobes). */
	private static final double VHF_REFERENCE_EL_DEG = 10.0;

	/**
	 * Terrestrial VHF/UHF antenna gain: relative azimuth directivity at {@link #VHF_REFERENCE_EL_DEG},
	 * bounded to [-12, 0] dB relative to the antenna's best azimuth. Omnidirectional GPs score ~0 dB
	 * in every direction and at any relative height; Yagis keep forward preference and side/back rejection.
	 * Ground reflection and terrain diffraction are handled separately by the path-loss model.
	 */
	static double vhfTerrestrialGainDbi(AntennaEndpoint ant, double dx, double dz, long frequencyHz) {
		if (ant == null) return 0.0;
		double dh = Math.hypot(dx, dz);
		double ux = dh < 1.0e-9 ? 0.0 : dx / dh, uz = dh < 1.0e-9 ? -1.0 : dz / dh;
		double el = Math.toRadians(VHF_REFERENCE_EL_DEG), ce = Math.cos(el), se = Math.sin(el);
		double gTarget = ant.gainDbiToward(ux * ce * 32.0, se * 32.0, uz * ce * 32.0, frequencyHz);
		double maxG = -200.0;
		for (int i = 0; i < 36; i++) {
			double a = i * (2.0 * Math.PI / 36.0);
			double g = ant.gainDbiToward(Math.cos(a) * ce * 32.0, se * 32.0, Math.sin(a) * ce * 32.0, frequencyHz);
			if (g > maxG) maxG = g;
		}
		if (!Double.isFinite(gTarget) || !Double.isFinite(maxG)) return 0.0;
		return Math.clamp(gTarget - maxG, -12.0, 0.0);
	}

	private static double vhfTerrestrialReceiverGainDbi(Level level, BlockPos receiverBlockPos,
			double dxToTx, double dyToTx, double dzToTx, long frequencyHz) {
		if (receiverBlockPos != null
			&& level.getBlockEntity(receiverBlockPos) instanceof TransceiverBlockEntity receiver
			&& receiver.rxAntenna() != null) {
			return vhfTerrestrialGainDbi(receiver.rxAntenna(), dxToTx, dzToTx, frequencyHz);
		}
		// Handheld rubber-duck free-space pattern is smooth through the horizon (no -120 dB grazing null).
		return AntennaBlockEntity.handheldGainDbiToward(dxToTx, dyToTx, dzToTx);
	}
}
