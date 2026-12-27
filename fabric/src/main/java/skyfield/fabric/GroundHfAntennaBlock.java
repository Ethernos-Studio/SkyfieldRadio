package skyfield.fabric;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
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
			// IV: 0.8m wide, 0.4m tall ground mast foot
			case HF_IV_070 -> box(2, 0, 2, 14, 6.5, 14);
			// GP: small base plate ~0.44m, ~0.3m tall feed hub (no thick mast)
			case HF_GP_070 -> box(5, 0, 5, 11, 5, 11);
			// LV: 0.56m base collar, 0.13m tall
			case HF_LV_070 -> box(4, 0, 4, 12, 3, 12);
			// EF: 49:1 unun at block origin; long wire has no collision
			case HF_EF_100 -> box(4.8, 0, 6.4, 11.2, 4.5, 9.6);
			default -> box(5.5, 0, 5.5, 10.5, 2.0, 10.5);
		};
	}
	@Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return shape(); }
	@Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return shape(); }
}
