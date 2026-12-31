package skyfield.fabric;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.BlockHitResult;

public final class RepeaterControllerBlock extends BaseEntityBlock {
	private static final VoxelShape SHAPE = Shapes.or(
		net.minecraft.world.level.block.Block.box(0,0,0,2,16,2),
		net.minecraft.world.level.block.Block.box(14,0,0,16,16,2),
		net.minecraft.world.level.block.Block.box(14,0,14,16,16,16),
		net.minecraft.world.level.block.Block.box(0,0,14,2,16,16),
		net.minecraft.world.level.block.Block.box(2,1,0,14,3,16),
		net.minecraft.world.level.block.Block.box(2,7,0,14,9,16),
		net.minecraft.world.level.block.Block.box(3,9,2,13,16,13),
		net.minecraft.world.level.block.Block.box(3,3,2,13,7,13)
	);
	public RepeaterControllerBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return simpleCodec(RepeaterControllerBlock::new);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new RepeaterControllerBlockEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() ? null
			: createTickerHelper(type, SkyfieldMod.REPEATER_CONTROLLER_ENTITY, RepeaterControllerBlockEntity::tick);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
			Player player, InteractionHand hand, BlockHitResult hit) {
		if (stack.getItem() instanceof CableToolItem tool) return tool.tryCut(player, level);
		if (stack.getItem() instanceof AudioCableItem) return AudioCableItem.useOnBlock(player, level, pos, stack);
		if (stack.getItem() instanceof PowerWireItem) return PowerWireItem.useOnBlock(player, level, pos, stack);
		if (stack.getItem() instanceof ControlCableItem) return ControlCableItem.useOnBlock(player, level, pos, stack);
		return super.useItemOn(stack, state, level, pos, player, hand, hit);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (player instanceof ServerPlayer serverPlayer && level.getBlockEntity(pos) instanceof RepeaterControllerBlockEntity rc) {
			RepeaterPanelService.sendState(serverPlayer, rc, "open");
		}
		return InteractionResult.SUCCESS;
	}
}
