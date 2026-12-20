package skyfield.fabric;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/**
 * Standard-energy boundary for Skyfield. External Team Reborn Energy cables
 * push into its single textured port; stored energy is sent over invisible
 * endpoint links created with fixed-length power wire reels. Links only show
 * as white lines while the player holds the Line Tracer.
 */
public final class PowerAdapterBlockEntity extends BlockEntity {
	public static final long CAPACITY = 150L;
	public static final long MAX_INSERT = 1_000L;
	static final long TRANSFER_PER_TICK = 100L;
	public static final int MAX_LINKS = 32;

	public record PowerLink(BlockPos target, int meters) {
	}

	public final SimpleEnergyStorage energyStorage = new SimpleEnergyStorage(CAPACITY, MAX_INSERT, 0L) {
		@Override
		protected void onFinalCommit() {
			PowerAdapterBlockEntity.this.setChanged();
		}
	};

	private final List<PowerLink> links = new ArrayList<>();

	public PowerAdapterBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.POWER_ADAPTER_ENTITY, pos, state);
	}

	public List<PowerLink> links() {
		return List.copyOf(this.links);
	}

	boolean addLink(BlockPos target, int meters) {
		if (target.equals(this.worldPosition) || this.links.size() >= MAX_LINKS) {
			return false;
		}
		for (PowerLink existing : this.links) {
			if (existing.target().equals(target)) {
				return false;
			}
		}
		this.links.add(new PowerLink(target.immutable(), meters));
		if (this.level != null) {
			PowerLinkIndex.track(this.level, this.worldPosition);
		}
		this.sync();
		return true;
	}

	boolean removeLink(BlockPos target, Level level, Vec3 dropPoint) {
		Iterator<PowerLink> iterator = this.links.iterator();
		while (iterator.hasNext()) {
			PowerLink link = iterator.next();
			if (link.target().equals(target)) {
				iterator.remove();
				ItemEntity drop = new ItemEntity(level, dropPoint.x, dropPoint.y, dropPoint.z, new ItemStack(SkyfieldMod.powerWire(link.meters())));
				drop.setDefaultPickUpDelay();
				level.addFreshEntity(drop);
				this.sync();
				return true;
			}
		}
		return false;
	}

	/**
	 * Removes all links and drops their matching fixed-length wire reels at the
	 * adapter. Used by the UI/Shift-right-click and when a linked radio breaks.
	 */
	boolean reclaimAll(Level level) {
		if (this.links.isEmpty()) {
			return false;
		}
		for (PowerLink link : this.links) {
			Block.popResource(level, this.worldPosition, new ItemStack(SkyfieldMod.powerWire(link.meters())));
		}
		this.links.clear();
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
			PowerLink link = this.links.get(i);
			output.putLong("link_" + i, link.target().asLong());
			output.putInt("link_" + i + "_len", link.meters());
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
				int meters = input.getIntOr("link_" + i + "_len", 2);
				this.links.add(new PowerLink(BlockPos.of(packed), normalizeMeters(meters)));
			}
		}
	}

	private static int normalizeMeters(int meters) {
		return switch (meters) {
			case 2, 5, 10, 20, 50 -> meters;
			default -> 2;
		};
	}

	static void tick(Level level, BlockPos pos, BlockState state, PowerAdapterBlockEntity adapter) {
		if (level.isClientSide()) {
			return;
		}
		PowerLinkIndex.track(level, pos);
		// Broken radio: remove its link and recover the exact wire item. Only
		// prune loaded chunks so unloaded radios keep their links.
		boolean linksChanged = false;
		Iterator<PowerLink> iterator = adapter.links.iterator();
		while (iterator.hasNext()) {
			PowerLink link = iterator.next();
			if (level.hasChunkAt(link.target()) && !(level.getBlockEntity(link.target()) instanceof TransceiverBlockEntity)) {
				iterator.remove();
				Block.popResource(level, pos, new ItemStack(SkyfieldMod.powerWire(link.meters())));
				linksChanged = true;
			}
		}
		if (linksChanged) {
			adapter.sync();
		}

		long budget = Math.min(adapter.energyStorage.amount, TRANSFER_PER_TICK);
		long initialBudget = budget;
		if (budget <= 0L) {
			return;
		}
		for (PowerLink link : adapter.links) {
			if (budget <= 0L) {
				break;
			}
			BlockPos target = link.target();
			if (!level.hasChunkAt(target)) {
				continue;
			}
			if (level.getBlockEntity(target) instanceof TransceiverBlockEntity transceiver) {
				double distance = Math.sqrt(pos.distSqr(target));
				int lossBlocks = Math.max(1, (int)Math.round(distance));
				budget = feed(adapter, transceiver, budget, lossBlocks);
			}
		}
		if (budget < initialBudget) {
			adapter.setChanged();
		}
	}

	/**
	 * Second distribution pass at END_SERVER_TICK. The transceiver has already
	 * paid for its PA tick by then, so this refill leaves the tiny 30 E buffer
	 * full for UI/status checks on the next tick regardless of tile-tick order.
	 */
	public static void distributeAll(MinecraftServer server) {
		for (ServerLevel level : server.getAllLevels()) {
			for (BlockPos pos : PowerLinkIndex.adapters(level)) {
				if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof PowerAdapterBlockEntity adapter) {
					tick(level, pos, adapter.getBlockState(), adapter);
				}
			}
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
