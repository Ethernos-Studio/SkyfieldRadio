package skyfield.fabric;

import dev.groundwave.antenna.HalfWaveDipole;
import dev.groundwave.antenna.Polarization;
import dev.groundwave.core.rf.Coax;
import dev.groundwave.core.rf.RfMath;
import dev.groundwave.core.rf.SMeter;
import dev.groundwave.core.signal.Awgn;
import dev.groundwave.core.signal.Complex;
import dev.groundwave.core.signal.ComplexLowPass;
import dev.groundwave.core.signal.Fft;
import dev.groundwave.core.signal.FmBaseband;
import dev.groundwave.core.signal.SsbBaseband;
import dev.groundwave.noise.ReceiverNoise;
import dev.groundwave.propagation.Skywave;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import skyfield.rig.Mode;

/**
 * WebSDR wideband front-end + multi-client channel demodulator.
 * All Minecraft world reads, TX audio buffer consumption and DSP run on the server tick thread.
 * HTTP worker threads only read immutable snapshots and thread-safe session queues.
 */
final class WebSdrService {
	static final int AUDIO_SAMPLE_RATE = 48_000;
	static final int SPECTRUM_BINS = 1024;
	static final int FFT_SIZE = 4096;
	private static final int PCM_QUEUE_CAPACITY = 12; // 600 ms server-side audio buffer

	/** Immutable-ish snapshot consumed by HTTP threads (fields volatile, updated on server tick). */
	static final class PortalNode {
		final String ip;
		final String posText;
		final String dimension;
		volatile boolean hasModule;
		volatile boolean powered;
		volatile boolean antennaConnected;
		volatile long centerHz = 145_000_000L;
		volatile long tuneHz = 145_100_000L;
		volatile int spanHz = 192_000;
		volatile String mode = "FM";
		volatile int clients;
		volatile double[] spectrumDb = initialSpectrum();

		PortalNode(String ip, String posText, String dimension) {
			this.ip = ip;
			this.posText = posText;
			this.dimension = dimension;
		}
	}

	static final class SessionRx {
		final String key;
		final String ip;
		final String sid;
		volatile long lastSeenMs = System.currentTimeMillis();
		volatile long lastAudioPollMs = 0L;
		volatile long tuneHz = 145_100_000L;
		volatile String mode = "FM";
		volatile double bwKhz = 0.0;
		volatile double squelchDb = 0.0;
		volatile double gainDb = 26.0;
		volatile double cwPitchHz = 700.0;
		volatile long requestCenterHz = -1L;

		// DSP state (server tick thread only)
		final ArrayBlockingQueue<byte[]> pcmQueue = new ArrayBlockingQueue<>(PCM_QUEUE_CAPACITY);
		String filterKey = "";
		ComplexLowPass ifFilter;
		double noiseEnbwFraction = 0.001;
		double ncoRe = 1.0, ncoIm = 0.0;
		double bfoPhase;
		double fmDeemph;
		double carrierEnv = -1.0;
		double agcGain = 1.0;
		double gateGain = 1.0;
		int squelchHold;
		long seenLoEpoch = Long.MIN_VALUE;
		double lastSignalDbm = -130.0;
		double lastSnrDb = -20.0;
		boolean lastSquelched = false;

		SessionRx(String key, String ip, String sid) {
			this.key = key;
			this.ip = ip;
			this.sid = sid;
		}
	}

	private static final class NodeState {
		String ip;
		ServerLevel level;
		BlockPos pos;
		NetworkServerBlockEntity be;
		long posKey;
		long centerHz = 145_000_000L;
		int spanHz = 192_000;
		long loEpoch;
		double[] spectrumDb = initialSpectrum();
	}

	private static final class OscState {
		double phase;
		double ctcssPhase;
		double cwEnv;
	}

	private record WideTx(long key, double offsetHz, double receivedDbm, Mode mode,
			double[] audio48k, double ctcssHz) {
	}

	private static final Map<String, PortalNode> PORTAL_NODES = new ConcurrentHashMap<>();
	private static final Map<String, SessionRx> SESSIONS = new ConcurrentHashMap<>();
	private static final Map<String, NodeState> NODE_STATES = new HashMap<>();
	private static final Map<Long, OscState> OSC_CACHE = new HashMap<>();
	private static final Map<String, Integer> NODE_SPAN_REQUESTS = new ConcurrentHashMap<>();

	private static Method hamRadioMethod;
	private static boolean hamRadioMethodLookedUp;

	private WebSdrService() {
	}

	static void clearAll() {
		PORTAL_NODES.clear();
		SESSIONS.clear();
		NODE_STATES.clear();
		NODE_SPAN_REQUESTS.clear();
		OSC_CACHE.clear();
	}

	static int portalNodeCount() {
		return PORTAL_NODES.size();
	}

	static List<PortalNode> portalNodes() {
		List<PortalNode> list = new ArrayList<>(PORTAL_NODES.values());
		list.sort((a, b) -> a.ip.compareToIgnoreCase(b.ip));
		return list;
	}

	static PortalNode findNode(String ip) {
		return PORTAL_NODES.get(ip);
	}

	static int activeSessionCount() {
		return SESSIONS.size();
	}

	static long nodeCenterHz(NetworkServerBlockEntity be) {
		PortalNode pn = PORTAL_NODES.get(be.assignedIp());
		return pn != null ? pn.centerHz : 145_000_000L;
	}

	static SessionRx touchSession(String ip, String sid, Map<String, String> params) {
		final String sessionId = validSid(sid) ? sid : "default";
		PortalNode pn = PORTAL_NODES.get(ip);
		if (pn == null) return null;
		String key = ip + "|" + sessionId;
		SessionRx s = SESSIONS.computeIfAbsent(key, k -> {
			SessionRx created = new SessionRx(k, ip, sessionId);
			created.tuneHz = pn.tuneHz;
			created.mode = pn.mode;
			return created;
		});
		s.lastSeenMs = System.currentTimeMillis();
		if (params != null) {
			Long tune = parseLongParam(params.get("tune"));
			if (tune != null) {
				s.tuneHz = Math.clamp(tune, NetworkServerBlockEntity.MIN_FREQ_HZ, NetworkServerBlockEntity.MAX_FREQ_HZ);
				pn.tuneHz = s.tuneHz;
			}
			String mode = params.get("mode");
			if (mode != null && isValidMode(mode)) {
				s.mode = mode.toUpperCase(Locale.ROOT);
				pn.mode = s.mode;
			}
			Long center = parseLongParam(params.get("center"));
			if (center != null) {
				s.requestCenterHz = Math.clamp(center, NetworkServerBlockEntity.MIN_FREQ_HZ, NetworkServerBlockEntity.MAX_FREQ_HZ);
			}
			Long span = parseLongParam(params.get("span"));
			if (span != null) NODE_SPAN_REQUESTS.put(ip, normalizeSpan(span.intValue()));
			Double bw = parseDoubleParam(params.get("bw"));
			if (bw != null) s.bwKhz = Math.clamp(bw, 0.0, 40.0);
			Double sql = parseDoubleParam(params.get("sql"));
			if (sql != null) s.squelchDb = Math.clamp(sql, 0.0, 45.0);
			Double gain = parseDoubleParam(params.get("gain"));
			if (gain != null) s.gainDb = Math.clamp(gain, 0.0, 50.0);
			Double cw = parseDoubleParam(params.get("cw"));
			if (cw != null) s.cwPitchHz = Math.clamp(cw, 300.0, 1_500.0);
		}
		return s;
	}

	static SessionRx findSession(String ip, String sid) {
		return SESSIONS.get(ip + "|" + (validSid(sid) ? sid : "default"));
	}

	static void touchAudio(String ip, String sid) {
		SessionRx s = findSession(ip, sid);
		if (s != null) {
			long now = System.currentTimeMillis();
			s.lastAudioPollMs = now;
			s.lastSeenMs = now;
		}
	}

	private static boolean validSid(String sid) {
		return sid != null && sid.length() >= 4 && sid.length() <= 64 && sid.matches("[A-Za-z0-9_\\-]+");
	}

	private static boolean isValidMode(String m) {
		return switch (m.toUpperCase(Locale.ROOT)) {
			case "FM", "NFM", "AM", "USB", "LSB", "CW" -> true;
			default -> false;
		};
	}

	private static Long parseLongParam(String s) {
		if (s == null || s.isBlank()) return null;
		try { return Long.parseLong(s.trim()); } catch (NumberFormatException e) { return null; }
	}

	private static Double parseDoubleParam(String s) {
		if (s == null || s.isBlank()) return null;
		try { return Double.parseDouble(s.trim()); } catch (NumberFormatException e) { return null; }
	}

	private static int normalizeSpan(int span) {
		return switch (span) {
			case 96_000, 384_000 -> span;
			default -> 192_000;
		};
	}

	private static long clampCenter(long requested, int spanHz) {
		long half = (long)(spanHz * 0.5);
		long lo = NetworkServerBlockEntity.MIN_FREQ_HZ + half;
		long hi = NetworkServerBlockEntity.MAX_FREQ_HZ - half;
		return Math.clamp(requested, lo, Math.max(lo, hi));
	}

	private static double[] initialSpectrum() {
		double[] d = new double[SPECTRUM_BINS];
		Arrays.fill(d, -135.0);
		return d;
	}

	/** END_SERVER_TICK hook: zero cost unless the global web server is running. */
	static void tick(MinecraftServer mcServer) {
		if (!WebSdrHttpServer.isRunning()) {
			if (!PORTAL_NODES.isEmpty() || !SESSIONS.isEmpty()) clearAll();
			return;
		}
		long nowMs = System.currentTimeMillis();
		Iterator<Map.Entry<String, SessionRx>> sit = SESSIONS.entrySet().iterator();
		while (sit.hasNext()) {
			if (nowMs - sit.next().getValue().lastSeenMs > 20_000L) sit.remove();
		}

		java.util.Set<String> presentIps = new java.util.HashSet<>();
		Map<String, NodeState> frameNodes = new HashMap<>();
		for (ServerLevel level : mcServer.getAllLevels()) {
			for (BlockPos pos : NetworkServerIndex.servers(level)) {
				if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof NetworkServerBlockEntity be)) continue;
				String ip = be.assignedIp();
				presentIps.add(ip);
				PortalNode pn = PORTAL_NODES.computeIfAbsent(ip, k -> new PortalNode(k,
					pos.getX() + ", " + pos.getY() + ", " + pos.getZ(), level.dimension().identifier().toString()));
				pn.hasModule = be.hasModule();
				pn.powered = be.isPoweredNow();
				pn.antennaConnected = be.isAntennaConnected();
				int cnt = 0;
				for (SessionRx s : SESSIONS.values()) {
					if (s.ip.equals(ip) && nowMs - s.lastSeenMs < 10_000L) cnt++;
				}
				pn.clients = cnt;

				// Only nodes with module + power + active web viewers consume DSP time.
				if (!pn.hasModule || !pn.powered) continue;
				NodeState ns = NODE_STATES.get(ip);
				if (ns == null) {
					ns = new NodeState();
					ns.ip = ip;
					ns.centerHz = 145_000_000L;
					NODE_STATES.put(ip, ns);
				}
				ns.level = level;
				ns.pos = pos.immutable();
				ns.be = be;
				ns.posKey = pos.asLong();
				pn.centerHz = ns.centerHz;
				pn.spanHz = ns.spanHz;

				// Apply pending span change.
				Integer reqSpan = NODE_SPAN_REQUESTS.remove(ip);
				if (reqSpan != null && reqSpan != ns.spanHz) {
					ns.spanHz = normalizeSpan(reqSpan);
					ns.loEpoch++;
					pn.spanHz = ns.spanHz;
				}
				// Apply pending explicit center request (LO center button).
				for (SessionRx s : SESSIONS.values()) {
					if (s.ip.equals(ip) && s.requestCenterHz >= 0L) {
						long nc = clampCenter(s.requestCenterHz, ns.spanHz);
						if (nc != ns.centerHz) {
							ns.centerHz = nc;
							ns.loEpoch++;
							pn.centerHz = nc;
						}
						s.requestCenterHz = -1L;
					}
				}
				frameNodes.put(ip, ns);
			}
		}
		// Remove nodes that no longer exist in loaded chunks.
		PORTAL_NODES.keySet().removeIf(ip -> !presentIps.contains(ip));
		NODE_STATES.keySet().removeIf(ip -> !PORTAL_NODES.containsKey(ip));

		// Group active sessions by IP and run one wideband frame per active node.
		Map<String, List<SessionRx>> grouped = new HashMap<>();
		for (SessionRx s : SESSIONS.values()) {
			PortalNode pn = PORTAL_NODES.get(s.ip);
			if (pn == null || !pn.hasModule || !pn.powered) continue;
			grouped.computeIfAbsent(s.ip, k -> new ArrayList<>()).add(s);
		}
		for (Map.Entry<String, List<SessionRx>> e : grouped.entrySet()) {
			NodeState ns = frameNodes.get(e.getKey());
			if (ns != null) {
				runNode(ns, e.getValue(), nowMs);
				PortalNode pn = PORTAL_NODES.get(ns.ip);
				if (pn != null) {
					pn.centerHz = ns.centerHz;
					pn.spanHz = ns.spanHz;
					pn.spectrumDb = ns.spectrumDb;
				}
			}
		}
	}

	private static void runNode(NodeState ns, List<SessionRx> sessions, long nowMs) {
		int spanHz = ns.spanHz;
		double sr = spanHz;
		int n = spanHz / 20;
		int decim = spanHz / AUDIO_SAMPLE_RATE;

		// Retune shared LO when a viewer's tuning cursor falls outside the ±40% useful passband.
		for (SessionRx s : sessions) {
			if (Math.abs(s.tuneHz - ns.centerHz) > sr * 0.40) {
				long nc = clampCenter(s.tuneHz, spanHz);
				if (nc != ns.centerHz) {
					ns.centerHz = nc;
					ns.loEpoch++;
				}
			}
		}
		long centerHz = ns.centerHz;

		AntennaEndpoint ant = ns.be.rxAntenna();
		boolean antOk = ant != null && ns.be.isAntennaConnected();
		Vec3 rxPoint = antOk ? ant.feedPoint() : Vec3.atCenterOf(ns.pos);
		BlockPos rxHeightPos = antOk ? ant.getBlockPos() : ns.pos;

		Complex[] iq = new Complex[n];
		Arrays.fill(iq, Complex.ZERO);

		int envIndex = ReceptionService.noiseEnvironmentIndex(ns.level, rxHeightPos);
		// RTL2832U front-end NF (~3.5 dB above ITU-R reference floor).
		double noiseFloorDbm = ReceiverNoise.floor(centerHz, spanHz, envIndex,
			ns.level.getSkyDarken() < 4 ? 1.0 : 0.0, 0.0, ns.level.isThundering() ? 1.0 : 0.0) + 3.5;
		double noiseLinear = Math.pow(10.0, noiseFloorDbm / 10.0);

		if (antOk) {
			Polarization rxPol = ant.polarizationAt(centerHz);
			double coaxLossDb = Coax.matchedLossDb(ns.be.totalCoaxMeters(), centerHz);
			if (ns.level.getBlockEntity(ns.be.antennaPos) instanceof DuplexerBlockEntity) {
				coaxLossDb += dev.groundwave.core.rf.DuplexerModel.RX_INSERTION_LOSS_DB;
			}
			double mismatchLossDb = RfMath.mismatchLossDb(ant.swrAtCurrentModel(centerHz));
			List<WideTx> transmitters = collectTransmitters(ns.level, rxPoint, rxHeightPos, ant, rxPol,
				centerHz, sr, coaxLossDb + mismatchLossDb, ns.posKey);
			Map<Long, Complex[]> analyticCache = new HashMap<>();
			if (OSC_CACHE.size() > 4096) OSC_CACHE.clear();
			for (WideTx tx : transmitters) {
				OscState osc = OSC_CACHE.computeIfAbsent(tx.key(), k -> new OscState());
				double amp = Math.pow(10.0, tx.receivedDbm() / 20.0);
				synthInto(iq, tx, amp, sr, osc, analyticCache);
			}
		}
		Awgn.add(iq, noiseLinear, (centerHz * 31L) ^ (ns.level.getGameTime() * 0x9E3779B97F4A7C15L) ^ ns.posKey);

		// 4096-point Hann-windowed FFT with coherent gain correction → dBm per bin.
		Complex[] fftIn = new Complex[FFT_SIZE];
		int start = Math.max(0, (n - FFT_SIZE) / 2);
		for (int i = 0; i < FFT_SIZE; i++) {
			double w = 0.5 * (1.0 - Math.cos(2.0 * Math.PI * i / (FFT_SIZE - 1)));
			Complex v = iq[start + i];
			fftIn[i] = new Complex(v.re() * 2.0 * w, v.im() * 2.0 * w);
		}
		double[] rawSpectrum = Fft.complexPowerSpectrumDb(fftIn);
		double[] prev = ns.spectrumDb;
		double[] smoothed = new double[SPECTRUM_BINS];
		int group = FFT_SIZE / SPECTRUM_BINS;
		for (int b = 0; b < SPECTRUM_BINS; b++) {
			double bestPower = 0.0;
			for (int k = 0; k < group; k++) {
				double p = Math.pow(10.0, rawSpectrum[b * group + k] / 10.0);
				if (p > bestPower) bestPower = p;
			}
			double db = 10.0 * Math.log10(Math.max(1e-30, bestPower));
			smoothed[b] = prev[b] * 0.30 + db * 0.70;
		}
		ns.spectrumDb = smoothed;

		int processedAudio = 0;
		for (SessionRx s : sessions) {
			if (nowMs - s.lastSeenMs > 15_000L) continue;
			boolean audioActive = nowMs - s.lastAudioPollMs < 1_500L;
			if (audioActive && processedAudio >= 6) audioActive = false;
			demodulateSession(s, iq, centerHz, sr, n, decim, noiseLinear, ns.loEpoch, audioActive);
			if (audioActive) processedAudio++;
		}
	}

	private static List<WideTx> collectTransmitters(ServerLevel level, Vec3 rxPoint, BlockPos rxHeightPos,
			AntennaEndpoint rxAnt, Polarization rxPol, long centerHz, double sr, double rxLossDb, long rxKey) {
		List<WideTx> out = new ArrayList<>();
		for (BlockPos pos : CoaxLinkIndex.radios(level)) {
			if (!level.hasChunkAt(pos) || pos.asLong() == rxKey) continue;
			if (!(level.getBlockEntity(pos) instanceof TransceiverBlockEntity tx)
				|| !tx.isRadiatingNow() || tx.txAntenna() == null) continue;
			long txFreq = tx.frequencyHz;
			double offsetHz = txFreq - centerHz;
			if (Math.abs(offsetHz) > sr * 0.47) continue;
			AntennaEndpoint txAnt = tx.txAntenna();
			Vec3 txPoint = txAnt.feedPoint();
			double dx = rxPoint.x - txPoint.x, dy = rxPoint.y - txPoint.y, dz = rxPoint.z - txPoint.z;
			boolean hfBand = txFreq >= Skywave.MIN_HF_HZ && txFreq <= Skywave.MAX_HF_HZ;
			Skywave.Result hfSky = hfBand ? ReceptionService.skywaveFor(level, txPoint, rxPoint, txFreq) : null;
			boolean skywavePath = hfSky != null && hfSky.supported();
			double txGainDbi, rxGainDbi;
			if (skywavePath) {
				double horizontal = Math.hypot(dx, dz);
				if (horizontal < 1.0e-6) {
					txGainDbi = txAnt.gainDbiToward(dx, dy, dz, txFreq);
					rxGainDbi = antSafeGain(rxAnt, -dx, -dy, -dz, centerHz);
				} else {
					double el = hfSky.takeoffElevationRad();
					double ux = dx / horizontal, uz = dz / horizontal;
					double sx = ux * Math.cos(el), sy = Math.sin(el), sz = uz * Math.cos(el);
					txGainDbi = txAnt.gainDbiToward(sx * 32.0, sy * 32.0, sz * 32.0, txFreq);
					rxGainDbi = antSafeGain(rxAnt, -sx * 32.0, sy * 32.0, -sz * 32.0, centerHz);
				}
			} else if (hfBand) {
				txGainDbi = ReceptionService.groundWaveAzimuthGainDbi(txAnt, dx, dz, txFreq);
				rxGainDbi = ReceptionService.groundWaveAzimuthGainDbi(rxAnt, -dx, -dz, centerHz);
			} else {
				txGainDbi = ReceptionService.vhfTerrestrialGainDbi(txAnt, dx, dz, txFreq);
				rxGainDbi = ReceptionService.vhfTerrestrialGainDbi(rxAnt, -dx, -dz, centerHz);
			}
			double pathLossDb;
			if (hfBand) {
				pathLossDb = skywavePath ? hfSky.lossDb()
					: ReceptionService.hfGroundWaveLoss(level, txPoint, rxPoint, txFreq, txAnt.polarizationAt(txFreq), rxPol);
			} else {
				pathLossDb = ReceptionService.vhfPathLossCached(level, txPoint, rxPoint, rxHeightPos, txFreq, tx.foldedPowerWatts());
			}
			double txSwr = txAnt.swrAtCurrentModel(txFreq);
			double tunerLossDb = txAnt instanceof At100BlockEntity atu ? atu.insertionLossDb(txFreq) : 0.0;
			double polLossDb = skywavePath ? 0.0 : ReceptionService.polarizationLossDb(txAnt.polarizationAt(txFreq), rxPol);
			double eirpDbm = RfMath.wattsToDbm(tx.foldedPowerWatts())
				- Coax.matchedLossDb(tx.txCoaxMeters(), txFreq) - RfMath.mismatchLossDb(txSwr)
				- tx.duplexerLossDb() - tunerLossDb + txGainDbi - polLossDb;
			double receivedDbm = Math.max(-190.0, eirpDbm - pathLossDb + rxGainDbi - rxLossDb);
			int samples48 = AUDIO_SAMPLE_RATE / 20;
			double[] audio = tx.mode == Mode.CW ? tx.cwKeying(samples48) : tx.transmitAudio(samples48);
			if (audio == null) audio = new double[samples48];
			double ctcss = (tx.mode == Mode.FM || tx.mode == Mode.NFM) ? tx.activeCtcssTxHz(level.getGameTime()) : 0.0;
			out.add(new WideTx(tx.getBlockPos().asLong(), offsetHz, receivedDbm, tx.mode, audio, ctcss));
		}

		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			if (player.level() != level) continue;
			ItemStack hh = player.getMainHandItem();
			if (!HandheldStationService.isHandheld(hh) || !HandheldStationService.transmitting(hh)
				|| !HandheldStationService.hasAntenna(hh) || HandheldStationService.batteryEnergy(hh) <= 0L) continue;
			long txFreq = HandheldStationService.frequency(hh);
			double offsetHz = txFreq - centerHz;
			if (Math.abs(offsetHz) > sr * 0.47) continue;
			Vec3 txPoint = player.getEyePosition();
			double dx = rxPoint.x - txPoint.x, dy = rxPoint.y - txPoint.y, dz = rxPoint.z - txPoint.z;
			boolean hf = txFreq >= Skywave.MIN_HF_HZ && txFreq <= Skywave.MAX_HF_HZ;
			double pathLossDb;
			if (hf) {
				Skywave.Result sky = ReceptionService.skywaveFor(level, txPoint, rxPoint, txFreq);
				pathLossDb = sky.supported() ? sky.lossDb()
					: ReceptionService.hfGroundWaveLoss(level, txPoint, rxPoint, txFreq, Polarization.VERTICAL, rxPol);
			} else {
				pathLossDb = ReceptionService.vhfPathLossCached(level, txPoint, rxPoint, rxHeightPos, txFreq,
					HandheldStationService.foldedPowerWatts(hh));
			}
			double txGainDbi = AntennaBlockEntity.handheldGainDbiToward(dx, dy, dz);
			double rxGainDbi = hf ? antSafeGain(rxAnt, -dx, -dy, -dz, centerHz)
				: ReceptionService.vhfTerrestrialGainDbi(rxAnt, -dx, -dz, centerHz);
			double eirp = RfMath.wattsToDbm(HandheldStationService.foldedPowerWatts(hh))
				- RfMath.mismatchLossDb(AntennaBlockEntity.handheldSwrAt(txFreq)) + txGainDbi;
			double receivedDbm = Math.max(-190.0, eirp - pathLossDb + rxGainDbi - rxLossDb);
			double[] audio = HandheldStationService.transmitAudio(player, AUDIO_SAMPLE_RATE / 20);
			if (audio == null) audio = new double[AUDIO_SAMPLE_RATE / 20];
			long key = player.getUUID().getMostSignificantBits() ^ player.getUUID().getLeastSignificantBits() ^ 0x55AA00L;
			out.add(new WideTx(key, offsetHz, receivedDbm, Mode.FM, audio, 0.0));
		}

		addHamRadioWideband(level, rxPoint, rxHeightPos, rxAnt, centerHz, sr, rxLossDb, out);
		return out;
	}

	private static double antSafeGain(AntennaEndpoint ant, double dx, double dy, double dz, long freqHz) {
		double g = ant.gainDbiToward(dx, dy, dz, freqHz);
		return Double.isFinite(g) ? Math.max(g, -40.0) : 0.0;
	}

	private static void addHamRadioWideband(ServerLevel level, Vec3 rxPoint, BlockPos rxHeightPos,
			AntennaEndpoint rxAnt, long centerHz, double sr, double rxLossDb, List<WideTx> out) {
		if (!hamRadioMethodLookedUp) {
			hamRadioMethodLookedUp = true;
			try {
				Class<?> c = Class.forName("radio.RadioInterop");
				hamRadioMethod = c.getMethod("externalTransmitters", ServerLevel.class);
			} catch (Throwable ignored) {
				hamRadioMethod = null;
			}
		}
		if (hamRadioMethod == null) return;
		try {
			@SuppressWarnings("unchecked")
			List<Object[]> rows = (List<Object[]>)hamRadioMethod.invoke(null, level);
			for (Object[] row : rows) {
				try {
					long txFrequency = ((Number)row[5]).longValue();
					double offsetHz = txFrequency - centerHz;
					if (Math.abs(offsetHz) > sr * 0.47) continue;
					Vec3 txPoint = new Vec3(((Number)row[2]).doubleValue(), ((Number)row[3]).doubleValue(), ((Number)row[4]).doubleValue());
					double dx = rxPoint.x - txPoint.x, dy = rxPoint.y - txPoint.y, dz = rxPoint.z - txPoint.z;
					double watts = ((Number)row[6]).doubleValue();
					double txGainDbi = HalfWaveDipole.gainDbi(dx, dy, dz);
					double rxGainDbi = ReceptionService.vhfTerrestrialGainDbi(rxAnt, -dx, -dz, centerHz);
					double pathLossDb = txFrequency >= Skywave.MIN_HF_HZ && txFrequency <= Skywave.MAX_HF_HZ
						? ReceptionService.skywaveFor(level, txPoint, rxPoint, txFrequency).lossDb()
						: ReceptionService.vhfPathLossCached(level, txPoint, rxPoint, rxHeightPos, txFrequency, watts);
					double receivedDbm = Math.max(-190.0, RfMath.wattsToDbm(watts) + txGainDbi - pathLossDb + rxGainDbi - rxLossDb);
					double[] rawAudio = ((double[])row[7]).clone();
					double[] audio48 = dev.groundwave.audio.AudioResampler.linear(rawAudio, AUDIO_SAMPLE_RATE / 20);
					Mode txMode = Mode.FM;
					if (row.length > 8 && row[8] instanceof String m) {
						try { txMode = Mode.valueOf(m); } catch (IllegalArgumentException ignored) { }
					}
					UUID u = (UUID)row[0];
					out.add(new WideTx(u.getMostSignificantBits() ^ u.getLeastSignificantBits() ^ 0x9911L,
						offsetHz, receivedDbm, txMode, audio48, 0.0));
				} catch (RuntimeException ignored) {
				}
			}
		} catch (Throwable ignored) {
		}
	}

	/** Synthesizes one transmitter into the shared complex baseband at sample rate {@code sr} with continuous phase. */
	private static void synthInto(Complex[] iq, WideTx tx, double amp, double sr, OscState osc,
			Map<Long, Complex[]> analyticCache) {
		double[] audio = tx.audio48k();
		int nA = audio.length;
		if (nA == 0) return;
		Mode mode = tx.mode();
		if (mode == Mode.FM || mode == Mode.NFM) {
			double[] modAudio = audio;
			if (tx.ctcssHz() > 0.0) {
				double[] ph = { osc.ctcssPhase };
				modAudio = Ctcss.mixTone(audio, tx.ctcssHz(), AUDIO_SAMPLE_RATE, ph);
				osc.ctcssPhase = ph[0];
			}
			double dev = 5_000.0;
			double twoPiSr = 2.0 * Math.PI / sr;
			double phase = osc.phase;
			int n = iq.length;
			for (int i = 0; i < n; i++) {
				double u = (double)i * nA / n;
				int idx = (int)u;
				double frac = u - idx;
				double a0 = modAudio[idx];
				double a1 = modAudio[Math.min(nA - 1, idx + 1)];
				double a = a0 + (a1 - a0) * frac;
				phase += twoPiSr * (dev * a + tx.offsetHz());
				iq[i] = iq[i].add(new Complex(Math.cos(phase) * amp, Math.sin(phase) * amp));
			}
			osc.phase = phase % (2.0 * Math.PI);
			return;
		}
		if (mode == Mode.AM) {
			double dPhase = 2.0 * Math.PI * tx.offsetHz() / sr;
			double phase = osc.phase;
			int n = iq.length;
			for (int i = 0; i < n; i++) {
				double u = (double)i * nA / n;
				int idx = (int)u;
				double frac = u - idx;
				double a = audio[idx] + (audio[Math.min(nA - 1, idx + 1)] - audio[idx]) * frac;
				double env = Math.max(0.0, 1.0 + 0.8 * a) * amp;
				phase += dPhase;
				iq[i] = iq[i].add(new Complex(Math.cos(phase) * env, Math.sin(phase) * env));
			}
			osc.phase = phase % (2.0 * Math.PI);
			return;
		}
		if (mode == Mode.CW) {
			double dPhase = 2.0 * Math.PI * tx.offsetHz() / sr;
			double alpha = 1.0 - Math.exp(-1.0 / (sr * 0.005));
			double phase = osc.phase;
			double env = osc.cwEnv;
			int n = iq.length;
			for (int i = 0; i < n; i++) {
				double u = (double)i * nA / n;
				int idx = (int)u;
				double frac = u - idx;
				double a = audio[idx] + (audio[Math.min(nA - 1, idx + 1)] - audio[idx]) * frac;
				env += (Math.clamp(a, 0.0, 1.0) - env) * alpha;
				phase += dPhase;
				double e = env * amp;
				iq[i] = iq[i].add(new Complex(Math.cos(phase) * e, Math.sin(phase) * e));
			}
			osc.phase = phase % (2.0 * Math.PI);
			osc.cwEnv = env;
			return;
		}
		// USB / LSB: analytic signal at 48 kHz, linear-interpolated to sr, shifted by carrier offset.
		Complex[] analytic = analyticCache.computeIfAbsent(tx.key(), k -> SsbBaseband.analytic(audio));
		boolean upper = mode == Mode.USB;
		double dPhase = 2.0 * Math.PI * tx.offsetHz() / sr;
		double phase = osc.phase;
		int n = iq.length;
		for (int i = 0; i < n; i++) {
			double u = (double)i * nA / n;
			int idx = Math.min(nA - 1, (int)u);
			Complex a = analytic[idx];
			double re = a.re(), im = upper ? a.im() : -a.im();
			double c = Math.cos(phase), s = Math.sin(phase);
			phase += dPhase;
			// (re + j*im) * (c + j*s) * amp
			double outRe = (re * c - im * s) * amp;
			double outIm = (re * s + im * c) * amp;
			iq[i] = iq[i].add(new Complex(outRe, outIm));
		}
		osc.phase = phase % (2.0 * Math.PI);
	}

	private static void ensureFilter(SessionRx s, double sr) {
		String key = s.mode + "|" + String.format(Locale.ROOT, "%.3f", s.bwKhz) + "|" + (long)sr
			+ "|" + String.format(Locale.ROOT, "%.1f", s.cwPitchHz);
		if (key.equals(s.filterKey) && s.ifFilter != null) return;
		s.filterKey = key;
		double cutoff;
		int stages;
		switch (s.mode) {
			case "FM" -> { cutoff = s.bwKhz > 0 ? Math.min(22_000, s.bwKhz * 1000 / 2) : 12_000; stages = 2; }
			case "NFM" -> { cutoff = s.bwKhz > 0 ? Math.min(22_000, s.bwKhz * 1000 / 2) : 9_000; stages = 2; }
			case "AM" -> { cutoff = s.bwKhz > 0 ? Math.min(12_000, s.bwKhz * 1000 / 2) : 5_000; stages = 2; }
			case "USB", "LSB" -> { cutoff = s.bwKhz > 0 ? Math.min(6_000, s.bwKhz * 1000) : 2_700; stages = 4; }
			case "CW" -> { cutoff = Math.min(2_500, Math.max(250.0, s.bwKhz > 0 ? s.bwKhz * 1000 : 450.0)); stages = 4; }
			default -> { cutoff = 12_000; stages = 2; }
		}
		cutoff = Math.min(cutoff, sr * 0.45);
		s.ifFilter = new ComplexLowPass(cutoff, sr, stages);
		// ENBW fraction via Parseval quadrature of |H(f)|^2 over [0, sr/2) (symmetric response).
		double sum = 0.0;
		int bins = 256;
		for (int k = 0; k < bins; k++) {
			double m = s.ifFilter.magnitudeAt(k * (sr / (2.0 * bins)));
			sum += m * m;
		}
		s.noiseEnbwFraction = sum / bins;
		s.ifFilter.reset();
	}

	private static void resetSessionMixer(SessionRx s) {
		s.ncoRe = 1.0;
		s.ncoIm = 0.0;
		s.bfoPhase = 0.0;
		s.carrierEnv = -1.0;
		s.pcmQueue.clear();
	}

	private static void demodulateSession(SessionRx s, Complex[] iq, long centerHz, double sr, int n, int decim,
			double noiseLinear, long loEpoch, boolean audioActive) {
		long tuneOffset = s.tuneHz - centerHz;
		if (s.seenLoEpoch != loEpoch) {
			s.seenLoEpoch = loEpoch;
			resetSessionMixer(s);
		}
		ensureFilter(s, sr);

		double dW = -2.0 * Math.PI * tuneOffset / sr;
		double wRe = Math.cos(dW), wIm = Math.sin(dW);
		double pRe = s.ncoRe, pIm = s.ncoIm;
		double bfoStep = 2.0 * Math.PI * s.cwPitchHz / sr;
		double bfoPh = s.bfoPhase;
		boolean fmLike = s.mode.equals("FM") || s.mode.equals("NFM");
		boolean cwLike = s.mode.equals("CW");

		Complex[] filtered = new Complex[n];
		double sumPower = 0.0, sumEnv = 0.0;
		for (int i = 0; i < n; i++) {
			Complex v = iq[i];
			double mRe = v.re() * pRe - v.im() * pIm;
			double mIm = v.re() * pIm + v.im() * pRe;
			// Rotate phasor p *= w.
			double npRe = pRe * wRe - pIm * wIm;
			pIm = pRe * wIm + pIm * wRe;
			pRe = npRe;
			if ((i & 511) == 511) {
				double norm = 1.0 / Math.max(1e-12, Math.hypot(pRe, pIm));
				pRe *= norm;
				pIm *= norm;
			}
			Complex y = s.ifFilter.process(new Complex(mRe, mIm));
			filtered[i] = y;
			sumPower += y.absSq();
			sumEnv += y.abs();
		}
		s.ncoRe = pRe;
		s.ncoIm = pIm;

		double avgPower = sumPower / Math.max(1, n);
		double noiseInFilter = noiseLinear * Math.max(1e-6, s.noiseEnbwFraction);
		double sigLinear = Math.max(1e-20, avgPower - noiseInFilter);
		double signalDbm = 10.0 * Math.log10(sigLinear);
		double snrDb = Math.clamp(10.0 * Math.log10(Math.max(1e-9, sigLinear / Math.max(1e-20, noiseInFilter))), -20.0, 60.0);
		s.lastSignalDbm = s.lastSignalDbm * 0.55 + signalDbm * 0.45;
		s.lastSnrDb = s.lastSnrDb * 0.55 + snrDb * 0.45;

		// Squelch with 400 ms hang + 5 ms click-free gate ramp.
		double sq = s.squelchDb;
		if (sq <= 0.0) {
			s.squelchHold = 8;
			s.lastSquelched = false;
		} else if (snrDb >= sq) {
			s.squelchHold = 8;
			s.lastSquelched = false;
		} else if (snrDb < sq - 2.0 && s.squelchHold <= 0) {
			s.lastSquelched = true;
		} else {
			if (s.squelchHold > 0) s.squelchHold--;
		}

		if (!audioActive) {
			s.bfoPhase = (bfoPh + n * bfoStep) % (2.0 * Math.PI);
			return;
		}

		double frameMeanEnv = sumEnv / Math.max(1, n);
		if (s.carrierEnv < 0.0) s.carrierEnv = Math.max(1e-12, frameMeanEnv);
		s.carrierEnv = s.carrierEnv * 0.85 + frameMeanEnv * 0.15;
		double carrierRef = Math.max(1e-12, s.carrierEnv);

		int outLen = n / decim;
		double[] audio48 = new double[outLen];
		if (fmLike) {
			double[] demod = FmBaseband.discriminate(filtered, sr, 5_000.0);
			double deAlpha = 1.0 - Math.exp(-2.0 * Math.PI * 3_800.0 / sr);
			double state = s.fmDeemph;
			for (int i = 0; i < n; i++) {
				state += (demod[i] - state) * deAlpha;
				demod[i] = state;
			}
			s.fmDeemph = state;
			for (int j = 0; j < outLen; j++) {
				double acc = 0.0;
				for (int d = 0; d < decim; d++) acc += demod[j * decim + d];
				audio48[j] = acc / decim;
			}
		} else if (cwLike) {
			for (int j = 0; j < outLen; j++) {
				double acc = 0.0;
				for (int d = 0; d < decim; d++) {
					int i = j * decim + d;
					Complex y = filtered[i];
					double v = y.re() * Math.cos(bfoPh) - y.im() * Math.sin(bfoPh);
					bfoPh += bfoStep;
					acc += v;
				}
				audio48[j] = acc / decim;
			}
			s.bfoPhase = bfoPh % (2.0 * Math.PI);
		} else {
			for (int j = 0; j < outLen; j++) {
				double acc = 0.0;
				for (int d = 0; d < decim; d++) {
					Complex y = filtered[j * decim + d];
					if (s.mode.equals("AM")) {
						acc += Math.clamp((y.abs() / carrierRef - 1.0), -1.5, 1.5);
					} else {
						acc += y.re();
					}
				}
				audio48[j] = acc / decim;
			}
		}

		// Narrowband AGC (AM/SSB/CW) + DC block + squelch ramp → Int16 PCM.
		boolean useAgc = !fmLike;
		double maxGain = Math.pow(10.0, s.gainDb / 20.0);
		double rms = 0.0;
		for (double v : audio48) rms += v * v;
		rms = Math.sqrt(rms / Math.max(1, outLen));
		double desiredGain = 1.0;
		if (useAgc) {
			desiredGain = rms > 1.0e-7 ? Math.min(maxGain, 0.22 / rms) : Math.min(maxGain, s.agcGain);
			desiredGain = Math.max(0.05, desiredGain);
		}
		double agcAlpha = useAgc ? (desiredGain < s.agcGain ? 0.35 : 0.06) : 0.0;
		double gateTarget = s.lastSquelched ? 0.0 : 1.0;
		double gateAlpha = 1.0 - Math.exp(-1.0 / (AUDIO_SAMPLE_RATE * 0.004));
		double prevIn = 0.0, prevOut = 0.0;
		if (outLen > 0) prevIn = audio48[0];

		byte[] pcm = new byte[outLen * 2];
		for (int i = 0; i < outLen; i++) {
			s.agcGain += (desiredGain - s.agcGain) * agcAlpha;
			s.gateGain += (gateTarget - s.gateGain) * gateAlpha;
			double v = audio48[i];
			if (useAgc) {
				double y = v - prevIn + 0.996 * prevOut;
				prevIn = v;
				prevOut = y;
				v = y * s.agcGain;
			}
			v = v * s.gateGain;
			v = Math.clamp(v, -1.0, 1.0);
			int sample = (int)Math.round(v * 30000.0);
			pcm[i * 2] = (byte)(sample & 0xFF);
			pcm[i * 2 + 1] = (byte)((sample >> 8) & 0xFF);
		}
		if (s.pcmQueue.remainingCapacity() == 0) s.pcmQueue.poll();
		s.pcmQueue.offer(pcm);
	}
}
