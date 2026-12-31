package skyfield.fabric;

import dev.groundwave.antenna.GroundPlaneGeometry;
import dev.groundwave.antenna.WhipGeometry;
import dev.groundwave.antenna.YagiGeometry;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public final class AntennaBlockEntity extends BlockEntity implements AntennaEndpoint {
	/** Nominal radiating-element length of A-I-0487 (48.7 cm); only this antenna uses this value. */
	public static final double ELECTRICAL_ELEMENT_LENGTH_M = 0.487;
	/** A-I-0487 48.7 cm mobile whip, NEC-2 model over average ground. */
	public static final WhipGeometry GEOMETRY = WhipGeometry.A_I_0487;
	// A-GP-144: quarter-wave ground plane, 4 drooping radials (NEC-2).
	public static final GroundPlaneGeometry GP_144 = GroundPlaneGeometry.AGP_144;
	// A-GP-185: 5/8-wave ground plane, 5 drooping radials, Q100 base coil (NEC-2).
	public static final GroundPlaneGeometry GP_185 = GroundPlaneGeometry.AGP_185;
	public static final YagiGeometry YAGI_U4V7_15 = YagiGeometry.aYU4V7_15();
	public static final YagiGeometry YAGI_U5V3_15 = YagiGeometry.aYU5V3_15();
	public static final YagiGeometry YAGI_U7V4_15 = YagiGeometry.aYU7V4_15();
	public static final double DEFAULT_SWR = GEOMETRY.swr50(145_500_000.0);
	public static final double DEFAULT_GAIN_DBI = GEOMETRY.gainDbi();

	public AntennaBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.ANTENNA_ENTITY, pos, state);
	}

	public static double swrAt(long frequencyHz) {
		return GEOMETRY.swr50(frequencyHz);
	}

	/** Handheld A-B-0487 rubber-duck model (radio-body counterpoise + base coil). */
	public static double handheldSwrAt(long frequencyHz) {
		return WhipGeometry.A_B_0487.swr50(frequencyHz);
	}

	public static double handheldGainDbiToward(double dx, double dy, double dz) {
		return WhipGeometry.A_B_0487.gainDbiToward(dx, dy, dz);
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
			double height = 1.953;
			if (this.level != null) height = AntennaSupport.heightAboveGround(this.level, worldPosition, feedPoint().y);
			return yagi.gainDbiToward(frequencyHz, dx, dy, dz, fx, fz, height);
		}
		return GEOMETRY.gainDbiToward(dx, dy, dz);
	}

	public double electricalElementLengthMeters() {
		var block = this.getBlockState().getBlock();
		if (block == SkyfieldMod.AGP_144) return GP_144.elementLengthMeters();
		if (block == SkyfieldMod.AGP_185) return GP_185.elementLengthMeters();
		return ELECTRICAL_ELEMENT_LENGTH_M;
	}

	@Override
	public Vec3 feedPoint() {
		var block = this.getBlockState().getBlock();
		double height;
		if (block == SkyfieldMod.AGP_144) height = 1.25625;
		else if (block == SkyfieldMod.AGP_185) height = 2.0375;
		else if (block == SkyfieldMod.A_Y_U4V7_15 || block == SkyfieldMod.A_Y_U5V3_15
				|| block == SkyfieldMod.A_Y_U7V4_15) height = 1.953;
		else height = GEOMETRY.feedHeightMeters();
		return new Vec3(worldPosition.getX() + 0.5, worldPosition.getY() + height, worldPosition.getZ() + 0.5);
	}

	@Override
	public dev.groundwave.antenna.Polarization polarizationAt(long frequencyHz) {
		var block = this.getBlockState().getBlock();
		if (block == SkyfieldMod.A_Y_U4V7_15 || block == SkyfieldMod.A_Y_U5V3_15 || block == SkyfieldMod.A_Y_U7V4_15) {
			return frequencyHz >= 430_000_000L
				? dev.groundwave.antenna.Polarization.VERTICAL
				: dev.groundwave.antenna.Polarization.HORIZONTAL;
		}
		return dev.groundwave.antenna.Polarization.VERTICAL;
	}
}
