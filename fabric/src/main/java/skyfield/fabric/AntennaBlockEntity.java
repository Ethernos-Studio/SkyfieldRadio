package skyfield.fabric;

import dev.groundwave.antenna.DipoleGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class AntennaBlockEntity extends BlockEntity {
	/** Nominal radiating-element length of A-I-0487 (48.7 cm); only this antenna uses this value. */
	public static final double ELECTRICAL_ELEMENT_LENGTH_M = 0.487;
	/** Physically shortened half-wave dipole tuned near the 2 m calling frequency. */
	public static final DipoleGeometry GEOMETRY = new DipoleGeometry(0.9786, 0.001);
	public static final double DEFAULT_SWR = GEOMETRY.swr50(145_500_000.0);
	public static final double DEFAULT_GAIN_DBI = 2.15;

	public AntennaBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.ANTENNA_ENTITY, pos, state);
	}

	public static double swrAt(long frequencyHz) {
		return GEOMETRY.swr50(frequencyHz);
	}
}
