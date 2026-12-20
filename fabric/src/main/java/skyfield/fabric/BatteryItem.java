package skyfield.fabric;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.network.chat.Component;
import java.util.function.Consumer;
import team.reborn.energy.api.base.SimpleEnergyItem;

/**
 * Skyfield L2A: Li-ion, 2 x 3.7 V (7.4 V nominal), A-size, 11,100 mWh.
 *
 * Skyfield keeps 1 E/t = 1 W and one tick is 0.05 s, so 1 E = 0.05 J.
 * 11,100 mWh = 39,960 J = 799,200 E.
 */
public final class BatteryItem extends Item implements SimpleEnergyItem {
	public static final long CAPACITY_E = 799_200L;
	public static final long MAX_TRANSFER_E_PER_TICK = 1_000L;
	public static final double NOMINAL_VOLTS = 7.4;
	public static final int STORED_MWH = 11_100;

	public BatteryItem(Properties properties) {
		super(properties);
	}

	@Override
	public long getEnergyCapacity(ItemStack stack) {
		return CAPACITY_E;
	}

	@Override
	public long getEnergyMaxInput(ItemStack stack) {
		return MAX_TRANSFER_E_PER_TICK;
	}

	@Override
	public long getEnergyMaxOutput(ItemStack stack) {
		return MAX_TRANSFER_E_PER_TICK;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
			Consumer<Component> consumer, TooltipFlag flag) {
		long stored = Math.clamp(this.getStoredEnergy(stack), 0L, CAPACITY_E);
		double percent = 100.0 * stored / CAPACITY_E;
		consumer.accept(Component.literal(String.format(java.util.Locale.ROOT,
			"电量：%d / %d E (%.1f%%)", stored, CAPACITY_E, percent)));
		consumer.accept(Component.literal("Li-ion · 7.4 V (2×3.7 V) · 11,100 mWh · A型"));
	}
}
