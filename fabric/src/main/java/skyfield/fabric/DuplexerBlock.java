package skyfield.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import com.mojang.serialization.MapCodec;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.BlockHitResult;

/** DL-1 passive duplexer with a low-profile enclosure matching its block model. */
public final class DuplexerBlock extends BaseEntityBlock {
	private static final VoxelShape SHAPE = BaseEntityBlock.box(3.0, 0.0, 2.0, 13.0, 4.0, 13.0);

	public DuplexerBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return simpleCodec(DuplexerBlock::new);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new DuplexerBlockEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() ? null
			: createTickerHelper(type, SkyfieldMod.DUPLEXER_ENTITY, DuplexerBlockEntity::tick);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
			Player player, InteractionHand hand, BlockHitResult hit) {
		if (stack.getItem() instanceof CoaxWireItem) return CoaxWireItem.useOnBlock(player, level, pos, stack);
		return super.useItemOn(stack, state, level, pos, player, hand, hit);
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (!level.isClientSide() && level.getBlockEntity(pos) instanceof DuplexerBlockEntity dl) {
			// Disconnect radios that used this DL-1 and drop their side of the coax.
			for (BlockPos radioPos : CoaxLinkIndex.radios(level)) {
				if (!level.hasChunkAt(radioPos) || !(level.getBlockEntity(radioPos) instanceof TransceiverBlockEntity radio)) continue;
				boolean used = pos.equals(radio.antennaPos) || pos.equals(radio.rxAntennaPos);
				if (!used) continue;
				int dropMeters = pos.equals(radio.antennaPos) ? radio.coaxMeters : radio.rxCoaxMeters;
				if (pos.equals(radio.antennaPos)) { radio.antennaPos = null; radio.coaxMeters = 0; radio.coaxLabel = ""; }
				if (pos.equals(radio.rxAntennaPos)) { radio.rxAntennaPos = null; radio.rxCoaxMeters = 0; radio.rxCoaxLabel = ""; }
				radio.sync();
				if (dropMeters > 0) BaseEntityBlock.popResource(level, pos, new ItemStack(SkyfieldMod.coaxWire(dropMeters)));
			}
			if (dl.coaxMeters > 0) BaseEntityBlock.popResource(level, pos, new ItemStack(SkyfieldMod.coaxWire(dl.coaxMeters)));
		}
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}
}
