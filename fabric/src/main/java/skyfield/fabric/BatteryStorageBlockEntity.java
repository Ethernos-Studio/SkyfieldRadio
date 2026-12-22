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
 * B-LiFePO48L. Charge mode accepts pushed TRE energy; discharge mode actively
 * pushes into an adjacent insert-capable port (for example a PB-1 front face).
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
	private boolean discharging;

	public BatteryStorageBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.BATTERY_STORAGE_ENTITY, pos, state);
	}

	static void tick(Level level, BlockPos pos, BlockState state, BatteryStorageBlockEntity storage) {
		if (level.isClientSide() || !storage.discharging || storage.energyStorage.amount <= 0L) return;
		long budget = Math.min(MAX_DISCHARGE, storage.energyStorage.amount);
		for (Direction dir : Direction.values()) {
			if (budget <= 0L) break;
			BlockPos targetPos = pos.relative(dir);
			if (!level.hasChunkAt(targetPos)) continue;
			EnergyStorage target = EnergyStorage.SIDED.find(level, targetPos, dir.getOpposite());
			if (target == null || !target.supportsInsertion()) continue;
			long room = Math.max(0L, target.getCapacity() - target.getAmount());
			long wanted = Math.min(budget, room);
			if (wanted <= 0L) continue;
			try (Transaction transaction = Transaction.openOuter()) {
				long inserted = target.insert(wanted, transaction);
				if (inserted > 0L) {
					storage.energyStorage.amount -= inserted;
					budget -= inserted;
					storage.setChanged();
				}
				transaction.commit();
			}
		}
	}

	void toggleDischarging() {
		discharging = !discharging;
		setChanged();
	}

	void sendStatus(ServerPlayer player) {
		player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
			"B-LiFePO48L · %d / %d E · %s",
			energyStorage.amount, CAPACITY, discharging ? "放电/输出模式" : "充电/储能模式")));
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		energyStorage.amount = Math.clamp(input.getLongOr("energy", 0L), 0L, CAPACITY);
		discharging = input.getBooleanOr("discharging", false);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putLong("energy", energyStorage.amount);
		output.putBoolean("discharging", discharging);
	}
}
