package skyfield.fabric;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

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
			// GP144-style compound hitbox: base collar + full-height thin radiator.
			// Values are block-model units (16 = 1m), extending above the block cell.
			case HF_GP_070 -> Shapes.or(
				box(4.5, 0, 4.5, 11.5, 5.44, 11.5),      // 0.44m base plate + feed hub
				box(7.8, 5.44, 7.8, 8.2, 171.2, 8.2));    // 10.7m radiator incl. tip
			// IV: ground foot + full-height 6.5m mast (arms like GP144 radials are not collided)
			case HF_IV_070 -> Shapes.or(
				box(1.6, 0, 1.6, 14.4, 6.4, 14.4),
				box(7.85, 6.4, 7.85, 8.15, 105.6, 8.15));
			// LV: 0.56m base + 2.5m loaded vertical column / top hat
			case HF_LV_070 -> Shapes.or(
				box(3.5, 0, 3.5, 12.5, 2.2, 12.5),
				box(4.35, 2.2, 4.35, 11.65, 40.0, 11.65));
			// EF: unun + actual 20.2m wire and 2m counterpoise as thin traversable boxes.
			case HF_EF_100 -> Shapes.or(
				box(4.8, 0, 6.4, 11.2, 4.5, 9.6),
				box(8.0, 41.4, 7.75, 331.0, 41.9, 8.25),   // long wire to +20.2m
				box(-24.0, 29.8, 7.75, 8.0, 30.3, 8.25));  // 2m counterpoise
			default -> box(5.5, 0, 5.5, 10.5, 2.0, 10.5);
		};
	}
	@Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return shape(); }
	@Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return shape(); }
}
