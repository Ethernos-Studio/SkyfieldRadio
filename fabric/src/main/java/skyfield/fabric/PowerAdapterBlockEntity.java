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
import team.reborn.energy.api.EnergyStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;

/**
 * Standard-energy boundary for Skyfield. External Team Reborn Energy cables
 * push into its single textured port; stored energy is sent over invisible
 * endpoint links created with fixed-length power wire reels. Links only show
 * as white lines while the player holds the Line Tracer.
 */
public final class PowerAdapterBlockEntity extends BlockEntity {
	public static final long STANDARD_CAPACITY = 150L;
	public static final long ADVANCED_CAPACITY = 540L;
	public static final long HUB_CAPACITY = 540L;
	public static final long MAX_INSERT = 1_000L;
	public static final long STANDARD_TRANSFER = 100L;
	public static final long ADVANCED_TRANSFER = 360L;
	public static final long HUB_TRANSFER = 360L;
	public static final int ADAPTER_MAX_LINKS = 2;
	public static final int HUB_MAX_LINKS = 8;

	public record PowerLink(BlockPos target, int meters, String label) {
	}

	public final SimpleEnergyStorage energyStorage;
	private final boolean hub;
	private final boolean advanced;
	private final long transferPerTick;
	private final int maxLinks;

	private final List<PowerLink> links = new ArrayList<>();
	/** Game tick of the last distribution run; prevents double draw from block ticker + END_SERVER_TICK. */
	private long lastDistributeGameTick = Long.MIN_VALUE;

	public PowerAdapterBlockEntity(BlockPos pos, BlockState state) {
		super(state.getBlock() == SkyfieldMod.POWER_HUB ? SkyfieldMod.POWER_HUB_ENTITY
			: state.getBlock() == SkyfieldMod.ADVANCED_POWER_ADAPTER ? SkyfieldMod.ADVANCED_POWER_ADAPTER_ENTITY
			: SkyfieldMod.POWER_ADAPTER_ENTITY, pos, state);
		this.hub = state.getBlock() == SkyfieldMod.POWER_HUB;
		this.advanced = state.getBlock() == SkyfieldMod.ADVANCED_POWER_ADAPTER;
		long capacity = this.hub ? HUB_CAPACITY : this.advanced ? ADVANCED_CAPACITY : STANDARD_CAPACITY;
		this.transferPerTick = this.hub ? HUB_TRANSFER : this.advanced ? ADVANCED_TRANSFER : STANDARD_TRANSFER;
		this.maxLinks = this.hub ? HUB_MAX_LINKS : ADAPTER_MAX_LINKS;
		this.energyStorage = new SimpleEnergyStorage(capacity, MAX_INSERT, 0L) {
			@Override
			protected void onFinalCommit() {
				PowerAdapterBlockEntity.this.setChanged();
			}
		};
	}

	public boolean isHub() {
		return this.hub;
	}

	public boolean isAdvanced() {
		return this.advanced;
	}

	public long transferPerTick() {
		return this.transferPerTick;
	}

	public int maxLinks() {
		return this.maxLinks;
	}

	public String displayName() {
		if (this.hub) {
			return "Skyfield™ Power Hub";
		}
		return this.advanced ? "Skyfield™ PB-1 Power Adapter Pro" : "Skyfield™ PB-1 Power Adapter";
	}

	public List<PowerLink> links() {
		return List.copyOf(this.links);
	}

	boolean hasLinkTo(BlockPos target) {
		for (PowerLink link : this.links) {
			if (link.target().equals(target)) return true;
		}
		return false;
	}

	boolean addLink(BlockPos target, int meters) {
		if (target.equals(this.worldPosition) || this.links.size() >= this.maxLinks) {
			return false;
		}
		for (PowerLink existing : this.links) {
			if (existing.target().equals(target)) {
				return false;
			}
		}
		this.links.add(new PowerLink(target.immutable(), meters, ""));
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

	boolean setLinkLabel(BlockPos target, String label) {
		for (int i = 0; i < this.links.size(); i++) {
			PowerLink link = this.links.get(i);
			if (link.target().equals(target)) {
				this.links.set(i, new PowerLink(link.target(), link.meters(), label));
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
			output.putString("link_" + i + "_label", link.label());
		}
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		this.energyStorage.amount = Math.clamp(input.getLongOr("energy", 0L), 0L, this.energyStorage.capacity);
		this.links.clear();
		int count = Math.clamp(input.getIntOr("link_count", 0), 0, this.maxLinks);
		for (int i = 0; i < count; i++) {
			long packed = input.getLongOr("link_" + i, 0L);
			if (packed != 0L) {
				int meters = input.getIntOr("link_" + i + "_len", 2);
				String label = input.getStringOr("link_" + i + "_label", "");
				this.links.add(new PowerLink(BlockPos.of(packed), normalizeMeters(meters), label));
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
		long gameTick = level.getGameTime();
		if (adapter.lastDistributeGameTick == gameTick) {
			return;
		}
		adapter.lastDistributeGameTick = gameTick;
		PowerLinkIndex.track(level, pos);
		// Broken radio: remove its link and recover the exact wire item. Only
		// prune loaded chunks so unloaded radios keep their links.
		boolean linksChanged = false;
		Iterator<PowerLink> iterator = adapter.links.iterator();
		while (iterator.hasNext()) {
			PowerLink link = iterator.next();
			if (!level.hasChunkAt(link.target())) {
				continue;
			}
			BlockEntity targetEntity = level.getBlockEntity(link.target());
			boolean validTarget = targetEntity instanceof TransceiverBlockEntity
				|| targetEntity instanceof BatteryChargerBlockEntity
				|| targetEntity instanceof RepeaterControllerBlockEntity
				|| targetEntity instanceof NetworkServerBlockEntity
				|| (!adapter.hub && targetEntity instanceof PowerAdapterBlockEntity node && node.isHub())
				|| (!(targetEntity instanceof PowerAdapterBlockEntity) && externalEnergy(level, link.target()) != null);
			if (!validTarget) {
				iterator.remove();
				Block.popResource(level, pos, new ItemStack(SkyfieldMod.powerWire(link.meters())));
				linksChanged = true;
			}
		}
		if (linksChanged) {
			adapter.sync();
		}

		long budget = Math.min(adapter.energyStorage.amount, adapter.transferPerTick);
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
			BlockEntity targetEntity = level.getBlockEntity(target);
			if (targetEntity instanceof TransceiverBlockEntity transceiver) {
				double distance = Math.sqrt(pos.distSqr(target));
				int lossBlocks = Math.max(1, (int)Math.round(distance));
				budget = feed(adapter, transceiver, budget, lossBlocks);
			} else if (!adapter.hub && targetEntity instanceof PowerAdapterBlockEntity hubTarget && hubTarget.isHub()) {
				double distance = Math.sqrt(pos.distSqr(target));
				int lossBlocks = Math.max(1, (int)Math.round(distance));
				budget = feedHub(adapter, hubTarget, budget, lossBlocks);
			} else if (targetEntity instanceof BatteryChargerBlockEntity charger) {
				double distance = Math.sqrt(pos.distSqr(target));
				int lossBlocks = Math.max(1, (int)Math.round(distance));
				budget = feedCharger(adapter, charger, budget, lossBlocks);
			} else if (targetEntity instanceof RepeaterControllerBlockEntity controller) {
				double distance = Math.sqrt(pos.distSqr(target));
				int lossBlocks = Math.max(1, (int)Math.round(distance));
				budget = feedController(adapter, controller, budget, lossBlocks);
			} else if (targetEntity instanceof NetworkServerBlockEntity ns) {
				double distance = Math.sqrt(pos.distSqr(target));
				int lossBlocks = Math.max(1, (int)Math.round(distance));
				budget = feedServer(adapter, ns, budget, lossBlocks);
			} else if (!(targetEntity instanceof PowerAdapterBlockEntity)) {
				EnergyStorage storage = externalEnergy(level, target);
				if (storage != null) {
					double distance = Math.sqrt(pos.distSqr(target));
					int lossBlocks = Math.max(1, (int)Math.round(distance));
					budget = feedExternal(adapter, storage, budget, lossBlocks);
				}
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
		long room = transceiver.energyCapacity - transceiver.energyStorage.amount;
		if (room <= 0L) {
			return budget;
		}
		double keep = Math.max(0.2, 1.0 - 0.01 * lossBlocks);
		// Supply wire loss from the adapter side so the target actually receives its deficit
		// (previously floor(wanted*keep) under-delivered below PA draw and browned out transmitters).
		// Cap per-link intake at 64 E so two devices sharing an adapter never starve each other.
		long targetIntake = Math.min(room, 64L);
		long wanted = Math.min(budget, (long)Math.ceil(targetIntake / keep));
		long delivered = Math.min(room, (long)Math.floor(wanted * keep));
		if (delivered > 0L) {
			adapter.energyStorage.amount -= wanted;
			transceiver.energyStorage.amount += delivered;
			// Energy refill only marks dirty; open panels already get JSON updates every 10 ticks.
			// Calling sync() here sent full BE NBT packets 20-40 times/sec per powered radio.
			transceiver.setChanged();
		}
		return budget - wanted;
	}

	private static long feedHub(PowerAdapterBlockEntity adapter, PowerAdapterBlockEntity hub, long budget, int lossBlocks) {
		long room = hub.energyStorage.capacity - hub.energyStorage.amount;
		if (room <= 0L) {
			return budget;
		}
		long wanted = Math.min(budget, room);
		double keep = Math.max(0.2, 1.0 - 0.01 * lossBlocks);
		long delivered = (long)Math.floor(wanted * keep);
		if (delivered > 0L) {
			adapter.energyStorage.amount -= delivered;
			hub.energyStorage.amount += delivered;
			hub.setChanged();
		}
		return budget - delivered;
	}

	private static long feedCharger(PowerAdapterBlockEntity adapter, BatteryChargerBlockEntity charger,
			long budget, int lossBlocks) {
		long room = charger.energyStorage.capacity - charger.energyStorage.amount;
		if (room <= 0L) {
			return budget;
		}
		long wanted = Math.min(budget, room);
		double keep = Math.max(0.2, 1.0 - 0.01 * lossBlocks);
		long delivered = (long)Math.floor(wanted * keep);
		if (delivered > 0L) {
			adapter.energyStorage.amount -= delivered;
			charger.energyStorage.amount += delivered;
			charger.setChanged();
		}
		return budget - delivered;
	}

	/** Finds a push-accepting Team Reborn Energy port on any other mod's block. */
	static EnergyStorage externalEnergy(Level level, BlockPos pos) {
		for (net.minecraft.core.Direction direction : net.minecraft.core.Direction.values()) {
			EnergyStorage storage = EnergyStorage.SIDED.find(level, pos, direction);
			if (storage != null && storage.supportsInsertion()) {
				return storage;
			}
		}
		return null;
	}

	private static long feedExternal(PowerAdapterBlockEntity adapter, EnergyStorage target, long budget, int lossBlocks) {
		long room = target.getCapacity() - target.getAmount();
		if (room <= 0L) {
			return budget;
		}
		long wanted = Math.min(budget, room);
		double keep = Math.max(0.2, 1.0 - 0.01 * lossBlocks);
		long delivered = (long)Math.floor(wanted * keep);
		if (delivered > 0L) {
			long inserted;
			try (Transaction transaction = Transaction.openOuter()) {
				inserted = target.insert(delivered, transaction);
				if (inserted > 0L) {
					adapter.energyStorage.amount -= inserted;
				}
				transaction.commit();
			}
			return budget - inserted;
		}
		return budget;
	}

	private static long feedServer(PowerAdapterBlockEntity adapter, NetworkServerBlockEntity server,
			long budget, int lossBlocks) {
		long room = server.energyStorage.capacity - server.energyStorage.amount;
		if (room <= 0L) return budget;
		double keep = Math.max(0.2, 1.0 - 0.01 * lossBlocks);
		long targetIntake = Math.min(room, 32L);
		long wanted = Math.min(budget, (long)Math.ceil(targetIntake / keep));
		long delivered = Math.min(room, (long)Math.floor(wanted * keep));
		if (delivered > 0L) {
			adapter.energyStorage.amount -= wanted;
			server.energyStorage.amount += delivered;
			server.setChanged();
		}
		return budget - wanted;
	}

	private static long feedController(PowerAdapterBlockEntity adapter, RepeaterControllerBlockEntity controller,
			long budget, int lossBlocks) {
		long room = controller.energyStorage.capacity - controller.energyStorage.amount;
		if (room <= 0L) return budget;
		double keep = Math.max(0.2, 1.0 - 0.01 * lossBlocks);
		// Top up controller logic supply gradually (max 32 E/t delivered) so a large 8000 E controller
		// tank never drains the shared adapter budget away from transceiver PA draws.
		long targetIntake = Math.min(room, 32L);
		long wanted = Math.min(budget, (long)Math.ceil(targetIntake / keep));
		long delivered = Math.min(room, (long)Math.floor(wanted * keep));
		if (delivered > 0L) {
			adapter.energyStorage.amount -= wanted;
			controller.energyStorage.amount += delivered;
			controller.setChanged();
		}
		return budget - wanted;
	}
}
