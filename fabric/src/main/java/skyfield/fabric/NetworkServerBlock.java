package skyfield.fabric;

import com.mojang.serialization.MapCodec;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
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
import net.minecraft.world.phys.Vec3;

/** Rack-style network server with an internal USB SDR module bay and ANT coax connector. */
public final class NetworkServerBlock extends BaseEntityBlock {
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	private static final VoxelShape SHAPE = Block.box(1.0, 0.0, 1.5, 15.0, 10.0, 14.5);
	private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(SHAPE);

	public NetworkServerBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return simpleCodec(NetworkServerBlock::new);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new NetworkServerBlockEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() ? null
			: createTickerHelper(type, SkyfieldMod.NETWORK_SERVER_ENTITY, NetworkServerBlockEntity::tick);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPES.get(state.getValue(FACING));
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPES.get(state.getValue(FACING));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	static void rotateFacing(Level level, BlockPos pos, BlockState state) {
		if (!level.isClientSide()) {
			level.setBlock(pos, state.setValue(FACING, state.getValue(FACING).getClockWise()), 3);
		}
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
			Player player, InteractionHand hand, BlockHitResult hit) {
		if (stack.getItem() instanceof CoaxWireItem) {
			return CoaxWireItem.useOnBlock(player, level, pos, stack);
		}
		if (stack.getItem() instanceof CableToolItem tool) {
			return tool.tryCut(player, level);
		}
		if (!player.isShiftKeyDown() && stack.getItem() == SkyfieldMod.RTL2832U_SDR_ITEM
			&& level.getBlockEntity(pos) instanceof NetworkServerBlockEntity server) {
			if (!level.isClientSide()) {
				if (server.insertModuleStack(stack, !player.isCreative())) {
					player.sendOverlayMessage(net.minecraft.network.chat.Component.literal(
						"已插入 RTL2832U-R820T SDR模块" + (server.isAntennaConnected() ? "" : "（还需同轴接天线与电源线供电）")));
				}
				if (player instanceof ServerPlayer sp) {
					NetworkServerPanelService.sendState(sp, server, "open");
				}
			}
			return InteractionResult.SUCCESS;
		}
		return super.useItemOn(stack, state, level, pos, player, hand, hit);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (player.isShiftKeyDown()) {
			rotateFacing(level, pos, state);
			return InteractionResult.SUCCESS;
		}
		if (player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof NetworkServerBlockEntity server) {
			NetworkServerPanelService.sendState(sp, server, "open");
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (!level.isClientSide() && level.getBlockEntity(pos) instanceof NetworkServerBlockEntity server) {
			server.dropContentsOnBreak(level, pos, true);
		}
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	public void wasExploded(ServerLevel level, BlockPos pos, net.minecraft.world.level.Explosion explosion) {
		if (level.getBlockEntity(pos) instanceof NetworkServerBlockEntity server) {
			server.dropContentsOnBreak(level, pos, true);
		}
		super.wasExploded(level, pos, explosion);
	}
}
