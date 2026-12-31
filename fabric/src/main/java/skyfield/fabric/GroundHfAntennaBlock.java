package skyfield.fabric;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.util.List;
import net.minecraft.world.level.storage.loot.LootParams;

/** Directly placeable HF ground antenna; rendered at physical scale by GroundHfAntennaRenderer. */
public final class GroundHfAntennaBlock extends BaseEntityBlock {
	private final AntennaKind kind;

	public GroundHfAntennaBlock(Properties properties, AntennaKind kind) {
		super(properties);
		this.kind = kind;
	}
	public AntennaKind kind() { return kind; }
	@Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(p -> new GroundHfAntennaBlock(p, kind)); }
	@Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new GroundHfAntennaBlockEntity(pos, state); }
	@Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
	private VoxelShape shape() {
		return switch (kind) {
			// A-GP-070 hybrid: static GP144-style base + full-size BER radiator.
			case HF_GP_070 -> Shapes.or(
				box(6.5, 0, 6.5, 9.5, 3.2, 9.5),
				box(7.7, 3.2, 7.7, 8.3, 199.7, 8.3));
			// IV: ground foot + 6.5m hub/mast (wire apex 6.50m; arms are not collided)
			case HF_IV_070 -> Shapes.or(
				box(1.6, 0, 1.6, 14.4, 6.4, 14.4),
				box(7.85, 6.4, 7.85, 8.15, 105.6, 8.15));
			// LV: 0.56m base + 2.5m loaded vertical column / top hat
			case HF_LV_070 -> Shapes.or(
				box(3.5, 0, 3.5, 12.5, 2.2, 12.5),
				box(4.35, 2.2, 4.35, 11.65, 40.0, 11.65));
			// EF: 6m support mast + unun + 20.2m wire at 6m + 2m counterpoise running north.
			case HF_EF_100 -> Shapes.or(
				box(5.7, 0, 5.7, 10.3, 1.0, 10.3),        // base plate
				box(7.4, 0, 7.4, 8.6, 89.6, 8.6),          // 5.6m mast
				box(5.1, 89.6, 6.6, 10.9, 97.0, 9.4),      // 49:1 unun near the top
				box(8.0, 95.6, 7.75, 331.2, 96.4, 8.25),   // 20.2m wire at y=6m
				box(7.75, 94.8, -24.0, 8.25, 95.2, 8.0)); // 2m counterpoise at y=6m to the north
			default -> box(5.5, 0, 5.5, 10.5, 2.0, 10.5);
		};
	}
	/** Pick-block / drops must return the custom antenna item, not Block.asItem(). */
	private ItemStack antennaStack() {
		return new ItemStack(switch (kind) {
			case HF_IV_070 -> SkyfieldMod.A_IV_070_ITEM;
			case HF_GP_070 -> SkyfieldMod.A_GP_070_ITEM;
			case HF_LV_070 -> SkyfieldMod.A_LV_070_ITEM;
			case HF_EF_100 -> SkyfieldMod.A_EF_100_ITEM;
			default -> SkyfieldMod.A_GP_070_ITEM;
		});
	}
	@Override
	protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
		return antennaStack();
	}
	@Override
	protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		return List.of(antennaStack());
	}
	@Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return shape(); }
	@Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return shape(); }

	@Override
	protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state, net.minecraft.world.level.Level level,
			net.minecraft.core.BlockPos pos, net.minecraft.world.entity.player.Player player,
			net.minecraft.world.phys.BlockHitResult hit) {
		if (kind != AntennaKind.HF_IV_070 && kind != AntennaKind.HF_GP_070) return super.useWithoutItem(state, level, pos, player, hit);
		if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer
				&& level.getBlockEntity(pos) instanceof GroundHfAntennaBlockEntity be) {
			if (kind == AntennaKind.HF_GP_070) HfGpPanelService.sendState(serverPlayer, be, "open");
			else IvPanelService.sendState(serverPlayer, be, "open");
		}
		return net.minecraft.world.InteractionResult.SUCCESS;
	}

	@Override
	protected net.minecraft.world.InteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state,
			net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos, net.minecraft.world.entity.player.Player player,
			net.minecraft.world.InteractionHand hand, net.minecraft.world.phys.BlockHitResult hit) {
		if (stack.getItem() instanceof CoaxWireItem) {
			return CoaxWireItem.useOnBlock(player, level, pos, stack);
		}
		return useWithoutItem(state, level, pos, player, hit);
	}
}
