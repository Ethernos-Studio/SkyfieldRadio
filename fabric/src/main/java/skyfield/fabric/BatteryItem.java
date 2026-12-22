package skyfield.fabric;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.network.chat.Component;
import java.util.function.Consumer;
import team.reborn.energy.api.base.SimpleEnergyItem;

/**
 * Skyfield B-L2A: Li-ion, 2 x 3.7 V (7.4 V nominal), A-size.
 * Capacity is stored in the Team Reborn Energy unit (E), not J/Wh:
 * 40,000 E = 10 coal = 53.33 planks (coal 4,000 E, plank 750 E).
 */
public final class BatteryItem extends Item implements SimpleEnergyItem {
	public static final long CAPACITY_E = 40_000L;
	public static final long MAX_TRANSFER_E_PER_TICK = 1_000L;
	public static final double NOMINAL_VOLTS = 7.4;
	private static final double INTERNAL_RESISTANCE_OHMS = 0.16;
	private static final double[] SOC_POINTS = {0.0, 0.05, 0.10, 0.20, 0.30, 0.50, 0.70, 0.90, 1.0};
	private static final double[] VOLT_POINTS = {6.00, 6.40, 6.80, 7.00, 7.20, 7.40, 7.70, 8.00, 8.40};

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
		consumer.accept(Component.literal("TRE 参考：" + TeamRebornEnergy.equivalent(CAPACITY_E)));
		consumer.accept(Component.literal(String.format(java.util.Locale.ROOT,
			"电压：%.2f V（2S Li-ion，内阻 %.2f Ω）", voltageForEnergy(stored), INTERNAL_RESISTANCE_OHMS)));
		consumer.accept(Component.literal("Li-ion · 7.4 V (2×3.7 V) · A型"));
	}

	public static double stateOfCharge(long storedE) {
		return Math.clamp((double)storedE / CAPACITY_E, 0.0, 1.0);
	}

	/** Open-circuit voltage: a piecewise-linear 2S Li-ion discharge curve (6.0–8.4 V). */
	public static double voltageForSoc(double soc) {
		double s = Math.clamp(soc, 0.0, 1.0);
		for (int i = 1; i < SOC_POINTS.length; i++) {
			if (s <= SOC_POINTS[i]) {
				double t = (s - SOC_POINTS[i - 1]) / (SOC_POINTS[i] - SOC_POINTS[i - 1]);
				return VOLT_POINTS[i - 1] + (VOLT_POINTS[i] - VOLT_POINTS[i - 1]) * t;
			}
		}
		return VOLT_POINTS[VOLT_POINTS.length - 1];
	}

	public static double voltageForEnergy(long storedE) {
		return voltageForSoc(stateOfCharge(storedE));
	}

	public static double terminalVoltage(long storedE, double currentAmps) {
		return Math.max(5.0, voltageForEnergy(storedE) - INTERNAL_RESISTANCE_OHMS * Math.max(0.0, currentAmps));
	}
}
