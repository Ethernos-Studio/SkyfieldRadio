package skyfield.fabric;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Minimal VHF whip antenna endpoint for a coax feedline link. */
public final class AntennaBlock extends BaseEntityBlock {
	private static final VoxelShape SHAPE = Shapes.or(
		Block.box(6.5, 0.0, 6.5, 9.5, 0.8, 9.5),
		Block.box(7.5, 0.5, 7.5, 8.5, 1.3, 8.5),
		Block.box(7.7, 1.3, 7.7, 8.3, 9.0792, 8.3)
	);
	private static final VoxelShape GP_144_SHAPE = Shapes.or(
		Block.box(6.5, 0.0, 6.5, 9.5, 2.1, 9.5),
		Block.box(7.7, 2.1, 7.7, 8.3, 28.3432, 8.3)
	);
	private static final VoxelShape GP_185_SHAPE = Shapes.or(
		Block.box(6.5, 0.0, 6.5, 9.5, 2.1, 9.5),
		Block.box(7.7, 2.0, 7.7, 8.3, 32.0, 8.3)
	);

	public AntennaBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return simpleCodec(AntennaBlock::new);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new AntennaBlockEntity(pos, state);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		if (state.is(SkyfieldMod.AGP_144)) return RenderShape.INVISIBLE;
		return RenderShape.MODEL;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (state.is(SkyfieldMod.AGP_144)) {
			if (!level.isClientSide() && player instanceof net.minecraft.server.level.ServerPlayer sp
				&& level.getBlockEntity(pos) instanceof AntennaBlockEntity be) {
				GpPanelService.open(sp, be);
			}
			return InteractionResult.SUCCESS;
		}
		return super.useWithoutItem(state, level, pos, player, hit);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		if (state.is(SkyfieldMod.AGP_144)) return GP_144_SHAPE;
		if (state.is(SkyfieldMod.AGP_185)) return GP_185_SHAPE;
		return SHAPE;
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		if (state.is(SkyfieldMod.AGP_144)) return GP_144_SHAPE;
		if (state.is(SkyfieldMod.AGP_185)) return GP_185_SHAPE;
		return SHAPE;
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, net.minecraft.world.level.Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (stack.getItem() instanceof CableToolItem tool) {
			return tool.tryCut(player, level);
		}
		if (stack.getItem() instanceof CoaxWireItem) {
			return CoaxWireItem.useOnBlock(player, level, pos, stack);
		}
		if (state.is(SkyfieldMod.AGP_144) && !player.isShiftKeyDown()) {
			return useWithoutItem(state, level, pos, player, hit);
		}
		return super.useItemOn(stack, state, level, pos, player, hand, hit);
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (!level.isClientSide()) refundCoax(level, pos, true);
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	public void wasExploded(ServerLevel level, BlockPos pos, net.minecraft.world.level.Explosion explosion) {
		refundCoax(level, pos, true);
		super.wasExploded(level, pos, explosion);
	}

	static void refundCoax(Level level, BlockPos antennaPos, boolean dropItems) {
		for (BlockPos radioPos : CoaxLinkIndex.radios(level)) {
			if (!level.hasChunkAt(radioPos)) continue;
			if (!(level.getBlockEntity(radioPos) instanceof TransceiverBlockEntity radio)
				|| !antennaPos.equals(radio.antennaPos)) continue;
			int meters = radio.coaxMeters;
			radio.antennaPos = null;
			radio.coaxMeters = 0;
			radio.coaxLabel = "";
			radio.sync();
			if (dropItems && meters > 0) Block.popResource(level, antennaPos, new ItemStack(SkyfieldMod.coaxWire(meters)));
		}
	}
}
