package skyfield.fabric;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A tripod, adjustable mount, remote pan-tilt mount or small whip base. */
public final class AntennaMountBlock extends BaseEntityBlock {
	public static final net.minecraft.world.level.block.state.properties.IntegerProperty MODEL_INDEX =
		net.minecraft.world.level.block.state.properties.IntegerProperty.create("model_index", 0, 7);
	private static final VoxelShape SMALL_SHAPE = Shapes.or(
		net.minecraft.world.level.block.Block.box(5.0, 0.0, 5.0, 11.0, 1.7, 11.0),
		net.minecraft.world.level.block.Block.box(6.4, 1.7, 6.4, 9.6, 6.7, 9.6)
	);
	private static final VoxelShape FIXED_SHAPE = Shapes.or(
		net.minecraft.world.level.block.Block.box(4.0, 0.0, 4.0, 12.0, 1.75, 12.0),
		net.minecraft.world.level.block.Block.box(6.4, 1.75, 6.4, 9.6, 6.72, 9.6)
	);
	private static final VoxelShape TRIPOD_SHAPE = Shapes.or(
		net.minecraft.world.level.block.Block.box(4.0, 0.0, 4.0, 12.0, 2.0, 12.0),
		net.minecraft.world.level.block.Block.box(6.5, 2.0, 6.5, 9.5, 6.72, 9.5)
	);

	public AntennaMountBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(MODEL_INDEX, 0));
	}

	@Override
	protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<net.minecraft.world.level.block.Block, BlockState> builder) {
		builder.add(MODEL_INDEX);
	}

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return simpleCodec(AntennaMountBlock::new);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new AntennaMountBlockEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() ? null
			: createTickerHelper(type, SkyfieldMod.MOUNT_ENTITY, AntennaMountBlockEntity::tick);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		var kind = SkyfieldMod.mountKind(state.getBlock());
		return kind == dev.groundwave.mount.MountKind.SMALL_BASE ? SMALL_SHAPE
			: (kind == dev.groundwave.mount.MountKind.TRIPOD_127 || kind == dev.groundwave.mount.MountKind.TRIPOD_196) ? TRIPOD_SHAPE : FIXED_SHAPE;
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return getShape(state, level, pos, context);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer
			&& level.getBlockEntity(pos) instanceof AntennaMountBlockEntity mount) {
			MountPanelService.sendState(serverPlayer, mount, "open");
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected InteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state, Level level, BlockPos pos,
			Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
		if (stack.getItem() instanceof CoaxWireItem) return CoaxWireItem.useOnBlock(player, level, pos, stack);
		return super.useItemOn(stack, state, level, pos, player, hand, hit);
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (!level.isClientSide() && level.getBlockEntity(pos) instanceof AntennaMountBlockEntity mount) {
			ItemStack antenna = mount.antennaStack();
			if (!antenna.isEmpty()) net.minecraft.world.level.block.Block.popResource(level, pos, antenna);
		}
		if (!level.isClientSide()) AntennaBlock.refundCoax(level, pos, true);
		if (!level.isClientSide() && !player.isCreative()) {
			net.minecraft.world.item.Item mountItem = SkyfieldMod.mountItem(state.getBlock());
			if (mountItem != null) net.minecraft.world.level.block.Block.popResource(level, pos, new ItemStack(mountItem));
		}
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	public void wasExploded(net.minecraft.server.level.ServerLevel level, BlockPos pos, net.minecraft.world.level.Explosion explosion) {
		if (level.getBlockEntity(pos) instanceof AntennaMountBlockEntity mount) {
			ItemStack antenna = mount.antennaStack();
			if (!antenna.isEmpty()) net.minecraft.world.level.block.Block.popResource(level, pos, antenna);
		}
		AntennaBlock.refundCoax(level, pos, true);
		net.minecraft.world.item.Item mountItem = SkyfieldMod.mountItem(level.getBlockState(pos).getBlock());
		if (mountItem != null) net.minecraft.world.level.block.Block.popResource(level, pos, new ItemStack(mountItem));
		super.wasExploded(level, pos, explosion);
	}
}
