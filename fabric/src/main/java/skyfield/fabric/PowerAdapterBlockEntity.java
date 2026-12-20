package skyfield.fabric;

import java.util.ArrayList;
import java.util.List;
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
 * Standard-energy boundary for Skyfield. External Team Reborn Energy cables
 * push into its single textured port; stored energy is sent over invisible
 * endpoint links created with the power wire reel. Links only show as white
 * lines while the player holds the Line Tracer.
 */
public final class PowerAdapterBlockEntity extends BlockEntity {
	// Aggressive buffer: only 1.5x the adapter's 100 E/t output for one tick.
	public static final long CAPACITY = 150L;
	public static final long MAX_INSERT = 1_000L;
	static final long TRANSFER_PER_TICK = 100L;
	public static final int MAX_LINKS = 32;

	public final SimpleEnergyStorage energyStorage = new SimpleEnergyStorage(CAPACITY, MAX_INSERT, 0L) {
		@Override
		protected void onFinalCommit() {
			PowerAdapterBlockEntity.this.setChanged();
		}
	};

	private final List<BlockPos> links = new ArrayList<>();

	public PowerAdapterBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.POWER_ADAPTER_ENTITY, pos, state);
	}

	public List<BlockPos> links() {
		return List.copyOf(this.links);
	}

	boolean addLink(BlockPos target) {
		if (target.equals(this.worldPosition) || this.links.contains(target) || this.links.size() >= MAX_LINKS) {
			return false;
		}
		this.links.add(target.immutable());
		this.sync();
		return true;
	}

	private void sync() {
		this.setChanged();
		if (this.level instanceof ServerLevel serverLevel) {
			serverLevel.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), 2);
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

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putLong("energy", this.energyStorage.amount);
		output.putInt("link_count", this.links.size());
		for (int i = 0; i < this.links.size(); i++) {
			output.putLong("link_" + i, this.links.get(i).asLong());
		}
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		this.energyStorage.amount = Math.clamp(input.getLongOr("energy", 0L), 0L, CAPACITY);
		this.links.clear();
		int count = Math.clamp(input.getIntOr("link_count", 0), 0, MAX_LINKS);
		for (int i = 0; i < count; i++) {
			long packed = input.getLongOr("link_" + i, 0L);
			if (packed != 0L) {
				this.links.add(BlockPos.of(packed));
			}
		}
	}

	static void tick(Level level, BlockPos pos, BlockState state, PowerAdapterBlockEntity adapter) {
		long budget = Math.min(adapter.energyStorage.amount, TRANSFER_PER_TICK);
		long initialBudget = budget;
		if (budget <= 0L || level.isClientSide()) {
			return;
		}
		for (BlockPos target : adapter.links) {
			if (budget <= 0L) {
				break;
			}
			if (!level.hasChunkAt(target)) {
				continue;
			}
			if (level.getBlockEntity(target) instanceof TransceiverBlockEntity transceiver) {
				// Invisible endpoint link: 1% loss per metre of straight-line length
				// (rounded to blocks), minimum 20% kept. Path-following comes later.
				double distance = Math.sqrt(pos.distSqr(target));
				int lossBlocks = Math.max(1, (int)Math.round(distance));
				budget = feed(adapter, transceiver, budget, lossBlocks);
			}
		}
		if (budget < initialBudget) {
			adapter.setChanged();
		}
	}

	private static long feed(PowerAdapterBlockEntity adapter, TransceiverBlockEntity transceiver, long budget, int lossBlocks) {
		long room = TransceiverBlockEntity.CAPACITY - transceiver.energyStorage.amount;
		if (room <= 0L) {
			return budget;
		}
		long wanted = Math.min(budget, room);
		double keep = Math.max(0.2, 1.0 - 0.01 * lossBlocks);
		long delivered = (long)Math.floor(wanted * keep);
		if (delivered > 0L) {
			adapter.energyStorage.amount -= delivered;
			transceiver.energyStorage.amount += delivered;
			transceiver.sync();
		}
		return budget - delivered;
	}
}
