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
	// Deliberately tiny onboard buffer: 1.5x the max per-tick PA draw (10 W / 0.5 efficiency = 20 E/t).
	public static final long CAPACITY = 30L;
	public static final long MAX_INSERT = 1_000L;
	public static final long MAX_EXTRACT = 1_000L;
	public long frequencyHz = 145_500_000L;
	public int powerIndex = 0;
	public Mode mode = Mode.FM;
	public boolean transmitting;
	public boolean microphoneEnabled;
	public BlockPos antennaPos;
	public int coaxMeters;
	/**
	 * F3-151E receive VFO. Legacy single-frequency transceivers always use
	 * frequencyHz for both directions.
	 */
	public long rxFrequencyHz = 145_500_000L;
	public String coaxLabel = "";
	public BlockPos audioSourcePos;
	public int audioCableMeters;
	public String audioCableLabel = "";
	public ItemStack battery = ItemStack.EMPTY;

	public final SimpleEnergyStorage energyStorage = new SimpleEnergyStorage(CAPACITY, MAX_INSERT, MAX_EXTRACT) {
		@Override
		protected void onFinalCommit() {
			TransceiverBlockEntity.this.sync();
		}
	};
	private static final int MIC_BUFFER_SAMPLES = 4_800;
	private final dev.groundwave.audio.MicFramer micFramer =
		new dev.groundwave.audio.MicFramer(MIC_BUFFER_SAMPLES / 2, 4);
	private final dev.groundwave.audio.Agc microphoneAgc =
		new dev.groundwave.audio.Agc(8.0, 220.0, 10.0, 48_000);

	public TransceiverBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.TRANSCEIVER_ENTITY, pos, state);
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
		if (this.level != null) this.micFramer.accept(samples, this.level.getGameTime());
	}

	void acceptSamples(double[] samples) {
		if (this.level != null) this.micFramer.accept(samples, this.level.getGameTime());
	}

	void clearAudioBuffer() {
		this.micFramer.clear();
	}

	double[] transmitAudio(int samples) {
		if (samples > MIC_BUFFER_SAMPLES || this.level == null) return null;
		double[] frame = this.micFramer.next(this.level.getGameTime(), 10);
		if (frame == null) return null;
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
		if (station.antennaPos != null && level.hasChunkAt(station.antennaPos)
			&& !(level.getBlockEntity(station.antennaPos) instanceof AntennaBlockEntity)) {
			Vec3 drop = Vec3.atCenterOf(pos);
			ItemEntity entity = new ItemEntity(level, drop.x, drop.y + 0.35, drop.z, new ItemStack(SkyfieldMod.coaxWire(station.coaxMeters)));
			entity.setDefaultPickUpDelay();
			level.addFreshEntity(entity);
			station.antennaPos = null;
			station.coaxMeters = 0;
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
		if (station.transmitting && station.antennaPos != null
			&& level.getBlockEntity(station.antennaPos) instanceof AntennaBlockEntity) {
			long required = (long)Math.ceil(station.foldedPowerWatts() / 0.5);
			if (station.energyStorage.amount >= required) {
				station.energyStorage.amount -= required;
				station.setChanged();
			} else {
				// No power for even one PA tick: drop out of transmit instead of radiating for free.
				station.setTransmitting(false);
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
				station.micFramer.queuedSamples(), station.micFramer.acceptedSamples(),
				station.micFramer.underrunSamples(), station.micFramer.overflowSamples(),
				station.energyStorage.amount);
		}
		if (level instanceof ServerLevel serverLevel) {
			AudioStreamService.tickStation(serverLevel, pos, station);
		}
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		this.energyStorage.amount = Math.clamp(input.getLongOr("energy", 0L), 0L, CAPACITY);
		this.frequencyHz = Math.clamp(input.getLongOr("frequency_hz", this.frequencyHz), 144_000_000L, 440_000_000L);
		this.rxFrequencyHz = Math.clamp(input.getLongOr("rx_frequency_hz", this.frequencyHz), 144_000_000L, 440_000_000L);
		this.powerIndex = Math.clamp(input.getIntOr("power_index", this.powerIndex), 0,
			SkyfieldRadios.powers(this.definition()).length - 1);
		long packedAntenna = input.getLongOr("antenna_pos", 0L);
		this.antennaPos = packedAntenna == 0L ? null : BlockPos.of(packedAntenna);
		this.coaxMeters = normalizeCoaxMeters(input.getIntOr("coax_meters", 2));
		this.coaxLabel = input.getStringOr("coax_label", "");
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
		output.putLong("audio_source_pos", this.audioSourcePos == null ? 0L : this.audioSourcePos.asLong());
		output.putInt("audio_cable_meters", this.audioCableMeters);
		output.putString("audio_cable_label", this.audioCableLabel);
		output.putBoolean("transmitting", this.transmitting);
		output.putBoolean("microphone_enabled", this.microphoneEnabled);
		output.store("battery", ItemStack.OPTIONAL_CODEC, this.battery);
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
		return SkyfieldRadios.VHF_HANDHELD;
	}

	public boolean isDuplex() {
		return this.getBlockState().getBlock() == SkyfieldMod.F3_151_E;
	}

	/** Frequency used by the receiver; split only for the E model. */
	public long receiveFrequencyHz() {
		return this.isDuplex() ? this.rxFrequencyHz : this.frequencyHz;
	}

	/** A split-frequency E station can receive while its transmitter is keyed. */
	public boolean receivesWhileTransmitting() {
		return this.isDuplex() && this.rxFrequencyHz != this.frequencyHz && this.hasSharedDuplexer();
	}

	/** DL-1 placed against the station isolates the shared RX/TX antenna path. */
	public boolean hasSharedDuplexer() {
		if (this.level == null) return false;
		// Accept a DL-1 placed in the 3x3x3 neighborhood, including diagonal
		// mounting positions (e.g. directly beneath or between stacked units).
		for (int dx = -1; dx <= 1; dx++) {
			for (int dy = -1; dy <= 1; dy++) {
				for (int dz = -1; dz <= 1; dz++) {
					if (dx == 0 && dy == 0 && dz == 0) continue;
					BlockPos neighbor = this.worldPosition.offset(dx, dy, dz);
					if (this.level.getBlockState(neighbor).is(SkyfieldMod.DUPLEXER)) return true;
				}
			}
		}
		return false;
	}

	public double duplexerLossDb() {
		return this.hasSharedDuplexer() ? dev.groundwave.core.rf.DuplexerModel.TX_INSERTION_LOSS_DB : 0.0;
	}

	public double powerWatts() {
		double[] powers = SkyfieldRadios.powers(this.definition());
		return powers[Math.min(this.powerIndex, powers.length - 1)];
	}

	public double antennaSwr() {
		if (this.antennaPos == null) return 1.0;
		if (this.level != null && this.level.getBlockEntity(this.antennaPos) instanceof AntennaBlockEntity antenna) {
			return antenna.swrAtCurrentModel(this.frequencyHz);
		}
		return AntennaBlockEntity.swrAt(this.frequencyHz);
	}

	public double foldedPowerWatts() {
		return this.powerWatts() * RfMath.swrFoldbackFactor(this.inputSwr());
	}

	public double inputSwr() {
		return Coax.inputSwr(this.antennaSwr(), Coax.matchedLossDb(this.coaxMeters, this.frequencyHz));
	}

	public void tune(long deltaHz) {
		this.frequencyHz = tuneWithin(this.definition(), this.frequencyHz, deltaHz);
		this.sync();
	}

	public void tuneRx(long deltaHz) {
		if (!this.isDuplex()) return;
		this.rxFrequencyHz = tuneWithin(this.definition(), this.rxFrequencyHz, deltaHz);
		this.sync();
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
		this.mode = this.mode == Mode.FM ? Mode.NFM : Mode.FM;
		this.sync();
	}

	public void toggleTransmitting() {
		this.setTransmitting(!this.transmitting);
	}

	public void setTransmitting(boolean transmitting) {
		if (this.transmitting == transmitting) {
			return;
		}
		this.transmitting = transmitting;
		this.sync();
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
			this.micFramer.clear();
		}
		this.sync();
	}
}
