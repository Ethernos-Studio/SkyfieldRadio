package skyfield.fabric;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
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
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Tall multi-cell antenna. Every occupied cell has a real part block so the
 * vanilla block raycast can target it: lower and middle carry the two-cell
 * support/mast model, upper carries the radials/whip, and top is an interaction
 * cell for the small portion of the whip above the third block.
 * The bottom cell is always the coaxial endpoint; breaking any part removes the
 * whole antenna and drops the item once (survival only).
 */
public final class TallAntennaBlock extends BaseEntityBlock {
	public enum Part implements StringRepresentable {
		LOWER, MIDDLE, UPPER, TOP;
		@Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
	}
	public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
	private static final VoxelShape LOWER_SHAPE = Shapes.or(
		Block.box(6.5, 0.0, 6.5, 9.5, 2.1, 9.5),
		Block.box(7.7, 2.0, 7.7, 8.3, 16.0, 8.3)
	);
	private static final VoxelShape MIDDLE_SHAPE = Block.box(7.7, 0.0, 7.7, 8.3, 16.0, 8.3);
	private static final VoxelShape UPPER_SHAPE = Block.box(7.7, 0.0, 7.7, 8.3, 21.4564, 8.3);
	private static final VoxelShape TOP_SHAPE = Block.box(7.7, 0.0, 7.7, 8.3, 5.4564, 8.3);

	public TallAntennaBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(PART, Part.LOWER));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(PART);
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
		return RenderShape.INVISIBLE;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		BlockPos canonical = pos.below(state.getValue(PART).ordinal());
		if (!level.isClientSide() && player instanceof net.minecraft.server.level.ServerPlayer sp
			&& level.getBlockEntity(canonical) instanceof AntennaBlockEntity be) {
			GpPanelService.open(sp, be);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockPos pos = context.getClickedPos();
		Level level = context.getLevel();
		if (!level.isInWorldBounds(pos.above(3))) return null;
		for (int i = 1; i <= 3; i++) {
			if (!level.getBlockState(pos.above(i)).canBeReplaced(context)) return null;
		}
		return this.defaultBlockState().setValue(PART, Part.LOWER);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.LivingEntity placer, ItemStack stack) {
		if (!level.isClientSide()) {
			level.setBlock(pos.above(1), state.setValue(PART, Part.MIDDLE), Block.UPDATE_ALL);
			level.setBlock(pos.above(2), state.setValue(PART, Part.UPPER), Block.UPDATE_ALL);
			level.setBlock(pos.above(3), state.setValue(PART, Part.TOP), Block.UPDATE_ALL);
		}
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess scheduledTickAccess,
			BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighborState, RandomSource random) {
		Part part = state.getValue(PART);
		if (part == Part.LOWER && direction == Direction.UP) {
			BlockState next = level.getBlockState(pos.above());
			if (next.getBlock() != this || next.getValue(PART) != Part.MIDDLE) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
		} else if (part == Part.MIDDLE && (direction == Direction.UP || direction == Direction.DOWN)) {
			BlockState up = level.getBlockState(pos.above());
			BlockState down = level.getBlockState(pos.below());
			if (up.getBlock() != this || up.getValue(PART) != Part.UPPER
				|| down.getBlock() != this || down.getValue(PART) != Part.LOWER)
				return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
		} else if (part == Part.UPPER && (direction == Direction.UP || direction == Direction.DOWN)) {
			BlockState up = level.getBlockState(pos.above());
			BlockState down = level.getBlockState(pos.below());
			if (up.getBlock() != this || up.getValue(PART) != Part.TOP
				|| down.getBlock() != this || down.getValue(PART) != Part.MIDDLE)
				return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
		} else if (part == Part.TOP && direction == Direction.DOWN) {
			BlockState down = level.getBlockState(pos.below());
			if (down.getBlock() != this || down.getValue(PART) != Part.UPPER) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
		}
		return super.updateShape(state, level, scheduledTickAccess, pos, direction, neighborPos, neighborState, random);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return switch (state.getValue(PART)) {
			case LOWER -> LOWER_SHAPE;
			case MIDDLE -> MIDDLE_SHAPE;
			case UPPER -> UPPER_SHAPE;
			case TOP -> TOP_SHAPE;
		};
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return getShape(state, level, pos, context);
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hit) {
		BlockPos canonical = pos.below(state.getValue(PART).ordinal());
		if (stack.getItem() instanceof CableToolItem tool) return tool.tryCut(player, level);
		if (stack.getItem() instanceof CoaxWireItem) return CoaxWireItem.useOnBlock(player, level, canonical, stack);
		if (!player.isShiftKeyDown()) return useWithoutItem(state, level, canonical, player, hit);
		return super.useItemOn(stack, state, level, pos, player, hand, hit);
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (!level.isClientSide()) destroyPart(level, pos, state, !player.isCreative());
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	public void wasExploded(ServerLevel level, BlockPos pos, net.minecraft.world.level.Explosion explosion) {
		destroyPart(level, pos, level.getBlockState(pos), true);
		super.wasExploded(level, pos, explosion);
	}

	private void destroyPart(Level level, BlockPos pos, BlockState state, boolean dropBlockItem) {
		BlockPos bottom = pos.below(state.getValue(PART).ordinal());
		for (int i = 0; i < Part.values().length; i++) {
			BlockPos partPos = bottom.above(i);
			if (level.getBlockState(partPos).is(this)) level.setBlock(partPos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		}
		// Coax is an attached asset, returned in both creative and survival.
		AntennaBlock.refundCoax(level, bottom, true);
		if (dropBlockItem) Block.popResource(level, bottom, new ItemStack(SkyfieldMod.AGP_185_ITEM));
	}
}
