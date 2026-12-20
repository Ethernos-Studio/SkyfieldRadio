package skyfield.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/**
 * Standard-energy powered chunk anchor. It consumes 20 E/t from any side and
 * keeps its own chunk force-loaded while it has enough energy.
 */
public final class ChunkAnchorBlockEntity extends BlockEntity {
	public static final long CAPACITY = 4_000L;
	public static final long MAX_INSERT = 1_000L;
	// Low enough for early-game generators/cables to sustain an anchor continuously.
	public static final long ENERGY_PER_TICK = 4L;
	private boolean running;

	public final SimpleEnergyStorage energyStorage = new SimpleEnergyStorage(CAPACITY, MAX_INSERT, 0L) {
		@Override
		protected void onFinalCommit() {
			ChunkAnchorBlockEntity.this.setChanged();
		}
	};

	public ChunkAnchorBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.CHUNK_ANCHOR_ENTITY, pos, state);
	}

	public boolean isRunning() {
		return this.running;
	}

	static void tick(Level level, BlockPos pos, BlockState state, ChunkAnchorBlockEntity anchor) {
		if (level.isClientSide()) {
			return;
		}
		boolean shouldRun = anchor.energyStorage.amount >= ENERGY_PER_TICK;
		if (shouldRun) {
			anchor.energyStorage.amount -= ENERGY_PER_TICK;
			anchor.setChanged();
		}
		if (shouldRun != anchor.running) {
			anchor.running = shouldRun;
			if (level instanceof ServerLevel serverLevel) {
				serverLevel.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, shouldRun);
			}
		}
	}

	void stopForceLoad(Level level) {
		if (this.running) {
			this.running = false;
			if (level instanceof ServerLevel serverLevel) {
				serverLevel.setChunkForced(this.worldPosition.getX() >> 4, this.worldPosition.getZ() >> 4, false);
			}
			this.setChanged();
		}
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putLong("energy", this.energyStorage.amount);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		this.energyStorage.amount = Math.clamp(input.getLongOr("energy", 0L), 0L, CAPACITY);
	}
}
