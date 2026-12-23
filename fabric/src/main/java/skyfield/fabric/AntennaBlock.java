package skyfield.fabric;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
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
		Block.box(0.0, 1.75, 7.8, 16.2, 1.95, 8.2),
		Block.box(7.8, 1.75, 0.0, 8.2, 1.95, 16.2),
		Block.box(7.7, 2.1, 7.7, 8.3, 10.3432, 8.3)
	);
	private static final VoxelShape GP_185_SHAPE = Shapes.or(
		Block.box(6.5, 0.0, 6.5, 9.5, 2.1, 9.5),
		Block.box(0.0, 1.75, 7.8, 16.2, 1.95, 8.2),
		Block.box(7.8, 1.75, 0.0, 8.2, 1.95, 16.2),
		Block.box(7.7, 2.1, 7.7, 8.3, 22.7064, 8.3)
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
		return RenderShape.MODEL;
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
		return super.useItemOn(stack, state, level, pos, player, hand, hit);
	}
}
