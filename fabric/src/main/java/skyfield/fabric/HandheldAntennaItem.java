package skyfield.fabric;

import net.minecraft.world.item.Item;

/**
 * Antenna category that can be installed in the F1-111M MCX socket.
 * The electrical element length is carried by each antenna item, not by this
 * base class: A-B-0487 is 48.7 cm, while other antennas may have different
 * values. The item registry id remains the historical
 * skyfield:rubber_duck_antenna.
 */
public class HandheldAntennaItem extends Item {
	private final double electricalElementLengthMeters;

	public HandheldAntennaItem(Properties properties, double electricalElementLengthMeters) {
		super(properties);
		this.electricalElementLengthMeters = electricalElementLengthMeters;
	}

	public double electricalElementLengthMeters() {
		return electricalElementLengthMeters;
	}
}
