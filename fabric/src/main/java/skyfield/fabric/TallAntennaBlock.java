package skyfield.fabric;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Two-block antenna (door-style halves). Coax always uses the lower half. */
public final class TallAntennaBlock extends BaseEntityBlock {
	public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
	private static final VoxelShape LOWER_SHAPE = Shapes.or(
		Block.box(6.5, 0.0, 6.5, 9.5, 2.1, 9.5),
		Block.box(7.7, 2.0, 7.7, 8.3, 32.0, 8.3)
	);
	private static final VoxelShape UPPER_SHAPE = Block.box(7.7, 0.0, 7.7, 8.3, 21.4564, 8.3);

	public TallAntennaBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(HALF, DoubleBlockHalf.LOWER));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(HALF);
	}

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return simpleCodec(TallAntennaBlock::new);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new AntennaBlockEntity(pos, state);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockPos pos = context.getClickedPos();
		Level level = context.getLevel();
		return level.isInWorldBounds(pos.above(2)) && level.getBlockState(pos.above()).canBeReplaced(context)
			&& level.getBlockState(pos.above(2)).canBeReplaced(context)
			? this.defaultBlockState() : null;
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.LivingEntity placer, ItemStack stack) {
		if (!level.isClientSide()) {
			level.setBlock(pos.above(2), state.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
		}
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess scheduledTickAccess,
			BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighborState, RandomSource random) {
		DoubleBlockHalf half = state.getValue(HALF);
		if (half == DoubleBlockHalf.LOWER && direction == Direction.UP) {
			BlockState top = level.getBlockState(pos.above(2));
			if (top.getBlock() != this || top.getValue(HALF) != DoubleBlockHalf.UPPER)
				return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
		}
		if (half == DoubleBlockHalf.UPPER && direction == Direction.DOWN) {
			BlockState bottom = level.getBlockState(pos.below(2));
			if (bottom.getBlock() != this || bottom.getValue(HALF) != DoubleBlockHalf.LOWER)
				return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
		}
		return super.updateShape(state, level, scheduledTickAccess, pos, direction, neighborPos, neighborState, random);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(HALF) == DoubleBlockHalf.LOWER ? LOWER_SHAPE : UPPER_SHAPE;
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(HALF) == DoubleBlockHalf.LOWER ? LOWER_SHAPE : UPPER_SHAPE;
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hit) {
		BlockPos canonical = state.getValue(HALF) == DoubleBlockHalf.LOWER ? pos : pos.below(2);
		if (stack.getItem() instanceof CableToolItem tool) return tool.tryCut(player, level);
		if (stack.getItem() instanceof CoaxWireItem) return CoaxWireItem.useOnBlock(player, level, canonical, stack);
		return super.useItemOn(stack, state, level, pos, player, hand, hit);
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (!level.isClientSide()) destroyPair(level, pos, state, !player.isCreative());
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	public void wasExploded(ServerLevel level, BlockPos pos, net.minecraft.world.level.Explosion explosion) {
		destroyPair(level, pos, level.getBlockState(pos), true);
		super.wasExploded(level, pos, explosion);
	}

	private void destroyPair(Level level, BlockPos pos, BlockState state, boolean dropItems) {
		BlockPos other = state.getValue(HALF) == DoubleBlockHalf.LOWER ? pos.above(2) : pos.below(2);
		BlockPos bottom = state.getValue(HALF) == DoubleBlockHalf.LOWER ? pos : pos.below(2);
		if (level.getBlockState(other).is(this)) level.setBlock(other, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		// Coax is an attached asset, not the block's own creative-tab item:
		// return it even when the block itself is broken in creative.
		AntennaBlock.refundCoax(level, bottom, true);
		if (dropItems) Block.popResource(level, bottom, new ItemStack(SkyfieldMod.AGP_185_ITEM));
	}
}
