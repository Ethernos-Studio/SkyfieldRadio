package skyfield.fabric;

import dev.groundwave.rf.AtuModel;
import dev.groundwave.rf.TunerMatch;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * AT-100 external automatic antenna tuner. Coax ANT IN comes from the radio;
 * ANT OUT goes to the actual antenna. Presents the matched (or mismatched)
 * impedance seen by the radio while remembering one narrow HF match window.
 */
public final class At100BlockEntity extends BlockEntity implements AntennaEndpoint {
	public final AtuModel atu = new AtuModel();
	public BlockPos antennaPos;
	public int coaxMeters;
	public String coaxLabel = "";
	public long observedFrequencyHz = 7_100_000L;

	public At100BlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.AT_100_ENTITY, pos, state);
	}

	public AntennaEndpoint antenna() {
		Level l = this.level;
		return l != null && antennaPos != null && l.hasChunkAt(antennaPos)
			&& l.getBlockEntity(antennaPos) instanceof AntennaEndpoint a ? a : null;
	}

	public double naturalSwr() {
		AntennaEndpoint a = antenna();
		return a == null ? 99.0 : a.swrAtCurrentModel(observedFrequencyHz);
	}

	public boolean tuning() { return atu.tuning(); }
	public boolean matched() {
		AntennaEndpoint a = antenna();
		return a != null && !atu.tuning() && TunerMatch.matched(observedFrequencyHz, atu.savedFrequencyHz(), naturalSwr());
	}
	public long savedFrequencyHz() { return atu.savedFrequencyHz(); }
	public double insertionLossDb() { return insertionLossDb(observedFrequencyHz); }
	public double insertionLossDb(long hz) {
		AntennaEndpoint a = antenna();
		return a == null ? 0.0 : atu.insertionLossDb(hz, a.swrAtCurrentModel(hz));
	}

	public void observeFrequency(long hz) { observedFrequencyHz = hz; }
	public BlockPos blockPos() { return worldPosition; }

	public void startTune(Level level) {
		if (antenna() == null) return;
		atu.startTune(observedFrequencyHz, level.getGameTime());
		sync();
	}

	public void clearMemory() {
		atu.clear();
		sync();
	}

	@Override
	public BlockPos getBlockPos() {
		AntennaEndpoint a = antenna();
		return a == null ? worldPosition : a.getBlockPos();
	}

	@Override
	public double swrAtCurrentModel(long frequencyHz) {
		AntennaEndpoint a = antenna();
		if (a == null) return 99.0;
		return atu.shownSwr(frequencyHz, a.swrAtCurrentModel(frequencyHz));
	}

	@Override
	public double gainDbiToward(double dx, double dy, double dz, long frequencyHz) {
		AntennaEndpoint a = antenna();
		return a == null ? 0.0 : a.gainDbiToward(dx, dy, dz, frequencyHz);
	}

	@Override
	public Vec3 feedPoint() {
		AntennaEndpoint a = antenna();
		return a == null ? Vec3.atCenterOf(worldPosition) : a.feedPoint();
	}

	@Override
	public dev.groundwave.antenna.Polarization polarizationAt(long frequencyHz) {
		AntennaEndpoint a = antenna();
		return a == null ? dev.groundwave.antenna.Polarization.VERTICAL : a.polarizationAt(frequencyHz);
	}

	boolean connectAntenna(BlockPos target, int meters) {
		if (antennaPos != null) return false;
		antennaPos = target.immutable();
		coaxMeters = meters;
		coaxLabel = "";
		sync();
		return true;
	}

	static void tick(Level level, BlockPos pos, BlockState state, At100BlockEntity atu) {
		if (level.isClientSide()) return;
		if (atu.antennaPos != null && (!level.hasChunkAt(atu.antennaPos)
			|| !(level.getBlockEntity(atu.antennaPos) instanceof AntennaEndpoint))) {
			int meters = atu.coaxMeters;
			atu.antennaPos = null;
			atu.coaxMeters = 0;
			atu.coaxLabel = "";
			atu.sync();
			if (meters > 0) net.minecraft.world.level.block.Block.popResource(level, pos,
				new net.minecraft.world.item.ItemStack(SkyfieldMod.coaxWire(meters)));
		}
		boolean wasTuning = atu.atu.tuning();
		atu.atu.tickTune(level.getGameTime());
		if (wasTuning != atu.atu.tuning()) atu.sync();
	}

	void sync() {
		setChanged();
		if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		long saved = input.getLongOr("atu_saved_hz", -1L);
		if (saved >= 0L) {
			atu.startTune(saved, -1_000L);
			atu.tuneNow(1.0);
		}
		observedFrequencyHz = input.getLongOr("atu_observed_hz", 7_100_000L);
		antennaPos = input.getLongOr("antenna_pos", 0L) == 0L ? null : BlockPos.of(input.getLongOr("antenna_pos", 0L));
		coaxMeters = input.getIntOr("coax_meters", 2);
		coaxLabel = input.getStringOr("coax_label", "");
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putLong("atu_saved_hz", atu.savedFrequencyHz());
		output.putLong("atu_observed_hz", observedFrequencyHz);
		output.putLong("antenna_pos", antennaPos == null ? 0L : antennaPos.asLong());
		output.putInt("coax_meters", coaxMeters);
		output.putString("coax_label", coaxLabel);
	}
}
