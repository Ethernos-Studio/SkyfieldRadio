package skyfield.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Ground-deployed HF antenna endpoint (full-size GP, loaded vertical, end-fed wire). */
public final class GroundHfAntennaBlockEntity extends BlockEntity implements AntennaEndpoint {
	private AntennaKind kind = AntennaKind.HF_LV_070;

	public GroundHfAntennaBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.GROUND_HF_ANTENNA_ENTITY, pos, state);
		this.kind = SkyfieldMod.groundHfKind(state.getBlock());
	}

	public AntennaKind kind() { return kind; }

	@Override
	public double swrAtCurrentModel(long frequencyHz) { return kind.swrAt(frequencyHz); }

	@Override
	public double gainDbiToward(double dx, double dy, double dz, long frequencyHz) {
		return kind.gainDbiToward(frequencyHz, dx, dy, dz, 0.0f, 0.0f);
	}

	@Override
	public dev.groundwave.antenna.Polarization polarizationAt(long frequencyHz) {
		return kind.polarizationAt(frequencyHz);
	}

	@Override
	public Vec3 feedPoint() {
		return new Vec3(worldPosition.getX() + 0.5, worldPosition.getY() + kind.feedHeightMeters(),
			worldPosition.getZ() + 0.5);
	}
}
