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
	private double tunedLoadSwr = -1.0;

	public At100BlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.AT_100_ENTITY, pos, state);
	}

	public AntennaEndpoint antenna() {
		Level l = this.level;
		return l != null && antennaPos != null && l.hasChunkAt(antennaPos)
			&& l.getBlockEntity(antennaPos) instanceof AntennaEndpoint a ? a : null;
	}

	public double loadSwrAt(long frequencyHz) {
		AntennaEndpoint a = antenna();
		return a == null ? 99.0 : a.swrAtCurrentModel(frequencyHz);
	}

	public double naturalSwr() {
		return loadSwrAt(observedFrequencyHz);
	}

	/** Transceiver whose ANT or RX coax runs to this ATU (direct or through a wired DL-1). */
	public TransceiverBlockEntity linkedRadio() {
		Level l = this.level;
		if (l == null) return null;
		for (BlockPos radioPos : CoaxLinkIndex.radios(l)) {
			if (!l.hasChunkAt(radioPos) || !(l.getBlockEntity(radioPos) instanceof TransceiverBlockEntity radio)) continue;
			if (connectedTo(worldPosition, radio.antennaPos, l) || connectedTo(worldPosition, radio.rxAntennaPos, l)) return radio;
		}
		return null;
	}

	private static boolean connectedTo(BlockPos target, BlockPos link, Level level) {
		if (target.equals(link)) return true;
		if (link != null && level.hasChunkAt(link) && level.getBlockEntity(link) instanceof DuplexerBlockEntity dl) {
			return target.equals(dl.antennaPos);
		}
		return false;
	}

	public boolean tuning() { return atu.tuning(); }

	private boolean inTuneWindow(long frequencyHz, double loadSwr) {
		return TunerMatch.matched(frequencyHz, atu.savedFrequencyHz(), loadSwr);
	}

	/** Match memory only holds for the load impedance range it was actually tuned on. */
	public boolean isMatchEffective(long frequencyHz) {
		AntennaEndpoint a = antenna();
		if (a == null || atu.tuning() || atu.savedFrequencyHz() < 0L) return false;
		double loadSwr = loadSwrAt(frequencyHz);
		if (!inTuneWindow(frequencyHz, loadSwr)) return false;
		if (tunedLoadSwr > 0.0 && Double.isFinite(tunedLoadSwr)) {
			double ratio = loadSwr / Math.max(1.0, tunedLoadSwr);
			if (ratio < 0.5 || ratio > 2.0) return false;
		}
		return true;
	}

	public boolean matched() {
		return isMatchEffective(observedFrequencyHz);
	}

	/** True when there is a saved memory whose stored load no longer matches current antenna conditions. */
	public boolean needsRetune() {
		return antenna() != null && !atu.tuning() && atu.savedFrequencyHz() > 0L
			&& !isMatchEffective(observedFrequencyHz);
	}

	public long savedFrequencyHz() { return atu.savedFrequencyHz(); }
	public double tunedLoadSwr() { return tunedLoadSwr; }
	public double insertionLossDb() { return insertionLossDb(observedFrequencyHz); }
	public double insertionLossDb(long hz) {
		return isMatchEffective(hz) ? atu.insertionLossDb(hz, loadSwrAt(hz)) : 0.0;
	}

	public void observeFrequency(long hz) { observedFrequencyHz = hz; }
	public BlockPos blockPos() { return worldPosition; }

	/** Starts a 2 s tune cycle; returns an error message for the player, or null if started. */
	public String startTune(Level level) {
		if (atu.tuning()) return "AT-100 正在调谐中，请稍候";
		if (antenna() == null) return "无法调谐：AT-100 的 ANT OUT 尚未连接实际天线";
		TransceiverBlockEntity radio = linkedRadio();
		if (radio != null) observedFrequencyHz = radio.frequencyHz;
		double loadSwr = naturalSwr();
		if (loadSwr > TunerMatch.LIMIT) {
			return String.format(java.util.Locale.ROOT, "无法调谐：天线原始驻波 %.1f 超出 AT-100 匹配范围（≤%.0f）", loadSwr, TunerMatch.LIMIT);
		}
		tunedLoadSwr = loadSwr;
		atu.startTune(observedFrequencyHz, level.getGameTime());
		sync();
		return null;
	}

	public void clearMemory() {
		atu.clear();
		tunedLoadSwr = -1.0;
		sync();
	}

	@Override
	public BlockPos getBlockPos() {
		// Must return this block entity's own position. Returning the remote antenna's
		// position made Minecraft invalidate the AT-100 ticker as soon as an antenna was linked.
		return worldPosition;
	}

	@Override
	public double swrAtCurrentModel(long frequencyHz) {
		AntennaEndpoint a = antenna();
		if (a == null) return 99.0;
		double loadSwr = a.swrAtCurrentModel(frequencyHz);
		return isMatchEffective(frequencyHz) ? atu.matchedSwr(loadSwr) : loadSwr;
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

	public boolean disconnectAntenna(Level level) {
		if (antennaPos == null) return false;
		int drop = coaxMeters;
		antennaPos = null;
		coaxMeters = 0;
		coaxLabel = "";
		atu.clear();
		tunedLoadSwr = -1.0;
		sync();
		if (drop > 0) net.minecraft.world.level.block.Block.popResource(level, worldPosition,
			new net.minecraft.world.item.ItemStack(SkyfieldMod.coaxWire(drop)));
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
			// Changing/removing the antenna invalidates the old load match.
			atu.atu.clear();
			atu.tunedLoadSwr = -1.0;
			atu.sync();
			if (meters > 0) net.minecraft.world.level.block.Block.popResource(level, pos,
				new net.minecraft.world.item.ItemStack(SkyfieldMod.coaxWire(meters)));
		}
		TransceiverBlockEntity radio = atu.linkedRadio();
		if (radio != null) atu.observedFrequencyHz = radio.frequencyHz;
		boolean wasTuning = atu.atu.tuning();
		atu.atu.tickTune(level.getGameTime());
		if (wasTuning != atu.atu.tuning()) {
			if (!atu.atu.tuning()) atu.tunedLoadSwr = atu.naturalSwr();
			atu.sync();
		}
	}

	void sync() {
		setChanged();
		if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		long saved = input.getLongOr("atu_saved_hz", -1L);
		tunedLoadSwr = input.getDoubleOr("atu_tuned_load_swr", -1.0);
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
		output.putDouble("atu_tuned_load_swr", tunedLoadSwr);
		output.putLong("atu_observed_hz", observedFrequencyHz);
		output.putLong("antenna_pos", antennaPos == null ? 0L : antennaPos.asLong());
		output.putInt("coax_meters", coaxMeters);
		output.putString("coax_label", coaxLabel);
	}
}
