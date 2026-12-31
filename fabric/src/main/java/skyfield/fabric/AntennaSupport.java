package skyfield.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Estimates the local ground height under a mounted/static antenna. */
final class AntennaSupport {
	private AntennaSupport() {
	}

	/**
	 * Scans down from the supporting block through air, tower sections and the
	 * tower anchor to the first solid ground block. Returns the Y of the ground
	 * surface (the block-top of the first non-support block).
	 */
	static int groundTopY(Level level, BlockPos block) {
		int x = block.getX();
		int z = block.getZ();
		int minY = level.getMinY();
		int y = block.getY() - 1;
		while (y > minY) {
			BlockState state = level.getBlockState(new BlockPos(x, y, z));
			if (state.isAir() || state.is(SkyfieldMod.TOWER_SECTION) || state.is(SkyfieldMod.TOWER_ANCHOR)) {
				y--;
				continue;
			}
			break;
		}
		return y + 1;
	}

	static double heightAboveGround(Level level, BlockPos supportBlock, double feedY) {
		return Math.max(0.1, feedY - groundTopY(level, supportBlock));
	}
}
