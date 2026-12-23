package skyfield.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** DL-1 common-antenna endpoint; radios connect to its TX/RX ports by coax. */
public final class DuplexerBlockEntity extends BlockEntity {
	public BlockPos antennaPos;
	public int coaxMeters;
	public String coaxLabel = "";

	public DuplexerBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.DUPLEXER_ENTITY, pos, state);
	}

	boolean connectAntenna(BlockPos target, int meters) {
		if (antennaPos != null) return false;
		antennaPos = target.immutable();
		coaxMeters = meters;
		coaxLabel = "";
		sync();
		return true;
	}

	boolean hasAntenna(Level level) {
		return antennaPos != null && level.hasChunkAt(antennaPos)
			&& level.getBlockEntity(antennaPos) instanceof AntennaBlockEntity;
	}

	AntennaBlockEntity antenna(Level level) {
		return hasAntenna(level) ? (AntennaBlockEntity)level.getBlockEntity(antennaPos) : null;
	}

	static void tick(Level level, BlockPos pos, BlockState state, DuplexerBlockEntity duplexer) {
		if (level.isClientSide() || duplexer.antennaPos == null) return;
		if (!level.hasChunkAt(duplexer.antennaPos)
			|| !(level.getBlockEntity(duplexer.antennaPos) instanceof AntennaBlockEntity)) {
			int meters = duplexer.coaxMeters;
			duplexer.antennaPos = null;
			duplexer.coaxMeters = 0;
			duplexer.coaxLabel = "";
			duplexer.sync();
			if (meters > 0) net.minecraft.world.level.block.Block.popResource(level, pos,
				new ItemStack(SkyfieldMod.coaxWire(meters)));
		}
	}

	void sync() {
		setChanged();
		if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		antennaPos = input.getLongOr("antenna_pos", 0L) == 0L ? null : BlockPos.of(input.getLongOr("antenna_pos", 0L));
		coaxMeters = input.getIntOr("coax_meters", 2);
		coaxLabel = input.getStringOr("coax_label", "");
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putLong("antenna_pos", antennaPos == null ? 0L : antennaPos.asLong());
		output.putInt("coax_meters", coaxMeters);
		output.putString("coax_label", coaxLabel);
	}
}
