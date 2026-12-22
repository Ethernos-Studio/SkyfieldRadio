package skyfield.fabric;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/**
 * B-LiFePO48L. It joins the Skyfield power-wire network automatically:
 * adapters push surplus into it; when a linked adapter is low the battery
 * pushes energy back to that adapter, which then feeds the normal loads.
 * Machines never extract from this block (maxExtract stays zero).
 */
public final class BatteryStorageBlockEntity extends BlockEntity {
	public static final long CAPACITY = 4_000_000L;
	public static final long MAX_INSERT = 1_000L;
	public static final long MAX_DISCHARGE = 1_000L;
	public final SimpleEnergyStorage energyStorage = new SimpleEnergyStorage(CAPACITY, MAX_INSERT, 0L) {
		@Override
		protected void onFinalCommit() {
			BatteryStorageBlockEntity.this.setChanged();
		}
	};
	private boolean exporting;

	public BatteryStorageBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.BATTERY_STORAGE_ENTITY, pos, state);
	}

	static void tick(Level level, BlockPos pos, BlockState state, BatteryStorageBlockEntity storage) {
		if (level.isClientSide() || storage.energyStorage.amount <= 0L) return;
		long budget = Math.min(MAX_DISCHARGE, storage.energyStorage.amount);
		storage.exporting = false;
		for (BlockPos adapterPos : PowerLinkIndex.adapters(level)) {
			if (budget <= 0L) break;
			if (!level.hasChunkAt(adapterPos)) continue;
			if (!(level.getBlockEntity(adapterPos) instanceof PowerAdapterBlockEntity adapter)
				|| !adapter.hasLinkTo(pos)) continue;
			// Only supply the adapter when its own buffer is low; an active
			// generator still has priority and can keep charging the battery.
			if (adapter.energyStorage.amount >= adapter.transferPerTick()
				|| adapter.energyStorage.amount >= adapter.energyStorage.capacity) continue;
			long room = adapter.energyStorage.capacity - adapter.energyStorage.amount;
			long wanted = Math.min(budget, Math.min(room, adapter.transferPerTick()));
			try (Transaction transaction = Transaction.openOuter()) {
				long inserted = adapter.energyStorage.insert(wanted, transaction);
				if (inserted > 0L) {
					storage.energyStorage.amount -= inserted;
					budget -= inserted;
					storage.exporting = true;
					storage.setChanged();
				}
				transaction.commit();
			}
		}
	}

	boolean exporting() {
		return exporting;
	}

	void sendStatus(ServerPlayer player) {
		player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
			"B-LiFePO48L · %d / %d E · 电网自动",
			energyStorage.amount, CAPACITY)));
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		energyStorage.amount = Math.clamp(input.getLongOr("energy", 0L), 0L, CAPACITY);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putLong("energy", energyStorage.amount);
	}
}
