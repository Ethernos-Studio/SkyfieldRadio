package skyfield.fabric;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Read-only client/server query for the F-145Mo always-listening flag. */
public final class HandheldMonitor {
	private HandheldMonitor() {
	}

	public static boolean isMonitoring(ItemStack stack) {
		if (stack.getItem() != SkyfieldMod.F145MO_ITEM) {
			return false;
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getBooleanOr("monitor", false);
	}
}
