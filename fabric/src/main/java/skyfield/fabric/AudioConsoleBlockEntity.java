package skyfield.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/**
 * Skyfield automatic voice console. For this slice it plays two built-in 48 kHz
 * test programs and pushes 50 ms stereo-free frames into every linked
 * transceiver that is currently transmitting. The transceiver then uses its
 * normal FM/audio pipeline to radiate what the console is playing.
 */
public final class AudioConsoleBlockEntity extends BlockEntity {
	private static final int FRAME_SAMPLES = 2_400;
	public static final long CAPACITY = 8_000L;
	public static final long MAX_INSERT = 1_000L;
	// Team Reborn Energy does not define watts: align with a TR basic machine / one solid-fuel generator.
	public static final long ENERGY_PER_TICK = 32L;
	private boolean broadcasting;
	private String program = ProgramLibrary.TONE_1K;
	private long cursor;

	public final SimpleEnergyStorage energyStorage = new SimpleEnergyStorage(CAPACITY, MAX_INSERT, 0L) {
		@Override
		protected void onFinalCommit() {
			AudioConsoleBlockEntity.this.setChanged();
		}
	};

	public AudioConsoleBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.AUDIO_CONSOLE_ENTITY, pos, state);
	}

	public boolean isBroadcasting() {
		return this.broadcasting;
	}

	public String programName() {
		return ProgramLibrary.label(this.program);
	}

	public int programCount() {
		return ProgramLibrary.programIds().size();
	}

	void ensureProgramValid() {
		if (!ProgramLibrary.programIds().contains(this.program)) {
			this.program = ProgramLibrary.TONE_1K;
			this.cursor = 0L;
		}
	}

	void toggleBroadcasting() {
		this.broadcasting = !this.broadcasting;
		this.sync();
	}

	void nextProgram() {
		this.program = ProgramLibrary.next(this.program);
		this.cursor = 0L;
		this.sync();
	}

	private void sync() {
		this.setChanged();
		if (this.level instanceof ServerLevel serverLevel) {
			serverLevel.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), 2);
		}
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putLong("energy", this.energyStorage.amount);
		output.putBoolean("broadcasting", this.broadcasting);
		output.putString("program", this.program);
		output.putLong("cursor", this.cursor);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		this.energyStorage.amount = Math.clamp(input.getLongOr("energy", 0L), 0L, CAPACITY);
		this.broadcasting = input.getBooleanOr("broadcasting", false);
		String legacy = input.getIntOr("program_index", 0) == 1 ? ProgramLibrary.TONE_440 : ProgramLibrary.TONE_1K;
		this.program = input.getStringOr("program", legacy);
		this.ensureProgramValid();
		this.cursor = input.getLongOr("cursor", 0L);
	}

	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
		return this.saveWithoutMetadata(provider);
	}

	static void tick(Level level, BlockPos pos, BlockState state, AudioConsoleBlockEntity console) {
		if (level.isClientSide()) {
			return;
		}
		if (console.energyStorage.amount < ENERGY_PER_TICK) {
			return;
		}
		console.energyStorage.amount -= ENERGY_PER_TICK;
		console.setChanged();
		if (!console.broadcasting) {
			return;
		}
		double[] samples = new double[FRAME_SAMPLES];
		double[] clip = ProgramLibrary.clip(console.program);
		if (clip != null) {
			if (clip.length == 0) {
				return;
			}
			for (int i = 0; i < samples.length; i++) {
				samples[i] = clip[(int)((console.cursor + i) % clip.length)];
			}
		} else {
			double frequency = ProgramLibrary.TONE_440.equals(console.program) ? 440.0 : 1_000.0;
			for (int i = 0; i < samples.length; i++) {
				samples[i] = Math.sin(2.0 * Math.PI * frequency * (console.cursor + i) / 48_000.0) * 0.7;
			}
		}
		console.cursor += samples.length;
		for (BlockPos radioPos : CoaxLinkIndex.radios(level)) {
			if (!level.hasChunkAt(radioPos)) {
				continue;
			}
			if (level.getBlockEntity(radioPos) instanceof TransceiverBlockEntity radio && radio.transmitting
				&& !radio.microphoneEnabled && pos.equals(radio.audioSourcePos)) {
				radio.acceptSamples(samples);
			}
		}
	}
}
