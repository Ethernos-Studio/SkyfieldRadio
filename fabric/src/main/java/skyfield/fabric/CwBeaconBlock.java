package skyfield.fabric;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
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

/** Self-contained 7.030 MHz CW propagation beacon. Right-click toggles its keyer. */
public final class CwBeaconBlock extends BaseEntityBlock {
	private static final VoxelShape SHAPE = Block.box(4, 0, 4, 12, 11, 12);
	public CwBeaconBlock(Properties properties) { super(properties); }
	@Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(CwBeaconBlock::new); }
	@Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new CwBeaconBlockEntity(pos, state); }
	@Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() ? null : createTickerHelper(type, SkyfieldMod.CW_BEACON_ENTITY, CwBeaconBlockEntity::tick);
	}
	@Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
	@Override protected VoxelShape getShape(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
	@Override protected VoxelShape getCollisionShape(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!level.isClientSide() && level.getBlockEntity(pos) instanceof CwBeaconBlockEntity beacon) {
			beacon.enabled = !beacon.enabled;
			beacon.setChanged();
			level.sendBlockUpdated(pos, state, state, 2);
			if (player instanceof ServerPlayer sp) sp.sendOverlayMessage(Component.literal(
				"Skyfield CW 信标 7.030 MHz：" + (beacon.enabled ? "开始发送 CQ CQ DE SKYFIELD BEACON" : "停止发送")));
		}
		return InteractionResult.SUCCESS;
	}
}
