package skyfield.fabric;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
 * Network server hosting an RTL2832U-R820T SDR module. Physical links are explicit:
 * power wire from a PB-1 adapter, coax from this ANT port to an antenna (or DL-1/AT-100).
 */
public final class NetworkServerBlockEntity extends BlockEntity {
	public static final long CAPACITY = 4_000L;
	public static final long MAX_INSERT = 500L;
	public static final long ENERGY_PER_TICK = 4L;
	public static final int DEFAULT_WEB_PORT = 18283;
	public static final long MIN_FREQ_HZ = 500_000L;        // RTL2832U HF direct-sampling floor
	public static final long MAX_FREQ_HZ = 1_766_000_000L;  // R820T upper tuning limit

	private static final Map<String, BlockPos> ALLOCATED_IPS = new ConcurrentHashMap<>();
	private static int nextIpSuffix = 11;

	public final SimpleEnergyStorage energyStorage = new SimpleEnergyStorage(CAPACITY, MAX_INSERT, 0L) {
		@Override
		protected void onFinalCommit() {
			NetworkServerBlockEntity.this.setChanged();
		}
	};

	private ItemStack sdrModule = ItemStack.EMPTY;
	public BlockPos antennaPos;
	public int coaxMeters;
	public String coaxLabel = "";
	private String assignedIp = "";
	private int webPort = DEFAULT_WEB_PORT;
	private long lastPoweredTick = Long.MIN_VALUE;

	public NetworkServerBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.NETWORK_SERVER_ENTITY, pos, state);
	}

	public boolean hasModule() {
		return !this.sdrModule.isEmpty() && this.sdrModule.is(SkyfieldMod.RTL2832U_SDR_ITEM);
	}

	public ItemStack moduleStack() {
		return this.sdrModule.copy();
	}

	public String assignedIp() {
		if (this.assignedIp.isEmpty()) {
			this.assignedIp = allocateIp(this.worldPosition);
		}
		return this.assignedIp;
	}

	public int webPort() {
		return this.webPort;
	}

	void setWebPort(int port) {
		this.webPort = Math.clamp(port, 1024, 65535);
		this.sync();
	}

	public boolean isPoweredNow() {
		return this.level != null && this.level.getGameTime() - this.lastPoweredTick <= 5L;
	}

	public boolean isSdrOnline() {
		return this.hasModule() && this.isPoweredNow();
	}

	public AntennaEndpoint rxAntenna() {
		return TransceiverBlockEntity.resolveAntenna(this.level, this.antennaPos);
	}

	public boolean isAntennaConnected() {
		return this.antennaPos != null && this.rxAntenna() != null;
	}

	public int totalCoaxMeters() {
		int meters = this.coaxMeters;
		if (this.antennaPos != null && this.level != null) {
			var ep = this.level.getBlockEntity(this.antennaPos);
			if (ep instanceof DuplexerBlockEntity dl) meters += dl.coaxMeters;
			else if (ep instanceof At100BlockEntity atu) meters += atu.coaxMeters;
		}
		return meters;
	}

	boolean connectAntenna(BlockPos target, int meters) {
		if (this.antennaPos != null) {
			return false;
		}
		this.antennaPos = target.immutable();
		this.coaxMeters = meters;
		this.coaxLabel = "";
		this.sync();
		return true;
	}

	public boolean removeAntenna(Level level, Vec3 dropPoint) {
		if (this.antennaPos == null) {
			return false;
		}
		int meters = this.coaxMeters;
		this.antennaPos = null;
		this.coaxMeters = 0;
		this.coaxLabel = "";
		if (meters > 0) {
			ItemEntity drop = new ItemEntity(level, dropPoint.x, dropPoint.y, dropPoint.z,
				new ItemStack(SkyfieldMod.coaxWire(meters)));
			drop.setDefaultPickUpDelay();
			level.addFreshEntity(drop);
		}
		this.sync();
		return true;
	}

	void setCoaxLabel(String label) {
		this.coaxLabel = label == null ? "" : label;
		this.sync();
	}

	boolean insertModuleFromInventory(ServerPlayer player) {
		if (this.hasModule()) {
			return false;
		}
		var inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack stack = inv.getItem(i);
			if (!stack.isEmpty() && stack.is(SkyfieldMod.RTL2832U_SDR_ITEM)) {
				this.sdrModule = stack.copyWithCount(1);
				inv.removeItem(i, 1);
				this.sync();
				return true;
			}
		}
		return false;
	}

	public boolean insertModuleStack(ItemStack stack, boolean shrink) {
		if (this.hasModule() || stack.isEmpty() || !stack.is(SkyfieldMod.RTL2832U_SDR_ITEM)) {
			return false;
		}
		this.sdrModule = stack.copyWithCount(1);
		if (shrink) {
			stack.shrink(1);
		}
		this.sync();
		return true;
	}

	public ItemStack takeModule() {
		ItemStack out = this.sdrModule.copy();
		this.sdrModule = ItemStack.EMPTY;
		this.sync();
		return out;
	}

	public void dropContentsOnBreak(Level level, BlockPos pos, boolean dropCoax) {
		if (!this.sdrModule.isEmpty()) {
			ItemStack out = this.takeModuleNoSync();
			if (!level.isClientSide()) Block.popResource(level, pos, out);
		}
		if (dropCoax && this.coaxMeters > 0 && !level.isClientSide()) {
			Block.popResource(level, pos, new ItemStack(SkyfieldMod.coaxWire(this.coaxMeters)));
		}
		this.antennaPos = null;
		this.coaxMeters = 0;
		this.coaxLabel = "";
		this.setChanged();
	}

	private ItemStack takeModuleNoSync() {
		ItemStack out = this.sdrModule;
		this.sdrModule = ItemStack.EMPTY;
		return out;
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
		output.putLong("antenna_pos", this.antennaPos == null ? 0L : this.antennaPos.asLong());
		output.putInt("coax_meters", this.coaxMeters);
		output.putString("coax_label", this.coaxLabel);
		output.putString("assigned_ip", this.assignedIp());
		output.putInt("web_port", this.webPort);
		output.store("sdr_module", ItemStack.OPTIONAL_CODEC, this.sdrModule);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		this.energyStorage.amount = Math.clamp(input.getLongOr("energy", 0L), 0L, CAPACITY);
		long packed = input.getLongOr("antenna_pos", 0L);
		this.antennaPos = packed == 0L ? null : BlockPos.of(packed);
		this.coaxMeters = Math.max(0, input.getIntOr("coax_meters", 0));
		this.coaxLabel = input.getStringOr("coax_label", "");
		this.assignedIp = input.getStringOr("assigned_ip", "");
		this.webPort = Math.clamp(input.getIntOr("web_port", DEFAULT_WEB_PORT), 1024, 65535);
		this.sdrModule = input.read("sdr_module", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
		if (!this.sdrModule.isEmpty() && !this.sdrModule.is(SkyfieldMod.RTL2832U_SDR_ITEM)) {
			this.sdrModule = ItemStack.EMPTY;
		}
		if (this.assignedIp.isEmpty()) {
			this.assignedIp = allocateIp(this.worldPosition);
		} else {
			ALLOCATED_IPS.putIfAbsent(this.assignedIp, this.worldPosition);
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

	private static String allocateIp(BlockPos pos) {
		for (int attempt = 0; attempt < 250; attempt++) {
			int suffix;
			synchronized (NetworkServerBlockEntity.class) {
				suffix = nextIpSuffix++;
				if (nextIpSuffix > 250) nextIpSuffix = 11;
			}
			String candidate = "192.168.20." + suffix;
			BlockPos existing = ALLOCATED_IPS.putIfAbsent(candidate, pos.immutable());
			if (existing == null || existing.equals(pos)) {
				return candidate;
			}
		}
		return "192.168.21." + (Math.abs(pos.hashCode()) % 250 + 2);
	}

	static void tick(Level level, BlockPos pos, BlockState state, NetworkServerBlockEntity server) {
		if (level.isClientSide()) {
			return;
		}
		NetworkServerIndex.track(level, pos);
		server.assignedIp();
		if (!server.worldPosition.equals(ALLOCATED_IPS.get(server.assignedIp))) {
			server.assignedIp = allocateIp(pos);
		}
		if (server.antennaPos != null && level.hasChunkAt(server.antennaPos)) {
			BlockEntity target = level.getBlockEntity(server.antennaPos);
			boolean valid = target instanceof AntennaEndpoint || target instanceof DuplexerBlockEntity;
			if (!valid) {
				server.removeAntenna(level, Vec3.atCenterOf(pos));
			}
		}
		long now = level.getGameTime();
		if (server.energyStorage.amount >= ENERGY_PER_TICK) {
			server.energyStorage.amount -= ENERGY_PER_TICK;
			server.lastPoweredTick = now;
			if (now % 20L == 0L) {
				server.setChanged();
			}
		}
	}
}
