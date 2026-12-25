package skyfield.fabric;

import net.minecraft.core.BlockPos;

/** A physical antenna terminal: a directly placed antenna or a mount holding an antenna item. */
public interface AntennaEndpoint {
	BlockPos getBlockPos();
	double swrAtCurrentModel(long frequencyHz);
	double gainDbiToward(double dx, double dy, double dz, long frequencyHz);
}
