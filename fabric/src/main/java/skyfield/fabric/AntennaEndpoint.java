package skyfield.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** A physical antenna terminal: a directly placed antenna or a mount holding an antenna item. */
public interface AntennaEndpoint {
	BlockPos getBlockPos();
	double swrAtCurrentModel(long frequencyHz);
	double gainDbiToward(double dx, double dy, double dz, long frequencyHz);
	default Vec3 feedPoint() { return Vec3.atCenterOf(getBlockPos()); }
	default dev.groundwave.antenna.Polarization polarizationAt(long frequencyHz) {
		return dev.groundwave.antenna.Polarization.VERTICAL;
	}
}
