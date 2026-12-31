package skyfield.fabric;

import com.mojang.serialization.MapCodec;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** BC-7030 CW beacon keyer exciter: power in, control link to a transceiver; RF leaves via that radio's antenna. */
public final class CwBeaconBlock extends BaseEntityBlock {
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	private static final VoxelShape SHAPE = Block.box(4, 0, 4, 12, 11, 12);
	private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(SHAPE);

	public CwBeaconBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
	}
	@Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(CwBeaconBlock::new); }
	@Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new CwBeaconBlockEntity(pos, state); }
	@Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() ? null : createTickerHelper(type, SkyfieldMod.CW_BEACON_ENTITY, CwBeaconBlockEntity::tick);
	}
	@Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
	@Override protected VoxelShape getShape(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPES.get(state.getValue(FACING)); }
	@Override protected VoxelShape getCollisionShape(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPES.get(state.getValue(FACING)); }

	@Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }
	@Override public BlockState getStateForPlacement(BlockPlaceContext context) {
		return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	static void rotateFacing(Level level, BlockPos pos, BlockState state) {
		if (!level.isClientSide()) level.setBlock(pos, state.setValue(FACING, state.getValue(FACING).getClockWise()), 3);
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
			Player player, InteractionHand hand, BlockHitResult hit) {
		if (stack.getItem() instanceof PowerWireItem) return PowerWireItem.useOnBlock(player, level, pos, stack);
		if (stack.getItem() instanceof ControlCableItem) return ControlCableItem.useOnBlock(player, level, pos, stack);
		if (stack.getItem() instanceof CableToolItem tool) return tool.tryCut(player, level);
		return this.useWithoutItem(state, level, pos, player, hit);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!level.isClientSide() && level.getBlockEntity(pos) instanceof CwBeaconBlockEntity beacon) {
			if (player.isShiftKeyDown()) {
				rotateFacing(level, pos, state);
				player.sendOverlayMessage(Component.literal("信标朝向：" + At100Block.directionName(state.getValue(FACING).getClockWise())));
			} else if (player instanceof ServerPlayer sp) {
				BeaconPanelService.open(sp, beacon);
			}
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (!level.isClientSide() && level.getBlockEntity(pos) instanceof CwBeaconBlockEntity beacon) {
			beacon.unlinkTransceiver(level, true);
		}
		return super.playerWillDestroy(level, pos, state, player);
	}
}
