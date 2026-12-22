package skyfield.fabric;

import net.minecraft.world.item.Item;

/**
 * Antenna category that can be installed in the F1-111M MCX socket.
 * The A-B-0487 rubber-duck antenna has a specified electrical element length
 * of 48.7 cm (0.487 m); the item registry id remains the historical
 * skyfield:rubber_duck_antenna.
 */
public class HandheldAntennaItem extends Item {
	public static final double ELECTRICAL_ELEMENT_LENGTH_M = 0.487;

	public HandheldAntennaItem(Properties properties) {
		super(properties);
	}
}
