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
 * RC-100 server-side repeater controller. It is linked to a transceiver by the
 * existing audio cable (the transceiver's audioSourcePos points at this block).
 * One cable selects the controller; the transceiver then works as a half/full
 * duplex station depending on its model.
 */
public final class RepeaterControllerBlockEntity extends BlockEntity {
	public static final long CAPACITY = 8_000L;
	public static final long MAX_INSERT = 1_000L;
	public static final long ENERGY_PER_TICK = 16L;
	private static final int FRAME_SAMPLES = 2_400;
	private static final double IDENT_FREQUENCY = 700.0;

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
	private long identStartTick = Long.MIN_VALUE;
	private String callsign = "SKYFIELD";
	private boolean[] identKeying = buildIdentKeying("SKYFIELD");
	private long statusTick = Long.MIN_VALUE;
	/** Input CTCSS tone squelch in Hz (0 = any open-squelch carrier keys the repeater). */
	private double rxCtcssHz;
	/** Outbound CTCSS tone transmitted by the repeater while keyed (0 = none). */
	private double txCtcssHz;
	private final Ctcss.Detector rxToneDetector = new Ctcss.Detector();
	private boolean rxToneOk;
	private double hpX1, hpY1, hpX2, hpY2;
	private static final double HP_ALPHA = Math.exp(-2.0 * Math.PI * 260.0 / 48_000.0);

	public RepeaterControllerBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.REPEATER_CONTROLLER_ENTITY, pos, state);
	}

	public dev.groundwave.repeater.RepeaterController.State state() {
		return controller.state();
	}

	public boolean repeaterEnabled() {
		return controller.repeaterEnabled();
	}

	public double rxCtcssHz() { return this.rxCtcssHz; }
	public double txCtcssHz() { return this.txCtcssHz; }
	public boolean rxToneOk() { return this.rxToneOk; }

	public void setRxCtcssHz(double hz) {
		double clean = Ctcss.sanitizeHz(hz);
		if (clean < 0.0) return;
		this.rxCtcssHz = clean;
		this.rxToneDetector.reset();
		this.rxToneOk = false;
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
		identWasActive = false;
		identStartTick = Long.MIN_VALUE;
		setChanged();
	}

	static void tick(Level level, BlockPos pos, BlockState state, RepeaterControllerBlockEntity rc) {
		if (level.isClientSide() || !(level instanceof ServerLevel serverLevel)) return;
		if (rc.energyStorage.amount < ENERGY_PER_TICK) {
			if (rc.keyedLastTick) rc.setStationKeyed(serverLevel, pos, false);
			return;
		}
		rc.energyStorage.amount -= ENERGY_PER_TICK;
		rc.setChanged();

		TransceiverBlockEntity station = rc.findStation(serverLevel, pos);
		if (station == null) {
			if (rc.keyedLastTick) rc.setStationKeyed(serverLevel, pos, false);
			return;
		}
		rc.lastStationPos = station.getBlockPos();
		ReceptionService.Result reception = ReceptionService.receive(serverLevel, station, FRAME_SAMPLES);
		boolean carrierOpen = reception != null && !reception.squelched();
		double[] rawDemod = reception == null ? rc.silence : reception.audio();
		rc.rxToneDetector.push(rawDemod);
		rc.rxToneOk = rc.rxCtcssHz > 0.0 && carrierOpen && rc.rxToneDetector.detected(rc.rxCtcssHz, serverLevel.getGameTime());
		boolean rxActive = carrierOpen && (rc.rxCtcssHz <= 0.0 || rc.rxToneOk);
		double[] rxAudio = carrierOpen ? rawDemod : rc.silence;
		rc.dtmf.push(rxActive ? rxAudio : rc.silence);
		RepeaterController.Output output = rc.controller.tick(rxActive);
		if (output.identActive()) {
			if (!rc.identWasActive) rc.identStartTick = serverLevel.getGameTime();
			rc.identWasActive = true;
		} else {
			rc.identWasActive = false;
		}
		boolean splitNeedsDuplexer = station.isDuplex()
			&& station.receiveFrequencyHz() != station.frequencyHz
			&& !station.hasSharedDuplexer();
		boolean controlLinked = rc.getBlockPos().equals(station.controlUnitPos);
		if (output.transmitterKeyed() && !splitNeedsDuplexer && controlLinked) {
			station.setExternalCtcss(rc.txCtcssHz, serverLevel.getGameTime());
			if (output.userAudioForwarded()) station.acceptSamples(rc.highPassUserAudio(rxAudio));
			else if (output.identActive()) station.acceptSamples(rc.identAudio(serverLevel.getGameTime()));
			else station.acceptSamples(rc.silence);
			station.setTransmitting(true);
			rc.keyedLastTick = true;
		} else {
			station.clearExternalCtcss();
			station.setTransmitting(false);
			rc.keyedLastTick = false;
		}
		if (serverLevel.getGameTime() % 20L == 0L && rc.statusTick != serverLevel.getGameTime()) {
			rc.statusTick = serverLevel.getGameTime();
			SkyfieldMod.LOGGER.info("RC-100 [{}] state={} rx={} keyed={} tx={} rxHz={} energy={} enabled={} dl1={} splitBlocked={} control={}",
				pos, output.state(), rxActive, output.transmitterKeyed(), station.frequencyHz,
				station.receiveFrequencyHz(), rc.energyStorage.amount, output.repeaterEnabled(),
				station.hasSharedDuplexer(), splitNeedsDuplexer, controlLinked);
		}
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
		if (!keyed && lastStationPos != null && level.hasChunkAt(lastStationPos)
			&& level.getBlockEntity(lastStationPos) instanceof TransceiverBlockEntity station
			) {
			station.clearExternalCtcss();
			station.setTransmitting(false);
		}
		keyedLastTick = keyed;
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

	private double[] identAudio(long gameTick) {
		double[] samples = new double[FRAME_SAMPLES];
		long unit = gameTick - identStartTick;
		boolean on = unit >= 0L && unit < identKeying.length && identKeying[(int)unit];
		if (!on) return samples;
		for (int i = 0; i < samples.length; i++) {
			samples[i] = 0.35 * Math.sin(2.0 * Math.PI * IDENT_FREQUENCY
				* (i / 48_000.0));
		}
		return samples;
	}

	void sendStatus(ServerPlayer player) {
		player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
			"RC-100 中继控制台 · 状态=%s · 转发=%s · 接收CTCSS=%s · 发射CTCSS=%s · 能量=%d/%d E",
			controller.state(), controller.repeaterEnabled() ? "开" : "关",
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
