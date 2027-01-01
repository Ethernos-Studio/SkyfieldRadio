package skyfield.fabric;

import dev.groundwave.repeater.DtmfDecoder;
import dev.groundwave.repeater.RepeaterController;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/**
 * RC-100 server-side repeater controller. Linked to a transceiver by a physical audio
 * cable (audioSourcePos) plus a coax control cable (controlUnitPos); no proximity binding.
 *
 * <p>Two link modes depending on what the transceiver can physically do:
 * <ul>
 *   <li>Full-duplex (different RX/TX frequencies plus separate feeds or a wired DL-1):
 *       real-time simultaneous repeat through Groundwave's RepeaterController policy.</li>
 *   <li>Half-duplex / same-frequency simplex: voice store-and-forward. A single half-duplex
 *       transceiver cannot transmit and listen on the same channel simultaneously, so it
 *       records a clean over (with CTCSS squelch and 400 ms hang) and then plays it back
 *       from memory at full rate with the repeater's own CTCSS mixed in.</li>
 * </ul>
 */
public final class RepeaterControllerBlockEntity extends BlockEntity {
	public static final long CAPACITY = 8_000L;
	public static final long MAX_INSERT = 1_000L;
	/** Logic supply draw per game tick (2 W). The PA draw is billed separately on the transceiver. */
	public static final long ENERGY_PER_TICK = 2L;
	private static final int FRAME_SAMPLES = 2_400;
	private static final double IDENT_FREQUENCY = 700.0;
	private static final long CTCSS_HOLD_TICKS = 10L;      // 500 ms sub-audio tone squelch hang
	private static final int RECORD_HANG_TICKS = 8;         // 400 ms squelch hang before end of over
	private static final int RECORD_TAIL_KEEP_FRAMES = 2;   // keep 100 ms trailing breath room
	private static final int MIN_RECORD_FRAMES = 4;         // ignore 200 ms-or-shorter key blips
	private static final int MAX_RECORD_FRAMES = 600;       // 30 s per transmission cap
	private static final int REPLAY_COOLDOWN_TICKS = 6;     // 300 ms channel guard after playback

	private enum SfPhase { IDLE, RECORDING, PLAYBACK, COOLDOWN }

	private final RepeaterController controller = new RepeaterController(
		new RepeaterController.Config(20 * 180, 8, 40, 20 * 600, 20 * 5, '*', '#'));
	private final DtmfDecoder dtmf = new DtmfDecoder(48_000, 20, controller::onDtmf);
	private final double[] silence = new double[FRAME_SAMPLES];
	public final SimpleEnergyStorage energyStorage = new SimpleEnergyStorage(CAPACITY, MAX_INSERT, 0L) {
		@Override
		protected void onFinalCommit() {
			RepeaterControllerBlockEntity.this.setChanged();
		}
	};

	private BlockPos lastStationPos;
	private boolean keyedLastTick;
	private boolean identWasActive;
	private String callsign = "SKYFIELD";
	private boolean[] identKeying = buildIdentKeying("SKYFIELD");
	private long statusTick = Long.MIN_VALUE;
	/** Input CTCSS tone squelch in Hz (0 = any open-squelch carrier keys the repeater). */
	private double rxCtcssHz;
	/** Outbound CTCSS tone transmitted by the repeater while keyed (0 = none). */
	private double txCtcssHz;
	private final Ctcss.Detector rxToneDetector = new Ctcss.Detector();
	private boolean rxToneOk;
	private long lastToneHitTick = -10_000L;
	private double hpX1, hpY1, hpX2, hpY2;
	private static final double HP_ALPHA = Math.exp(-2.0 * Math.PI * 260.0 / 48_000.0);

	// Store-and-forward machine state (used when transceiver cannot RX while TX)
	private SfPhase sfPhase = SfPhase.IDLE;
	private double[] recordData = new double[FRAME_SAMPLES * 80];
	private int recordSamples;
	private int recordGapTicks;
	private int playSampleIndex;
	private int playTotalSamples;
	private int cooldownTicks;
	private boolean lastFullDuplex;
	private boolean hasLastFullDuplex;
	private long identFrameIndex;
	private double identPhase;
	private String stateLabel = "空闲监听";
	private String modeLabel = "待机";

	public RepeaterControllerBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.REPEATER_CONTROLLER_ENTITY, pos, state);
	}

	public RepeaterController.State state() {
		return controller.state();
	}

	public String stateText() { return this.stateLabel; }
	public String modeText() { return this.modeLabel; }
	public boolean repeaterEnabled() { return controller.repeaterEnabled(); }
	public double rxCtcssHz() { return this.rxCtcssHz; }
	public double txCtcssHz() { return this.txCtcssHz; }
	public boolean rxToneOk() { return this.rxToneOk; }

	public void setRxCtcssHz(double hz) {
		double clean = Ctcss.sanitizeHz(hz);
		if (clean < 0.0) return;
		this.rxCtcssHz = clean;
		this.rxToneDetector.reset();
		this.rxToneOk = false;
		this.lastToneHitTick = -10_000L;
		setChanged();
	}

	public void setTxCtcssHz(double hz) {
		double clean = Ctcss.sanitizeHz(hz);
		if (clean < 0.0) return;
		this.txCtcssHz = clean;
		setChanged();
	}

	/** Two-pole 260 Hz high-pass on forwarded user audio so incoming CTCSS is not re-radiated. */
	private double[] highPassUserAudio(double[] in) {
		double[] out = new double[in.length];
		double x1 = hpX1, y1 = hpY1, x2 = hpX2, y2 = hpY2;
		for (int i = 0; i < in.length; i++) {
			double x = in[i];
			double y1n = HP_ALPHA * (y1 + x - x1);
			x1 = x; y1 = y1n;
			double y2n = HP_ALPHA * (y2 + y1n - x2);
			x2 = y1n; y2 = y2n;
			out[i] = y2n;
		}
		hpX1 = x1; hpY1 = y1; hpX2 = x2; hpY2 = y2;
		return out;
	}

	public void toggleEnabled() {
		controller.onDtmf('*');
		// Take effect immediately without waiting for an RX edge.
		resetStoreRecording();
	}

	public void requestIdent() {
		controller.onDtmf('#');
	}

	public String callsign() {
		return callsign;
	}

	public void setCallsign(String value) {
		String clean = value == null ? "" : value.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9 /-]", "");
		if (clean.isEmpty()) clean = "SKYFIELD";
		if (clean.length() > 20) clean = clean.substring(0, 20);
		callsign = clean;
		identKeying = buildIdentKeying(callsign);
		identFrameIndex = 0L;
		setChanged();
	}

	static void tick(Level level, BlockPos pos, BlockState state, RepeaterControllerBlockEntity rc) {
		if (level.isClientSide() || !(level instanceof ServerLevel serverLevel)) return;
		long now = serverLevel.getGameTime();
		if (rc.energyStorage.amount < ENERGY_PER_TICK) {
			TransceiverBlockEntity linked = rc.findStation(serverLevel, pos);
			rc.resetStoreRecording();
			if (linked != null) rc.unkeyStation(linked);
			else if (rc.keyedLastTick) rc.setStationKeyed(serverLevel, pos, false);
			rc.stateLabel = "供电不足停机";
			return;
		}
		rc.energyStorage.amount -= ENERGY_PER_TICK;
		rc.setChanged();

		TransceiverBlockEntity station = rc.findStation(serverLevel, pos);
		if (station == null) {
			rc.resetStoreRecording();
			if (rc.keyedLastTick) rc.setStationKeyed(serverLevel, pos, false);
			rc.stateLabel = "未找到音频线连接的电台";
			return;
		}
		rc.lastStationPos = station.getBlockPos();

		boolean fullDuplex = station.receivesWhileTransmitting();
		if (!rc.hasLastFullDuplex || fullDuplex != rc.lastFullDuplex) {
			rc.unkeyStation(station);
			rc.resetStoreRecording();
			rc.lastFullDuplex = fullDuplex;
			rc.hasLastFullDuplex = true;
		}
		rc.modeLabel = fullDuplex ? "实时转发·全双工" : "存储转发·半双工";

		if (fullDuplex) rc.tickFullDuplex(serverLevel, station, now);
		else rc.tickStoreForward(serverLevel, station, now);

		// Live status refresh for open RC-100 screens (clients ignore update ops without the screen).
		if (now % 10L == 0L) {
			for (ServerPlayer p : serverLevel.players()) {
				if (p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 32.0 * 32.0) {
					RepeaterPanelService.sendState(p, rc, "update");
				}
			}
		}
		if (now % 20L == 0L && rc.statusTick != now) {
			rc.statusTick = now;
			SkyfieldMod.LOGGER.info("RC-100 [{}] mode={} state={} rxTone={} keyed={} energy={} rxCtcss={} txCtcss={}",
				pos, rc.modeLabel, rc.stateLabel, rc.rxToneOk, rc.keyedLastTick, rc.energyStorage.amount, rc.rxCtcssHz, rc.txCtcssHz);
		}
	}

	/** Full-duplex real-time forwarding for radios that can hear while keyed. */
	private void tickFullDuplex(ServerLevel level, TransceiverBlockEntity station, long now) {
		ReceptionService.Result reception = ReceptionService.receive(level, station, FRAME_SAMPLES);
		boolean carrierOpen = reception != null && !reception.squelched();
		double[] rawDemod = carrierOpen ? reception.audio() : null;
		boolean rxActive = updateToneSquelch(rawDemod, carrierOpen, now);
		if (carrierOpen) this.dtmf.push(rxActive ? rawDemod : this.silence);
		else this.dtmf.push(this.silence);

		RepeaterController.Output output = this.controller.tick(rxActive);
		// tickFullDuplex is only entered when receivesWhileTransmitting() is true, which already
		// guarantees either separate RX/TX antenna feeds or a shared wired DL-1 duplexer.
		boolean splitNeedsDuplexer = false;
		boolean controlLinked = this.getBlockPos().equals(station.controlUnitPos);
		if (output.identActive() && !this.identWasActive) this.identFrameIndex = 0L;
		this.identWasActive = output.identActive();

		if (output.transmitterKeyed() && !splitNeedsDuplexer && controlLinked) {
			double[] frame;
			if (output.userAudioForwarded()) frame = this.highPassUserAudio(rawDemod != null ? rawDemod : this.silence);
			else if (output.identActive()) frame = this.identAudioFrame();
			else frame = this.silence;
			keyStation(station, frame, now);
		} else {
			unkeyStation(station);
		}
		if (!this.repeaterEnabled()) this.stateLabel = "转发已关闭";
		else if (splitNeedsDuplexer) this.stateLabel = "异频转发需 DL-1 双工器";
		else if (!controlLinked) this.stateLabel = "未接控制线";
		else {
			this.stateLabel = switch (output.state()) {
				case IDLE -> "空闲监听";
				case RECEIVING -> "实时转发中";
				case TAIL -> "尾音保持";
				case TIMEOUT -> "超时保护中";
				case IDENTIFYING -> "台标发射中";
			};
		}
	}

	/** Store-and-forward for half-duplex radios: record clean overs, then play back without collisions. */
	private void tickStoreForward(ServerLevel level, TransceiverBlockEntity station, long now) {
		boolean controlLinked = this.getBlockPos().equals(station.controlUnitPos);
		if (!controlLinked) {
			unkeyStation(station);
			resetStoreRecording();
			if (!repeaterEnabled()) controller.tick(false);
			this.stateLabel = this.repeaterEnabled() ? "未接控制线" : "转发已关闭";
			return;
		}
		if (!this.controller.repeaterEnabled()) {
			unkeyStation(station);
			resetStoreRecording();
			controller.tick(false); // keeps state IDLE while disabled
			this.stateLabel = "转发已关闭";
			return;
		}

		switch (this.sfPhase) {
			case IDLE -> {
				unkeyStation(station);
				ReceptionService.Result reception = ReceptionService.receive(level, station, FRAME_SAMPLES);
				boolean carrierOpen = reception != null && !reception.squelched();
				double[] rawDemod = carrierOpen ? reception.audio() : null;
				boolean rxActive = updateToneSquelch(rawDemod, carrierOpen, now);
				this.dtmf.push(rxActive ? rawDemod : this.silence); // DTMF '*' toggle / '#' ident
				RepeaterController.Output ctl = this.controller.tick(rxActive);
				if (!this.controller.repeaterEnabled()) {
					this.stateLabel = "转发已关闭";
					return;
				}
				if (rxActive) {
					this.sfPhase = SfPhase.RECORDING;
					this.recordSamples = 0;
					this.recordGapTicks = 0;
					appendRecord(this.highPassUserAudio(rawDemod));
					this.stateLabel = "接收录音中";
				} else if (ctl.identActive()) {
					if (!this.identWasActive) this.identFrameIndex = 0L;
					this.identWasActive = true;
					keyStation(station, identAudioFrame(), now);
					this.stateLabel = "台标发射中";
				} else {
					this.identWasActive = false;
					this.stateLabel = "空闲监听";
				}
			}
			case RECORDING -> {
				unkeyStation(station);
				ReceptionService.Result reception = ReceptionService.receive(level, station, FRAME_SAMPLES);
				boolean carrierOpen = reception != null && !reception.squelched();
				double[] rawDemod = carrierOpen ? reception.audio() : null;
				boolean rxActive = updateToneSquelch(rawDemod, carrierOpen, now);
				boolean maxReached = this.recordSamples >= MAX_RECORD_FRAMES * FRAME_SAMPLES;
				if (rxActive && !maxReached) {
					this.recordGapTicks = 0;
					appendRecord(this.highPassUserAudio(rawDemod));
					this.stateLabel = "接收录音中";
				} else if (!rxActive && this.recordGapTicks < RECORD_HANG_TICKS && !maxReached) {
					this.recordGapTicks++;
					appendRecord(this.silence); // bridge syllable pauses / brief lag dips naturally
					this.stateLabel = "接收录音中";
				} else {
					finishRecordingAndStartPlayback(station, now);
				}
			}
			case PLAYBACK -> {
				if (this.playSampleIndex >= this.playTotalSamples) {
					unkeyStation(station);
					this.recordSamples = 0;
					this.sfPhase = SfPhase.COOLDOWN;
					this.cooldownTicks = REPLAY_COOLDOWN_TICKS;
					this.controller.tick(false);
					this.stateLabel = "信道切换保护";
					return;
				}
				double[] frame = new double[FRAME_SAMPLES];
				int n = Math.min(FRAME_SAMPLES, this.playTotalSamples - this.playSampleIndex);
				System.arraycopy(this.recordData, this.playSampleIndex, frame, 0, n);
				this.playSampleIndex += n;
				keyStation(station, frame, now);
				this.controller.tick(false);
				this.stateLabel = "存储转发中";
			}
			case COOLDOWN -> {
				unkeyStation(station);
				this.controller.tick(false);
				if (--this.cooldownTicks <= 0) {
					this.sfPhase = SfPhase.IDLE;
					this.recordSamples = 0;
				}
				this.stateLabel = "信道切换保护";
			}
		}
	}

	private boolean updateToneSquelch(double[] rawDemod, boolean carrierOpen, long now) {
		if (carrierOpen && rawDemod != null) {
			this.rxToneDetector.push(rawDemod);
			if (this.rxCtcssHz > 0.0 && this.rxToneDetector.detected(this.rxCtcssHz, now)) {
				this.lastToneHitTick = now;
			}
		}
		// 500 ms tone hold bridges brief fades/speech gaps without dropping squelch.
		this.rxToneOk = this.rxCtcssHz > 0.0 && (now - this.lastToneHitTick) <= CTCSS_HOLD_TICKS;
		return carrierOpen && (this.rxCtcssHz <= 0.0 || this.rxToneOk);
	}

	private void appendRecord(double[] samples) {
		int maxSamples = MAX_RECORD_FRAMES * FRAME_SAMPLES;
		int count = Math.min(samples.length, maxSamples - this.recordSamples);
		if (count <= 0) return;
		if (this.recordData.length < this.recordSamples + count) {
			int newCap = Math.min(maxSamples, Math.max(this.recordData.length * 2, this.recordSamples + count));
			double[] grown = new double[newCap];
			System.arraycopy(this.recordData, 0, grown, 0, this.recordSamples);
			this.recordData = grown;
		}
		System.arraycopy(samples, 0, this.recordData, this.recordSamples, count);
		this.recordSamples += count;
	}

	/** Ends a recorded over and immediately keys the station with its first playback frame. */
	private void finishRecordingAndStartPlayback(TransceiverBlockEntity station, long now) {
		int trimmed = this.recordSamples - Math.max(0, this.recordGapTicks - RECORD_TAIL_KEEP_FRAMES) * FRAME_SAMPLES;
		if (trimmed < MIN_RECORD_FRAMES * FRAME_SAMPLES) {
			this.resetStoreRecording();
			this.sfPhase = SfPhase.IDLE;
			this.unkeyStation(station);
			this.stateLabel = "空闲监听";
			return;
		}
		this.playTotalSamples = trimmed;
		this.playSampleIndex = FRAME_SAMPLES;
		this.sfPhase = SfPhase.PLAYBACK;
		double[] first = new double[FRAME_SAMPLES];
		System.arraycopy(this.recordData, 0, first, 0, FRAME_SAMPLES);
		this.keyStation(station, first, now);
		this.controller.tick(false);
		this.stateLabel = "存储转发中";
	}

	private void resetStoreRecording() {
		this.sfPhase = SfPhase.IDLE;
		this.recordSamples = 0;
		this.recordGapTicks = 0;
		this.playSampleIndex = 0;
		this.playTotalSamples = 0;
		this.cooldownTicks = 0;
		this.identWasActive = false;
	}

	private void keyStation(TransceiverBlockEntity station, double[] frame, long now) {
		station.setExternalCtcss(this.txCtcssHz, now);
		station.setRepeaterTxFrame(frame);
		station.setTransmitting(true);
		this.keyedLastTick = true;
	}

	private void unkeyStation(TransceiverBlockEntity station) {
		station.clearRepeaterTxFrame();
		station.clearExternalCtcss();
		station.setTransmitting(false);
		this.keyedLastTick = false;
	}

	private double[] identAudioFrame() {
		double[] samples = new double[FRAME_SAMPLES];
		int unit = this.identFrameIndex >= Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) this.identFrameIndex;
		boolean on = unit >= 0 && unit < this.identKeying.length && this.identKeying[unit];
		double step = 2.0 * Math.PI * IDENT_FREQUENCY / 48_000.0;
		double phase = this.identPhase;
		for (int i = 0; i < samples.length; i++) {
			phase += step;
			if (on) samples[i] = 0.35 * Math.sin(phase);
		}
		this.identPhase = phase % (2.0 * Math.PI);
		this.identFrameIndex++;
		return samples;
	}

	private TransceiverBlockEntity findStation(ServerLevel level, BlockPos pos) {
		for (BlockPos radioPos : CoaxLinkIndex.radios(level)) {
			if (!level.hasChunkAt(radioPos)) continue;
			if (level.getBlockEntity(radioPos) instanceof TransceiverBlockEntity station
				&& pos.equals(station.audioSourcePos)) return station;
		}
		return null;
	}

	private void setStationKeyed(ServerLevel level, BlockPos pos, boolean keyed) {
		if (!keyed && this.lastStationPos != null && level.hasChunkAt(this.lastStationPos)
			&& level.getBlockEntity(this.lastStationPos) instanceof TransceiverBlockEntity station) {
			unkeyStation(station);
		}
		this.keyedLastTick = keyed;
	}

	private static boolean[] buildIdentKeying(String callsign) {
		java.util.ArrayList<Boolean> units = new java.util.ArrayList<>();
		for (int i = 0; i < callsign.length(); i++) {
			String pattern = switch (callsign.charAt(i)) {
				case 'A' -> ".-"; case 'B' -> "-..."; case 'C' -> "-.-."; case 'D' -> "-..";
				case 'E' -> "."; case 'F' -> "..-."; case 'G' -> "--."; case 'H' -> "....";
				case 'I' -> ".."; case 'J' -> ".---"; case 'K' -> "-.-"; case 'L' -> ".-..";
				case 'M' -> "--"; case 'N' -> "-."; case 'O' -> "---"; case 'P' -> ".--.";
				case 'Q' -> "--.-"; case 'R' -> ".-."; case 'S' -> "..."; case 'T' -> "-";
				case 'U' -> "..-"; case 'V' -> "...-"; case 'W' -> ".--"; case 'X' -> "-..-";
				case 'Y' -> "-.--"; case 'Z' -> "--..";
				case '0' -> "-----"; case '1' -> ".----"; case '2' -> "..---"; case '3' -> "...--";
				case '4' -> "....-"; case '5' -> "....."; case '6' -> "-...."; case '7' -> "--...";
				case '8' -> "---.."; case '9' -> "----."; case '/' -> "-..-."; case '-' -> "-....-";
				default -> "";
			};
			for (int c = 0; c < pattern.length(); c++) {
				int length = pattern.charAt(c) == '-' ? 3 : 1;
				for (int u = 0; u < length; u++) units.add(true);
				if (c + 1 < pattern.length()) units.add(false);
			}
			units.add(false); units.add(false); units.add(false);
		}
		boolean[] out = new boolean[units.size()];
		for (int i = 0; i < out.length; i++) out[i] = units.get(i);
		return out;
	}

	void sendStatus(ServerPlayer player) {
		player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
			"RC-100 中继控制台 · %s · 状态=%s · 转发=%s · 接收CTCSS=%s · 发射CTCSS=%s · 能量=%d/%d E",
			this.modeLabel, this.stateLabel, controller.repeaterEnabled() ? "开" : "关",
			Ctcss.formatHz(rxCtcssHz), Ctcss.formatHz(txCtcssHz), energyStorage.amount, CAPACITY)));
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		energyStorage.amount = Math.clamp(input.getLongOr("energy", 0L), 0L, CAPACITY);
		setCallsign(input.getStringOr("callsign", "SKYFIELD"));
		rxCtcssHz = Math.max(0.0, Ctcss.sanitizeHz(input.getDoubleOr("rx_ctcss_hz", 0.0)));
		txCtcssHz = Math.max(0.0, Ctcss.sanitizeHz(input.getDoubleOr("tx_ctcss_hz", 0.0)));
		energyStorage.amount = Math.clamp(input.getLongOr("energy", 0L), 0L, CAPACITY);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putLong("energy", energyStorage.amount);
		output.putString("callsign", callsign);
		output.putDouble("rx_ctcss_hz", rxCtcssHz);
		output.putDouble("tx_ctcss_hz", txCtcssHz);
	}
}
