package skyfield.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class AntennaBlockEntity extends BlockEntity {
	public static final double DEFAULT_SWR = 1.15;
	public static final double DEFAULT_GAIN_DBI = 2.15;

	public AntennaBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.ANTENNA_ENTITY, pos, state);
	}
}
