package skyfield.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Concrete/steel ground anchor for lattice tower sections. When a tower is
 * placed above, it switches to a connected model carrying a matching short
 * lattice stub (same leg positions as TowerSectionBlock); otherwise it shows
 * the standalone low socket so it reads as a finished base.
 */
public final class TowerAnchorBlock extends Block {
	public static final BooleanProperty CONNECTED = BooleanProperty.create("connected");
	private static final VoxelShape STANDALONE = Block.box(3, 0, 3, 13, 13, 13);
	private static final VoxelShape CONNECTED_SHAPE = Block.box(3, 0, 3, 13, 16, 13);

	public TowerAnchorBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(CONNECTED, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(CONNECTED);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return this.defaultBlockState().setValue(CONNECTED,
			context.getLevel().getBlockState(context.getClickedPos().above()).is(SkyfieldMod.TOWER_SECTION));
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
			BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighborState, RandomSource random) {
		if (direction == Direction.UP) {
			boolean connected = neighborState.is(SkyfieldMod.TOWER_SECTION);
			if (state.getValue(CONNECTED) != connected) return state.setValue(CONNECTED, connected);
		}
		return super.updateShape(state, level, ticks, pos, direction, neighborPos, neighborState, random);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(CONNECTED) ? CONNECTED_SHAPE : STANDALONE;
	}
	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return getShape(state, level, pos, context);
	}
}
