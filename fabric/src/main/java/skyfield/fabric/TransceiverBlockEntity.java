package skyfield.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import skyfield.rig.Mode;
import skyfield.rig.RadioDefinition;
import dev.groundwave.core.rf.RfMath;
import dev.groundwave.core.rf.Coax;
import net.minecraft.world.phys.Vec3;
import team.reborn.energy.api.base.SimpleEnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyItem;

/**
 * The first energy-aware block entity. Energy comes from the standard Team
 * Reborn Energy capability (push-based, transaction aware); no private EU
 * storage is exposed. The transmitter will later withdraw from this storage.
 */
public final class TransceiverBlockEntity extends BlockEntity {
	/** Per-radio dynamic buffer; filled by the owning RadioDefinition's maximum PA draw. */
	public final long energyCapacity;
	public static final long MAX_INSERT = 1_000L;
	public static final long MAX_EXTRACT = 1_000L;
	public long frequencyHz = 145_500_000L;
	public int powerIndex = 0;
	public Mode mode = Mode.FM;
	public boolean transmitting;
	/** Momentary straight-key state; only meaningful while mode == CW. */
	public boolean cwKeyed;
	public boolean microphoneEnabled;
	public BlockPos antennaPos;
	public int coaxMeters;
	public BlockPos rxAntennaPos;
	public int rxCoaxMeters;
	public String rxCoaxLabel = "";
	public BlockPos controlUnitPos;
	public int controlCableMeters;
	public String controlCableLabel = "";
	/**
	 * F3-151E receive VFO. Legacy single-frequency transceivers always use
	 * frequencyHz for both directions.
	 */
	public long rxFrequencyHz = 145_500_000L;
	/** F1-111 repeater/split mode: TX uses frequencyHz, RX uses rxFrequencyHz. */
	public boolean repeaterSplit;
	/** Sub-audio CTCSS transmit tone in Hz (0 = off). */
	public double ctcssTxHz;
	/** Sub-audio CTCSS receive squelch tone in Hz (0 = off). */
	public double ctcssRxHz;
	private double externalCtcssHz;
	private long externalCtcssTick = Long.MIN_VALUE;
	public String coaxLabel = "";
	public BlockPos audioSourcePos;
	public int audioCableMeters;
	public String audioCableLabel = "";
	public ItemStack battery = ItemStack.EMPTY;
	/** Optional BC-7030 CW beacon keyer bound to this radio's KEY port. */
	public BlockPos keyerPos;
	public int keyerCableMeters;
	public String keyerCableLabel = "";
	/** Transient per-tick heartbeat from the linked external CW keyer; never persisted. */
	private BlockPos externalKeyerPos;
	private long externalKeyTick = Long.MIN_VALUE;
	private boolean paDenied;

	public final SimpleEnergyStorage energyStorage;
	private static final int MIC_BUFFER_SAMPLES = 4_800;
	private final VoiceBuffer micBuffer = new VoiceBuffer(20);
	/** Direct per-tick TX frame supplied by a linked repeater controller (bypasses mic FIFO). */
	private double[] repeaterTxFrame;
	private long repeaterTxTick = Long.MIN_VALUE;
	private final dev.groundwave.audio.Agc microphoneAgc =
		new dev.groundwave.audio.Agc(8.0, 220.0, 10.0, 48_000);

	public TransceiverBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.TRANSCEIVER_ENTITY, pos, state);
		this.energyCapacity = SkyfieldRadios.bufferCapacity(this.definition());
		this.energyStorage = new SimpleEnergyStorage(this.energyCapacity, MAX_INSERT, MAX_EXTRACT) {
			@Override
			protected void onFinalCommit() {
				TransceiverBlockEntity.this.sync();
			}
		};
		if (state.getBlock() == SkyfieldMod.F4_150 || state.getBlock() == SkyfieldMod.F4_112) {
			// Start HF sets in the 40 m band instead of inheriting the VHF default.
			this.frequencyHz = 7_100_000L;
			this.rxFrequencyHz = 7_100_000L;
			this.powerIndex = 0;
		}
	}

	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
		return this.saveWithoutMetadata(provider);
	}

	void sync() {
		this.setChanged();
		if (this.level instanceof ServerLevel serverLevel) {
			serverLevel.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), 2);
		}
	}

	public boolean hasAntenna() {
		return this.antennaPos != null;
	}

	void acceptMicrophone(byte[] pcm) {
		int available = pcm.length / 2;
		int count = Math.min(available, MIC_BUFFER_SAMPLES);
		if (count <= 0) {
			return;
		}
		double[] samples = new double[count];
		for (int i = 0; i < count; i++) {
			int lo = pcm[i * 2] & 0xFF;
			int hi = pcm[i * 2 + 1];
			samples[i] = (short)(lo | (hi << 8)) / 32768.0;
		}
		// Client microphone is 16 kHz (800 samples / 50 ms), while the server
		// receiver/mixer path works in 48 kHz frames (2400 samples / 50 ms).
		if (samples.length != MIC_BUFFER_SAMPLES / 2) {
			samples = dev.groundwave.audio.AudioResampler.linear(samples, MIC_BUFFER_SAMPLES / 2);
		}
		for (int i = 0; i < samples.length; i++) samples[i] = microphoneAgc.apply(samples[i]);
		if (this.level != null) this.micBuffer.accept(samples, this.level.getGameTime());
	}

	void acceptSamples(double[] samples) {
		if (this.level != null) this.micBuffer.accept(samples, this.level.getGameTime());
	}

	void clearAudioBuffer() {
		this.micBuffer.clear();
	}

	/** Publishes one exact TX frame from a repeater controller for this game tick. */
	void setRepeaterTxFrame(double[] frame) {
		this.repeaterTxFrame = frame;
		this.repeaterTxTick = this.level != null ? this.level.getGameTime() : Long.MIN_VALUE;
	}

	void clearRepeaterTxFrame() {
		this.repeaterTxFrame = null;
	}

	double[] transmitAudio(int samples) {
		if (samples > MIC_BUFFER_SAMPLES || this.level == null) return null;
		long now = this.level.getGameTime();
		// Repeater-forwarded audio comes straight from the controller's frame for this tick
		// (allow 1 tick tolerance for block-entity ordering skew), never via a lossy FIFO.
		if (this.repeaterTxFrame != null && now - this.repeaterTxTick >= 0L && now - this.repeaterTxTick <= 1L) {
			double[] result = new double[samples];
			System.arraycopy(this.repeaterTxFrame, 0, result, 0, Math.min(samples, this.repeaterTxFrame.length));
			return result;
		}
		double[] frame = this.micBuffer.next(now, 40);
		double[] result = new double[samples];
		System.arraycopy(frame, 0, result, 0, Math.min(samples, frame.length));
		return result;
	}

	boolean connectAntenna(BlockPos target, int meters) {
		if (this.antennaPos != null) {
			return false;
		}
		this.antennaPos = target.immutable();
		this.coaxMeters = meters;
		this.coaxLabel = "";
		if (this.level != null) {
			CoaxLinkIndex.track(this.level, this.worldPosition);
		}
		this.sync();
		return true;
	}

	boolean connectRxAntenna(BlockPos target, int meters) {
		if (this.rxAntennaPos != null) return false;
		this.rxAntennaPos = target.immutable();
		this.rxCoaxMeters = meters;
		this.rxCoaxLabel = "";
		this.sync();
		return true;
	}

	boolean removeAntenna(Level level, Vec3 dropPoint) {
		if (this.antennaPos == null) {
			return false;
		}
		ItemEntity drop = new ItemEntity(level, dropPoint.x, dropPoint.y, dropPoint.z, new ItemStack(SkyfieldMod.coaxWire(this.coaxMeters)));
		drop.setDefaultPickUpDelay();
		level.addFreshEntity(drop);
		this.antennaPos = null;
		this.coaxMeters = 0;
		this.coaxLabel = "";
		this.sync();
		return true;
	}

	void setCoaxLabel(String label) {
		this.coaxLabel = label;
		this.sync();
	}

	void setAudioCableLabel(String label) {
		this.audioCableLabel = label;
		this.sync();
	}

	public boolean hasAudioSource() {
		return this.audioSourcePos != null;
	}

	boolean connectAudioSource(BlockPos target, int meters) {
		if (this.audioSourcePos != null) {
			return false;
		}
		this.audioSourcePos = target.immutable();
		this.audioCableMeters = meters;
		this.audioCableLabel = "";
		this.sync();
		return true;
	}

	boolean removeAudioSource(Level level, Vec3 dropPoint) {
		if (this.audioSourcePos == null) {
			return false;
		}
		ItemEntity drop = new ItemEntity(level, dropPoint.x, dropPoint.y, dropPoint.z, new ItemStack(SkyfieldMod.audioCable(this.audioCableMeters)));
		drop.setDefaultPickUpDelay();
		level.addFreshEntity(drop);
		this.audioSourcePos = null;
		this.audioCableMeters = 0;
		this.audioCableLabel = "";
		this.sync();
		return true;
	}

	boolean removeControlCable(Level level, Vec3 dropPoint) {
		if (this.controlUnitPos == null) {
			return false;
		}
		int meters = Math.max(2, this.controlCableMeters);
		this.controlUnitPos = null;
		this.controlCableMeters = 0;
		this.controlCableLabel = "";
		this.transmitting = false;
		this.sync();
		ItemEntity drop = new ItemEntity(level, dropPoint.x, dropPoint.y, dropPoint.z, new ItemStack(SkyfieldMod.controlCable(meters)));
		drop.setDefaultPickUpDelay();
		level.addFreshEntity(drop);
		return true;
	}

	boolean removeKeyerCable(Level level, Vec3 dropPoint) {
		if (this.keyerPos == null) {
			return false;
		}
		int meters = Math.max(2, this.keyerCableMeters);
		BlockPos beaconPos = this.keyerPos;
		this.keyerPos = null;
		this.keyerCableMeters = 0;
		this.keyerCableLabel = "";
		this.externalKeyerPos = null;
		this.sync();
		if (level.hasChunkAt(beaconPos) && level.getBlockEntity(beaconPos) instanceof CwBeaconBlockEntity kb) {
			kb.unlinkTransceiver(level, false);
		}
		ItemEntity drop = new ItemEntity(level, dropPoint.x, dropPoint.y, dropPoint.z, new ItemStack(SkyfieldMod.controlCable(meters)));
		drop.setDefaultPickUpDelay();
		level.addFreshEntity(drop);
		return true;
	}

	void setControlCableLabel(String label) {
		this.controlCableLabel = label;
		this.sync();
	}

	void setKeyerCableLabel(String label) {
		this.keyerCableLabel = label;
		this.sync();
	}

	public boolean hasActiveAudioConsole(Level level) {
		return this.audioSourcePos != null && level.hasChunkAt(this.audioSourcePos)
			&& level.getBlockEntity(this.audioSourcePos) instanceof AudioConsoleBlockEntity console
			&& console.isBroadcasting();
	}

	static void tick(Level level, BlockPos pos, BlockState state, TransceiverBlockEntity station) {
		if (level.isClientSide()) {
			return;
		}
		CoaxLinkIndex.track(level, pos);
		if (station.txAntenna() instanceof At100BlockEntity atu) atu.observeFrequency(station.frequencyHz);
		if (station.antennaPos != null && level.hasChunkAt(station.antennaPos)
		&& !(level.getBlockEntity(station.antennaPos) instanceof AntennaEndpoint)
			&& !(level.getBlockEntity(station.antennaPos) instanceof DuplexerBlockEntity)) {
			Vec3 drop = Vec3.atCenterOf(pos);
			ItemEntity entity = new ItemEntity(level, drop.x, drop.y + 0.35, drop.z, new ItemStack(SkyfieldMod.coaxWire(station.coaxMeters)));
			entity.setDefaultPickUpDelay();
			level.addFreshEntity(entity);
			station.antennaPos = null;
			station.coaxMeters = 0;
			station.sync();
		}
		if (station.rxAntennaPos != null && level.hasChunkAt(station.rxAntennaPos)
		&& !(level.getBlockEntity(station.rxAntennaPos) instanceof AntennaEndpoint)
			&& !(level.getBlockEntity(station.rxAntennaPos) instanceof DuplexerBlockEntity)) {
			Vec3 drop = Vec3.atCenterOf(pos);
			ItemEntity entity = new ItemEntity(level, drop.x, drop.y + 0.35, drop.z, new ItemStack(SkyfieldMod.coaxWire(station.rxCoaxMeters)));
			entity.setDefaultPickUpDelay();
			level.addFreshEntity(entity);
			station.rxAntennaPos = null;
			station.rxCoaxMeters = 0;
			station.rxCoaxLabel = "";
			station.sync();
		}
		if (station.audioSourcePos != null && level.hasChunkAt(station.audioSourcePos)
			&& !(level.getBlockEntity(station.audioSourcePos) instanceof AudioConsoleBlockEntity)
			&& !(level.getBlockEntity(station.audioSourcePos) instanceof RepeaterControllerBlockEntity)) {
			Vec3 drop = Vec3.atCenterOf(pos);
			ItemEntity entity = new ItemEntity(level, drop.x, drop.y + 0.35, drop.z, new ItemStack(SkyfieldMod.audioCable(station.audioCableMeters)));
			entity.setDefaultPickUpDelay();
			level.addFreshEntity(entity);
			station.audioSourcePos = null;
			station.audioCableMeters = 0;
			station.audioCableLabel = "";
			station.sync();
		}
		if (station.controlUnitPos != null && level.hasChunkAt(station.controlUnitPos)
			&& !(level.getBlockEntity(station.controlUnitPos) instanceof RepeaterControllerBlockEntity)) {
			int dropMeters = station.controlCableMeters;
			station.controlUnitPos = null;
			station.controlCableMeters = 0;
			station.controlCableLabel = "";
			station.sync();
			if (dropMeters > 0) net.minecraft.world.level.block.Block.popResource(level, pos,
				new ItemStack(SkyfieldMod.controlCable(dropMeters)));
		}
		if (station.keyerPos != null && level.hasChunkAt(station.keyerPos)) {
			var be = level.getBlockEntity(station.keyerPos);
			if (!(be instanceof CwBeaconBlockEntity kb) || !pos.equals(kb.transceiverPos)) {
				int dropMeters = station.keyerCableMeters;
				station.keyerPos = null;
				station.keyerCableMeters = 0;
				station.keyerCableLabel = "";
				station.sync();
				if (dropMeters > 0) net.minecraft.world.level.block.Block.popResource(level, pos,
					new ItemStack(SkyfieldMod.controlCable(dropMeters)));
			}
		}
		boolean externalKey = station.beaconKeyingActive();
		station.paDenied = false;
		if ((station.transmitting || externalKey) && station.antennaPos != null
			&& station.txAntenna() != null) {
			long required = SkyfieldRadios.paEnergyPerTick(station.definition(), station.foldedPowerWatts());
			if (station.energyStorage.amount >= required) {
				station.energyStorage.amount -= required;
				station.setChanged();
			} else {
				// No power for even one PA tick: drop out of transmit instead of radiating for free.
				station.paDenied = true;
				if (station.transmitting) station.setTransmitting(false);
			}
		} else if (!station.transmitting) {
			// A powered base station continuously draws receiver/standby power.
			// At 0.5 W the integer energy ledger is charged 1 E every second tick.
			double rxWatts = station.definition().receivePowerWatts();
			long now = level.getGameTime();
			long draw = (long)Math.floor((now + 1L) * rxWatts) - (long)Math.floor(now * rxWatts);
			if (draw > 0L) {
				if (station.energyStorage.amount >= draw) {
					station.energyStorage.amount -= draw;
				} else {
					station.energyStorage.amount = 0L;
				}
				station.setChanged();
			}
		}
		if (level.getGameTime() % 20L == 0L && (station.transmitting || station.microphoneEnabled)) {
			SkyfieldMod.LOGGER.info("Skyfield tx [{}] tick={} transmitting={} mic={} queued={} accepted={} underrun={} overflow={} energy={}",
				pos, level.getGameTime(), station.transmitting, station.microphoneEnabled,
				station.micBuffer.queuedSamples(), station.micBuffer.acceptedSamples(),
				station.micBuffer.underrunSamples(), station.micBuffer.overflowSamples(),
				station.energyStorage.amount);
		}
		if (level instanceof ServerLevel serverLevel) {
			AudioStreamService.tickStation(serverLevel, pos, station);
		}
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		this.energyStorage.amount = Math.clamp(input.getLongOr("energy", 0L), 0L, this.energyCapacity);
		this.frequencyHz = Math.clamp(input.getLongOr("frequency_hz", this.frequencyHz), 1_500_000L, 440_000_000L);
		this.rxFrequencyHz = Math.clamp(input.getLongOr("rx_frequency_hz", this.frequencyHz), 1_500_000L, 440_000_000L);
		this.powerIndex = Math.clamp(input.getIntOr("power_index", this.powerIndex), 0,
			SkyfieldRadios.powers(this.definition()).length - 1);
		long packedAntenna = input.getLongOr("antenna_pos", 0L);
		this.antennaPos = packedAntenna == 0L ? null : BlockPos.of(packedAntenna);
		this.coaxMeters = normalizeCoaxMeters(input.getIntOr("coax_meters", 2));
		this.coaxLabel = input.getStringOr("coax_label", "");
		long packedRxAntenna = input.getLongOr("rx_antenna_pos", 0L);
		this.rxAntennaPos = packedRxAntenna == 0L ? null : BlockPos.of(packedRxAntenna);
		this.rxCoaxMeters = normalizeCoaxMeters(input.getIntOr("rx_coax_meters", 2));
		this.rxCoaxLabel = input.getStringOr("rx_coax_label", "");
		this.controlUnitPos = input.getLongOr("control_unit_pos", 0L) == 0L ? null : BlockPos.of(input.getLongOr("control_unit_pos", 0L));
		this.keyerPos = input.getLongOr("keyer_pos", 0L) == 0L ? null : BlockPos.of(input.getLongOr("keyer_pos", 0L));
		this.keyerCableMeters = normalizeCoaxMeters(input.getIntOr("keyer_cable_meters", 2));
		this.controlCableMeters = normalizeCoaxMeters(input.getIntOr("control_cable_meters", 2));
		this.controlCableLabel = input.getStringOr("control_cable_label", "");
		this.keyerCableLabel = input.getStringOr("keyer_cable_label", "");
		long packedAudio = input.getLongOr("audio_source_pos", 0L);
		this.audioSourcePos = packedAudio == 0L ? null : BlockPos.of(packedAudio);
		this.audioCableMeters = normalizeCoaxMeters(input.getIntOr("audio_cable_meters", 2));
		this.audioCableLabel = input.getStringOr("audio_cable_label", "");
		try {
			this.mode = Mode.valueOf(input.getStringOr("mode", this.mode.name()));
		} catch (IllegalArgumentException ex) {
			this.mode = Mode.FM;
		}
		this.transmitting = input.getBooleanOr("transmitting", false);
		this.microphoneEnabled = input.getBooleanOr("microphone_enabled", false);
		this.battery = input.read("battery", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
		this.repeaterSplit = input.getBooleanOr("repeater_split", false) && this.getBlockState().getBlock() == SkyfieldMod.TRANSCEIVER;
		this.ctcssTxHz = Math.max(0.0, Ctcss.sanitizeHz(input.getDoubleOr("ctcss_tx_hz", 0.0)));
		this.ctcssRxHz = Math.max(0.0, Ctcss.sanitizeHz(input.getDoubleOr("ctcss_rx_hz", 0.0)));
		for (int i = 0; i < 6; i++) {
			this.memFreqHz[i] = input.getLongOr("mem_f" + i, 0L);
			try {
				this.memMode[i] = Mode.valueOf(input.getStringOr("mem_m" + i, "FM"));
			} catch (IllegalArgumentException ex) {
				this.memMode[i] = Mode.FM;
			}
		}
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putLong("energy", this.energyStorage.amount);
		output.putLong("frequency_hz", this.frequencyHz);
		output.putLong("rx_frequency_hz", this.rxFrequencyHz);
		output.putInt("power_index", this.powerIndex);
		output.putString("mode", this.mode.name());
		output.putLong("antenna_pos", this.antennaPos == null ? 0L : this.antennaPos.asLong());
		output.putInt("coax_meters", this.coaxMeters);
		output.putString("coax_label", this.coaxLabel);
		output.putLong("rx_antenna_pos", this.rxAntennaPos == null ? 0L : this.rxAntennaPos.asLong());
		output.putInt("rx_coax_meters", this.rxCoaxMeters);
		output.putString("rx_coax_label", this.rxCoaxLabel);
		output.putLong("control_unit_pos", this.controlUnitPos == null ? 0L : this.controlUnitPos.asLong());
		output.putLong("keyer_pos", this.keyerPos == null ? 0L : this.keyerPos.asLong());
		output.putInt("keyer_cable_meters", this.keyerCableMeters);
		output.putInt("control_cable_meters", this.controlCableMeters);
		output.putString("control_cable_label", this.controlCableLabel);
		output.putString("keyer_cable_label", this.keyerCableLabel);
		output.putLong("audio_source_pos", this.audioSourcePos == null ? 0L : this.audioSourcePos.asLong());
		output.putInt("audio_cable_meters", this.audioCableMeters);
		output.putString("audio_cable_label", this.audioCableLabel);
		output.putBoolean("transmitting", this.transmitting);
		output.putBoolean("microphone_enabled", this.microphoneEnabled);
		output.store("battery", ItemStack.OPTIONAL_CODEC, this.battery);
		output.putBoolean("repeater_split", this.repeaterSplit);
		output.putDouble("ctcss_tx_hz", this.ctcssTxHz);
		output.putDouble("ctcss_rx_hz", this.ctcssRxHz);
		for (int i = 0; i < 6; i++) {
			output.putLong("mem_f" + i, this.memFreqHz[i]);
			output.putString("mem_m" + i, this.memMode[i].name());
		}
	}

	// F1-111 front-panel memory channels (six on-screen slots stored in this block entity).
	private final long[] memFreqHz = new long[6];
	private final Mode[] memMode = {Mode.FM, Mode.FM, Mode.FM, Mode.FM, Mode.FM, Mode.FM};

	public long memoryFreqHz(int slot) {
		return memFreqHz[Math.clamp(slot, 0, 5)];
	}

	public Mode memoryMode(int slot) {
		return memMode[Math.clamp(slot, 0, 5)];
	}

	public void storeMemory(int slot) {
		int s = Math.clamp(slot, 0, 5);
		this.memFreqHz[s] = this.frequencyHz;
		this.memMode[s] = this.mode;
		this.sync();
	}

	public void clearMemory(int slot) {
		int s = Math.clamp(slot, 0, 5);
		this.memFreqHz[s] = 0L;
		this.memMode[s] = Mode.FM;
		this.sync();
	}

	public void recallMemory(int slot) {
		int s = Math.clamp(slot, 0, 5);
		long f = this.memFreqHz[s];
		if (f <= 0L) return;
		this.setMode(this.memMode[s]);
		this.setFrequencyHz(f);
	}

	public boolean setPowerWatts(double watts) {
		java.util.List<Double> levels = this.definition().powerLevelsWatts();
		for (int i = 0; i < levels.size(); i++) {
			if (Math.abs(levels.get(i) - watts) < 0.01) {
				this.powerIndex = i;
				this.sync();
				return true;
			}
		}
		return false;
	}

	private static int normalizeCoaxMeters(int meters) {
		return switch (meters) {
			case 2, 5, 10, 20, 50 -> meters;
			default -> 2;
		};
	}

	public RadioDefinition definition() {
		if (this.getBlockState().getBlock() == SkyfieldMod.F3_151) return SkyfieldRadios.F3_151;
		if (this.getBlockState().getBlock() == SkyfieldMod.F3_151_E) return SkyfieldRadios.F3_151_E;
		if (this.getBlockState().getBlock() == SkyfieldMod.F4_150) return SkyfieldRadios.F4_150;
		if (this.getBlockState().getBlock() == SkyfieldMod.F4_112) return SkyfieldRadios.F4_112;
		return SkyfieldRadios.VHF_HANDHELD;
	}

	public boolean isDuplex() {
		return this.getBlockState().getBlock() == SkyfieldMod.F3_151_E;
	}

	/** Frequency used by the receiver; split for the E model or F1-111 with repeaterSplit enabled. */
	public long receiveFrequencyHz() {
		return (this.isDuplex() || this.repeaterSplit) ? this.rxFrequencyHz : this.frequencyHz;
	}

	/** External CTCSS override pushed by a linked repeater controller each tick it keys this radio. */
	void setExternalCtcss(double hz, long gameTick) {
		this.externalCtcssHz = hz;
		this.externalCtcssTick = gameTick;
	}

	void clearExternalCtcss() {
		this.externalCtcssTick = Long.MIN_VALUE;
	}

	/** CTCSS tone actually modulated onto this radio's FM carrier. */
	public double activeCtcssTxHz(long gameTick) {
		return (this.externalCtcssTick != Long.MIN_VALUE && gameTick - this.externalCtcssTick <= 3L)
			? this.externalCtcssHz : this.ctcssTxHz;
	}

	public void setRepeaterSplit(boolean enabled) {
		if (this.getBlockState().getBlock() != SkyfieldMod.TRANSCEIVER && !this.isDuplex()) {
			this.repeaterSplit = false;
			return;
		}
		if (enabled && !this.repeaterSplit) this.rxFrequencyHz = this.frequencyHz;
		this.repeaterSplit = enabled;
		this.sync();
	}

	/** Atomically set TX (uplink) and RX (downlink) frequencies for split/repeater mode. */
	public boolean setSplitFrequencies(long txHz, long rxHz) {
		if (this.getBlockState().getBlock() != SkyfieldMod.TRANSCEIVER && !this.isDuplex()) return false;
		var bands = this.definition().bands();
		if (bands.stream().noneMatch(b -> b.contains(txHz)) || bands.stream().noneMatch(b -> b.contains(rxHz))) {
			return false;
		}
		this.frequencyHz = txHz;
		this.rxFrequencyHz = rxHz;
		this.repeaterSplit = txHz != rxHz;
		this.sync();
		return true;
	}

	public void setCtcssTxHz(double hz) {
		double clean = Ctcss.sanitizeHz(hz);
		if (clean < 0.0) return;
		this.ctcssTxHz = clean;
		this.sync();
	}

	public void setCtcssRxHz(double hz) {
		double clean = Ctcss.sanitizeHz(hz);
		if (clean < 0.0) return;
		this.ctcssRxHz = clean;
		ReceptionService.resetCtcssState(this.worldPosition.asLong());
		this.sync();
	}

	/** A split-frequency E station can receive while its transmitter is keyed. */
	public boolean receivesWhileTransmitting() {
		if (!this.isDuplex() || this.rxFrequencyHz == this.frequencyHz) return false;
		if (this.txAntenna() == null || this.rxAntenna() == null) return false;
		if (this.antennaPos != null && this.antennaPos.equals(this.rxAntennaPos)) {
			return this.level != null && this.level.getBlockEntity(this.antennaPos) instanceof DuplexerBlockEntity dl
				&& dl.hasAntenna(this.level);
		}
		return true; // separate TX and RX antenna feeds
	}

	/** True when both TX and RX ports use the same wired DL-1 with a common antenna. */
	public boolean hasSharedDuplexer() {
		return this.level != null && this.antennaPos != null && this.antennaPos.equals(this.rxAntennaPos)
			&& this.level.getBlockEntity(this.antennaPos) instanceof DuplexerBlockEntity dl
			&& dl.hasAntenna(this.level);
	}

	public double duplexerLossDb() {
		return this.hasSharedDuplexer() ? dev.groundwave.core.rf.DuplexerModel.TX_INSERTION_LOSS_DB : 0.0;
	}

	public double powerWatts() {
		double[] powers = SkyfieldRadios.powers(this.definition());
		return powers[Math.min(this.powerIndex, powers.length - 1)];
	}

	public double antennaSwr() {
		AntennaEndpoint antenna = this.txAntenna();
		return antenna == null ? 1.0 : antenna.swrAtCurrentModel(this.frequencyHz);
	}

	public double foldedPowerWatts() {
		return this.powerWatts() * RfMath.swrFoldbackFactor(this.inputSwr());
	}

	public double inputSwr() {
		return Coax.inputSwr(this.antennaSwr(), Coax.matchedLossDb(this.txCoaxMeters(), this.frequencyHz));
	}

	/** Resolve a direct antenna or the common antenna behind a wired DL-1. */
	public AntennaEndpoint txAntenna() {
		return resolveAntenna(this.level, this.antennaPos);
	}

	public AntennaEndpoint rxAntenna() {
		return resolveAntenna(this.level, this.isDuplex() ? this.rxAntennaPos : this.antennaPos);
	}

	private static AntennaEndpoint resolveAntenna(Level level, BlockPos endpoint) {
		if (level == null || endpoint == null || !level.hasChunkAt(endpoint)) return null;
		if (level.getBlockEntity(endpoint) instanceof At100BlockEntity atu) return atu.antenna() == null ? null : atu;
		if (level.getBlockEntity(endpoint) instanceof AntennaEndpoint antenna) return antenna;
		if (level.getBlockEntity(endpoint) instanceof DuplexerBlockEntity dl) return dl.antenna(level);
		return null;
	}

	public int txCoaxMeters() {
		if (this.antennaPos != null && this.level != null) {
			var ep = this.level.getBlockEntity(this.antennaPos);
			if (ep instanceof DuplexerBlockEntity dl) return this.coaxMeters + dl.coaxMeters;
			if (ep instanceof At100BlockEntity atu) return this.coaxMeters + atu.coaxMeters;
		}
		return this.coaxMeters;
	}

	public int rxCoaxMeters() {
		BlockPos pos = this.isDuplex() ? this.rxAntennaPos : this.antennaPos;
		int meters = this.isDuplex() ? this.rxCoaxMeters : this.coaxMeters;
		if (pos != null && this.level != null) {
			var ep = this.level.getBlockEntity(pos);
			if (ep instanceof DuplexerBlockEntity dl) return meters + dl.coaxMeters;
			if (ep instanceof At100BlockEntity atu) return meters + atu.coaxMeters;
		}
		return meters;
	}

	public void tune(long deltaHz) {
		if (this.repeaterSplit && !this.isDuplex()) {
			// In F1-111 split mode the main VFO tunes the listening RX frequency and shifts TX by the same amount.
			long nextRx = tuneWithin(this.definition(), this.rxFrequencyHz, deltaHz);
			long applied = nextRx - this.rxFrequencyHz;
			this.rxFrequencyHz = nextRx;
			this.frequencyHz = tuneWithin(this.definition(), this.frequencyHz, applied);
		} else {
			this.frequencyHz = tuneWithin(this.definition(), this.frequencyHz, deltaHz);
		}
		this.sync();
	}
	/** Direct entry in MHz; rejects frequencies outside this radio's bands. */
	public boolean setFrequencyHz(long hz) {
		if (this.definition().bands().stream().noneMatch(b -> b.contains(hz))) return false;
		this.frequencyHz = hz;
		if (!this.isDuplex() && !this.repeaterSplit) this.rxFrequencyHz = hz;
		this.sync();
		return true;
	}

	public void tuneRx(long deltaHz) {
		if (!this.isDuplex() && !this.repeaterSplit) return;
		this.rxFrequencyHz = tuneWithin(this.definition(), this.rxFrequencyHz, deltaHz);
		this.sync();
	}

	/** Set RX frequency directly in MHz; in F1-111 split mode preserves the TX-RX offset. */
	public boolean setReceiveFrequencyHz(long hz) {
		if (this.definition().bands().stream().noneMatch(b -> b.contains(hz))) return false;
		if (this.repeaterSplit && !this.isDuplex()) {
			long nextTx = tuneWithin(this.definition(), this.frequencyHz, hz - this.rxFrequencyHz);
			this.rxFrequencyHz = hz;
			this.frequencyHz = nextTx;
		} else {
			this.rxFrequencyHz = hz;
			if (!this.isDuplex()) this.frequencyHz = hz;
		}
		this.sync();
		return true;
	}

	private static long tuneWithin(RadioDefinition definition, long currentHz, long deltaHz) {
		var bands = definition.bands();
		int index = -1;
		for (int i = 0; i < bands.size(); i++) {
			if (bands.get(i).contains(currentHz)) {
				index = i;
				break;
			}
		}
		if (index < 0) index = deltaHz >= 0L ? 0 : bands.size() - 1;
		var band = bands.get(index);
		long next = currentHz + deltaHz;
		if (next > band.highHz()) {
			if (index + 1 < bands.size()) return bands.get(index + 1).lowHz();
			return band.highHz();
		}
		if (next < band.lowHz()) {
			if (index > 0) return bands.get(index - 1).highHz();
			return band.lowHz();
		}
		return next;
	}

	public void cyclePower() {
		this.powerIndex = (this.powerIndex + 1) % SkyfieldRadios.powers(this.definition()).length;
		this.sync();
	}

	public void cycleMode() {
		// Follow the radio definition's supported mode set in enum order instead
		// of the old FM<->NFM hard-code. Existing VHF models still cycle FM/NFM;
		// HF models with USB/LSB/CW/AM definitions work without further UI changes.
		Mode[] all = Mode.values();
		for (int step = 1; step <= all.length; step++) {
			Mode candidate = all[(this.mode.ordinal() + step) % all.length];
			if (this.definition().modes().contains(candidate)) {
				this.mode = candidate;
				break;
			}
		}
		this.sync();
	}

	public long tuneStepHz() {
		return this.mode.tuneStepHz();
	}

	public void toggleTransmitting() {
		this.setTransmitting(!this.transmitting);
	}

	public void setTransmitting(boolean transmitting) {
		if (this.transmitting == transmitting) {
			return;
		}
		this.transmitting = transmitting;
		if (!transmitting) this.cwKeyed = false;
		this.sync();
	}

	/** Momentary CW key: key-down starts carrier, key-up drops it unless PTT/mic remains latched. */
	public void setCwKeyed(boolean down) {
		if (this.mode != Mode.CW) {
			this.cwKeyed = false;
			return;
		}
		this.cwKeyed = down;
		if (down) {
			this.transmitting = true;
		} else if (!this.microphoneEnabled) {
			this.transmitting = false;
		}
		this.sync();
	}

	public double[] cwKeying(int samples) {
		if (this.beaconKeyingActive() && this.level.getBlockEntity(this.externalKeyerPos) instanceof CwBeaconBlockEntity beacon) {
			return beacon.keying(samples, this.level.getGameTime());
		}
		double[] envelope = new double[samples];
		if (this.cwKeyed && this.transmitting) java.util.Arrays.fill(envelope, 1.0);
		return envelope;
	}

	public boolean setMode(Mode next) {
		if (next == null || !this.definition().modes().contains(next)) return false;
		if (this.mode != next) {
			this.mode = next;
			if (next != Mode.CW) this.cwKeyed = false;
			this.sync();
		}
		return true;
	}

	public void feedExternalCwKeying(BlockPos beaconPos) {
		this.externalKeyerPos = beaconPos;
		this.externalKeyTick = this.level != null ? this.level.getGameTime() : Long.MIN_VALUE;
	}

	/** True while a linked, enabled BC-7030 is actively driving this radio's CW key port. */
	public boolean beaconKeyingActive() {
		if (this.level == null || this.mode != Mode.CW || this.externalKeyerPos == null
			|| this.keyerPos == null || !this.externalKeyerPos.equals(this.keyerPos)
			|| this.level.getGameTime() - this.externalKeyTick > 1L) {
			return false;
		}
		if (!this.level.hasChunkAt(this.externalKeyerPos)) return false;
		if (!(this.level.getBlockEntity(this.externalKeyerPos) instanceof CwBeaconBlockEntity beacon)) return false;
		return beacon.enabled && beacon.energyStorage.amount >= CwBeaconBlockEntity.ENERGY_PER_TICK
			&& this.getBlockPos().equals(beacon.transceiverPos) && this.txAntenna() != null;
	}

	/** True when RF is actually being radiated (operator PTT or beacon keying, with antenna and non-denied PA power). */
	public boolean isRadiatingNow() {
		return (this.transmitting || this.beaconKeyingActive()) && !this.paDenied
			&& this.antennaPos != null && this.txAntenna() != null;
	}

	public void toggleMicrophone() {
		this.setMicrophoneEnabled(!this.microphoneEnabled);
	}

	public void setMicrophoneEnabled(boolean enabled) {
		if (this.microphoneEnabled == enabled) {
			return;
		}
		this.microphoneEnabled = enabled;
		if (enabled) {
			// Enabling the local microphone discards any recent audio-cable frame.
			this.micBuffer.clear();
		}
		this.sync();
	}
}
