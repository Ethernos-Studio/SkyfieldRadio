package skyfield.fabric;

import com.mojang.serialization.MapCodec;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import team.reborn.energy.api.base.SimpleEnergyItem;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.BlockHitResult;

public final class TransceiverBlock extends BaseEntityBlock {
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	// Matches the desktop transceiver chassis: x 1..15, y 0..9, z 1.5..14.5
	// (the raised handle/antenna are visual only and do not block the player).
	private static final VoxelShape SHAPE = Block.box(1.0, 0.0, 1.5, 15.0, 9.0, 14.5);
	private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(SHAPE);

	public TransceiverBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return simpleCodec(TransceiverBlock::new);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new TransceiverBlockEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() ? null : createTickerHelper(type, SkyfieldMod.TRANSCEIVER_ENTITY, TransceiverBlockEntity::tick);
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
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (state.getBlock() == SkyfieldMod.F145MO && stack.getItem() instanceof SimpleEnergyItem) {
			if (!level.isClientSide() && level.getBlockEntity(pos) instanceof TransceiverBlockEntity station
				&& station.battery.isEmpty()) {
				station.battery = stack.copyWithCount(1);
				if (!player.isCreative()) {
					stack.shrink(1);
				}
				station.sync();
			}
			return InteractionResult.SUCCESS;
		}
		if (stack.getItem() instanceof CableToolItem tool) {
			return tool.tryCut(player, level);
		}
		if (stack.getItem() instanceof CoaxWireItem) {
			return CoaxWireItem.useOnBlock(player, level, pos, stack);
		}
		if (stack.getItem() instanceof AudioCableItem) {
			return AudioCableItem.useOnBlock(player, level, pos, stack);
		}
		if (stack.getItem() instanceof PowerWireItem) {
			return PowerWireItem.useOnBlock(player, level, pos, stack);
		}
		return super.useItemOn(stack, state, level, pos, player, hand, hit);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (state.getBlock() == SkyfieldMod.F145MO && player.isShiftKeyDown()
			&& level.getBlockEntity(pos) instanceof TransceiverBlockEntity station && !station.battery.isEmpty()) {
			if (!level.isClientSide()) {
				ItemStack removed = station.battery;
				station.battery = ItemStack.EMPTY;
				station.sync();
				if (!player.addItem(removed)) {
					net.minecraft.world.level.block.Block.popResource(level, pos, removed);
				}
			}
			return InteractionResult.SUCCESS;
		}
		if (player instanceof ServerPlayer serverPlayer && level.getBlockEntity(pos) instanceof TransceiverBlockEntity station) {
			PanelService.sendState(serverPlayer, station, "open");
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (!level.isClientSide() && level.getBlockEntity(pos) instanceof TransceiverBlockEntity station
			&& !station.battery.isEmpty()) {
			Block.popResource(level, pos, station.battery);
			station.battery = ItemStack.EMPTY;
		}
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	public void wasExploded(net.minecraft.server.level.ServerLevel level, BlockPos pos, net.minecraft.world.level.Explosion explosion) {
		if (level.getBlockEntity(pos) instanceof TransceiverBlockEntity station && !station.battery.isEmpty()) {
			Block.popResource(level, pos, station.battery);
			station.battery = ItemStack.EMPTY;
		}
		super.wasExploded(level, pos, explosion);
	}
}
