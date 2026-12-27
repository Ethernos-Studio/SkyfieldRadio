package skyfield.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Concrete/steel ground anchor and socket for the 2 m / 5 m lattice tower sections. */
public final class TowerAnchorBlock extends Block {
	private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 5.5, 13);
	public TowerAnchorBlock(Properties properties) { super(properties); }
	@Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
	@Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
}
