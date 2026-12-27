package skyfield.fabric;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** AT-100 external automatic HF antenna tuner, coax ANT IN -> ANT OUT. */
public final class At100Block extends BaseEntityBlock {
	private static final VoxelShape SHAPE = Block.box(3.0, 0.0, 4.0, 13.0, 8.0, 12.5);

	public At100Block(Properties properties) { super(properties); }
	@Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(At100Block::new); }
	@Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new At100BlockEntity(pos, state); }
	@Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() ? null : createTickerHelper(type, SkyfieldMod.AT_100_ENTITY, At100BlockEntity::tick);
	}
	@Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
	@Override protected VoxelShape getShape(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
	@Override protected VoxelShape getCollisionShape(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!level.isClientSide() && player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof At100BlockEntity atu) {
			AtuPanelService.open(sp, atu);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
			Player player, InteractionHand hand, BlockHitResult hit) {
		if (stack.getItem() instanceof CoaxWireItem) return CoaxWireItem.useOnBlock(player, level, pos, stack);
		return this.useWithoutItem(state, level, pos, player, hit);
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (!level.isClientSide() && level.getBlockEntity(pos) instanceof At100BlockEntity atu) {
			for (BlockPos radioPos : CoaxLinkIndex.radios(level)) {
				if (!level.hasChunkAt(radioPos) || !(level.getBlockEntity(radioPos) instanceof TransceiverBlockEntity radio)) continue;
				boolean used = pos.equals(radio.antennaPos) || pos.equals(radio.rxAntennaPos);
				if (!used) continue;
				int drop = pos.equals(radio.antennaPos) ? radio.coaxMeters : radio.rxCoaxMeters;
				if (pos.equals(radio.antennaPos)) { radio.antennaPos = null; radio.coaxMeters = 0; radio.coaxLabel = ""; }
				if (pos.equals(radio.rxAntennaPos)) { radio.rxAntennaPos = null; radio.rxCoaxMeters = 0; radio.rxCoaxLabel = ""; }
				radio.sync();
				if (drop > 0) Block.popResource(level, pos, new ItemStack(SkyfieldMod.coaxWire(drop)));
			}
			if (atu.coaxMeters > 0) Block.popResource(level, pos, new ItemStack(SkyfieldMod.coaxWire(atu.coaxMeters)));
		}
		return super.playerWillDestroy(level, pos, state, player);
	}
}
