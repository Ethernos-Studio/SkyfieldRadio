package skyfield.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import team.reborn.energy.api.base.SimpleEnergyItem;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/** One-slot universal Team Reborn item-battery charger. Insert/remove with right-click. */
public final class BatteryChargerBlockEntity extends BlockEntity {
	public static final long CAPACITY = 8_000L;
	public static final long MAX_INSERT = 1_000L;
	public static final long CHARGE_PER_TICK = 100L;
	public static final String BATTERY_KEY = "battery";

	public final SimpleEnergyStorage energyStorage = new SimpleEnergyStorage(CAPACITY, MAX_INSERT, 0L) {
		@Override
		protected void onFinalCommit() {
			BatteryChargerBlockEntity.this.setChanged();
		}
	};
	private ItemStack battery = ItemStack.EMPTY;

	public BatteryChargerBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.BATTERY_CHARGER_ENTITY, pos, state);
	}

	public boolean hasBattery() {
		return !this.battery.isEmpty();
	}

	public ItemStack battery() {
		return this.battery;
	}

	boolean acceptBattery(ItemStack stack) {
		if (this.hasBattery() || !(stack.getItem() instanceof SimpleEnergyItem)) {
			return false;
		}
		this.battery = stack.copyWithCount(1);
		this.setChanged();
		return true;
	}

	ItemStack takeBattery() {
		ItemStack result = this.battery;
		this.battery = ItemStack.EMPTY;
		this.setChanged();
		return result;
	}

	void dropBattery(Level level) {
		if (!this.battery.isEmpty()) {
			Block.popResource(level, this.worldPosition, this.battery);
			this.battery = ItemStack.EMPTY;
		}
	}

	static void tick(Level level, BlockPos pos, BlockState state, BatteryChargerBlockEntity charger) {
		if (level.isClientSide() || charger.battery.isEmpty() || charger.energyStorage.amount <= 0L) {
			return;
		}
		if (!(charger.battery.getItem() instanceof SimpleEnergyItem item)) {
			return;
		}
		long capacity = item.getEnergyCapacity(charger.battery);
		long stored = Math.min(item.getStoredEnergy(charger.battery), capacity);
		long moved = Math.min(Math.min(capacity - stored, CHARGE_PER_TICK), charger.energyStorage.amount);
		if (moved > 0L) {
			item.setStoredEnergy(charger.battery, stored + moved);
			charger.energyStorage.amount -= moved;
			charger.setChanged();
		}
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putLong("energy", this.energyStorage.amount);
		output.store(BATTERY_KEY, ItemStack.OPTIONAL_CODEC, this.battery);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		this.energyStorage.amount = Math.clamp(input.getLongOr("energy", 0L), 0L, CAPACITY);
		this.battery = input.read(BATTERY_KEY, ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
	}
}
