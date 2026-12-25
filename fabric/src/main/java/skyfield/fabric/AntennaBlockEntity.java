package skyfield.fabric;

import dev.groundwave.antenna.DipoleGeometry;
import dev.groundwave.antenna.GroundPlaneGeometry;
import dev.groundwave.antenna.HalfWaveDipole;
import dev.groundwave.antenna.YagiGeometry;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class AntennaBlockEntity extends BlockEntity implements AntennaEndpoint {
	/** Nominal radiating-element length of A-I-0487 (48.7 cm); only this antenna uses this value. */
	public static final double ELECTRICAL_ELEMENT_LENGTH_M = 0.487;
	/** Physically shortened half-wave dipole tuned near the 2 m calling frequency. */
	public static final DipoleGeometry GEOMETRY = new DipoleGeometry(0.9786, 0.001);
	// A-GP-144: lambda/4 ground plane, 4 radials, 2 m design (145.5 MHz).
	public static final GroundPlaneGeometry GP_144 = new GroundPlaneGeometry(145_500_000.0, 0.5152, 36.0, 14.0, 2.15, 4);
	// A-GP-185: approximate 5/8 lambda ground plane, 5 radials, 2 m design.
	public static final GroundPlaneGeometry GP_185 = new GroundPlaneGeometry(145_500_000.0, 1.2879, 55.0, 7.0, 3.5, 5);
	public static final YagiGeometry YAGI_U4V7_15 = YagiGeometry.aYU4V7_15();
	public static final YagiGeometry YAGI_U5V3_15 = YagiGeometry.aYU5V3_15();
	public static final YagiGeometry YAGI_U7V4_15 = YagiGeometry.aYU7V4_15();
	public static final double DEFAULT_SWR = GEOMETRY.swr50(145_500_000.0);
	public static final double DEFAULT_GAIN_DBI = 2.15;

	public AntennaBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.ANTENNA_ENTITY, pos, state);
	}

	public static double swrAt(long frequencyHz) {
		return GEOMETRY.swr50(frequencyHz);
	}

	public double swrAtCurrentModel(long frequencyHz) {
		var block = this.getBlockState().getBlock();
		if (block == SkyfieldMod.AGP_144) return GP_144.swr50(frequencyHz);
		if (block == SkyfieldMod.AGP_185) return GP_185.swr50(frequencyHz);
		if (block == SkyfieldMod.A_Y_U4V7_15) return YAGI_U4V7_15.swr50(frequencyHz);
		if (block == SkyfieldMod.A_Y_U5V3_15) return YAGI_U5V3_15.swr50(frequencyHz);
		if (block == SkyfieldMod.A_Y_U7V4_15) return YAGI_U7V4_15.swr50(frequencyHz);
		return GEOMETRY.swr50(frequencyHz);
	}

	public double gainDbiCurrentModel() {
		var block = this.getBlockState().getBlock();
		if (block == SkyfieldMod.AGP_144) return GP_144.gainDbi();
		if (block == SkyfieldMod.AGP_185) return GP_185.gainDbi();
		return DEFAULT_GAIN_DBI;
	}

	/** Directional gain toward (dx,dy,dz) from the antenna feed point. */
	public double gainDbiToward(double dx, double dy, double dz, long frequencyHz) {
		var block = this.getBlockState().getBlock();
		if (block == SkyfieldMod.AGP_144) return GP_144.gainDbiToward(dx, dy, dz);
		if (block == SkyfieldMod.AGP_185) return GP_185.gainDbiToward(dx, dy, dz);
		if (block == SkyfieldMod.A_Y_U4V7_15 || block == SkyfieldMod.A_Y_U5V3_15 || block == SkyfieldMod.A_Y_U7V4_15) {
			Direction facing = this.getBlockState().getValue(YagiAntennaBlock.FACING);
			double fx = facing.getStepX(), fz = facing.getStepZ();
			YagiGeometry yagi = block == SkyfieldMod.A_Y_U4V7_15 ? YAGI_U4V7_15
				: block == SkyfieldMod.A_Y_U5V3_15 ? YAGI_U5V3_15 : YAGI_U7V4_15;
			return yagi.gainDbiToward(frequencyHz, dx, dy, dz, fx, fz);
		}
		return HalfWaveDipole.gainDbi(dx, dy, dz);
	}

	public double electricalElementLengthMeters() {
		var block = this.getBlockState().getBlock();
		if (block == SkyfieldMod.AGP_144) return GP_144.elementLengthMeters();
		if (block == SkyfieldMod.AGP_185) return GP_185.elementLengthMeters();
		return ELECTRICAL_ELEMENT_LENGTH_M;
	}
}
