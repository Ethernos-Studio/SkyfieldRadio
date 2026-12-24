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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Fixed dual-band Yagi. FACING is the main-lobe direction.
 * The visible model is a two-cell-tall structure: the lower block renders the
 * full authored model and the upper block is an interaction/hitbox part with
 * an empty model. Both cells are real blocks so the top boom/elements can be
 * aimed and broken in vanilla raycasts.
 */
public final class YagiAntennaBlock extends BaseEntityBlock {
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	public enum Part implements StringRepresentable {
		LOWER, UPPER;
		@Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
	}
	public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
	private static final VoxelShape LOWER_SHAPE = Shapes.or(
		Block.box(6.5, 0.0, 6.5, 9.5, 0.8, 9.5),
		Block.box(7.5, 0.8, 7.5, 8.5, 16.0, 8.5)
	);
	private static final VoxelShape UPPER_SHAPE = Shapes.or(
		Block.box(7.5, 0.0, 7.5, 8.5, 16.0, 8.5),
		Block.box(0.0, 14.8, -4.0, 16.0, 15.7, 20.0)
	);

	public YagiAntennaBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, Part.LOWER));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, PART);
	}

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return simpleCodec(YagiAntennaBlock::new);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new AntennaBlockEntity(pos, state);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return state.getValue(PART) == Part.UPPER ? RenderShape.INVISIBLE : RenderShape.MODEL;
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockPos pos = context.getClickedPos();
		Level level = context.getLevel();
		if (!level.isInWorldBounds(pos.above()) || !level.getBlockState(pos.above()).canBeReplaced(context)) return null;
		return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection()).setValue(PART, Part.LOWER);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.LivingEntity placer, ItemStack stack) {
		if (!level.isClientSide()) {
			level.setBlock(pos.above(), state.setValue(PART, Part.UPPER), Block.UPDATE_ALL);
		}
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess scheduledTickAccess,
			BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighborState, RandomSource random) {
		Part part = state.getValue(PART);
		if (part == Part.LOWER && direction == Direction.UP) {
			BlockState upper = level.getBlockState(pos.above());
			if (upper.getBlock() != this || upper.getValue(PART) != Part.UPPER) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
		} else if (part == Part.UPPER && direction == Direction.DOWN) {
			BlockState lower = level.getBlockState(pos.below());
			if (lower.getBlock() != this || lower.getValue(PART) != Part.LOWER) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
		}
		return super.updateShape(state, level, scheduledTickAccess, pos, direction, neighborPos, neighborState, random);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(PART) == Part.LOWER ? LOWER_SHAPE : UPPER_SHAPE;
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return getShape(state, level, pos, context);
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hit) {
		BlockPos canonical = state.getValue(PART) == Part.LOWER ? pos : pos.below();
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

	private void destroyPair(Level level, BlockPos pos, BlockState state, boolean dropBlockItem) {
		Part part = state.getValue(PART);
		BlockPos bottom = part == Part.LOWER ? pos : pos.below();
		BlockPos top = bottom.above();
		if (level.getBlockState(bottom).is(this)) level.setBlock(bottom, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		if (level.getBlockState(top).is(this)) level.setBlock(top, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		AntennaBlock.refundCoax(level, bottom, true);
		if (dropBlockItem) {
			ItemStack drop = switch (state.getBlock() == SkyfieldMod.A_Y_U5V3_15 ? 1
				: state.getBlock() == SkyfieldMod.A_Y_U7V4_15 ? 2 : 0) {
				case 1 -> new ItemStack(SkyfieldMod.A_Y_U5V3_15_ITEM);
				case 2 -> new ItemStack(SkyfieldMod.A_Y_U7V4_15_ITEM);
				default -> new ItemStack(SkyfieldMod.A_Y_U4V7_15_ITEM);
			};
			Block.popResource(level, bottom, drop);
		}
	}
}
