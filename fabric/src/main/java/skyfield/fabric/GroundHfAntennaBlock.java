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
	private static final VoxelShape SHAPE = box(5.5, 0, 5.5, 10.5, 2.0, 10.5);
	private final AntennaKind kind;

	public GroundHfAntennaBlock(Properties properties, AntennaKind kind) {
		super(properties);
		this.kind = kind;
	}
	public AntennaKind kind() { return kind; }
	@Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(p -> new GroundHfAntennaBlock(p, kind)); }
	@Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new GroundHfAntennaBlockEntity(pos, state); }
	@Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
	@Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
	@Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
}
