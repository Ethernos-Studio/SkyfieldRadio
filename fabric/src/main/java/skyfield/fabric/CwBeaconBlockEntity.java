package skyfield.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import skyfield.rig.Mode;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/**
 * BC-7030 automatic CW keyer exciter. It is not a standalone transmitter:
 * it must be powered, linked to a powered transceiver in CW mode, and that
 * transceiver must have an antenna connected. RF then radiates through the
 * transceiver's own feedline, SWR foldback, ATU loss, antenna pattern and polarization.
 */
public final class CwBeaconBlockEntity extends BlockEntity {
	public static final long DEFAULT_FREQUENCY_HZ = 7_030_000L;
	public static final String DEFAULT_CALLSIGN = "SKYFIELD";
	public static final long CAPACITY = 4_000L;
	public static final long MAX_INSERT = 500L;
	public static final long ENERGY_PER_TICK = 2L;
	private static final int RATE = 48_000;

	public boolean enabled;
	public String callsign = DEFAULT_CALLSIGN;
	public int wpm = 20;
	public BlockPos transceiverPos;
	public int linkCableMeters;
	public boolean linkCableOwned;

	public final SimpleEnergyStorage energyStorage = new SimpleEnergyStorage(CAPACITY, MAX_INSERT, 0L) {
		@Override
		protected void onFinalCommit() { CwBeaconBlockEntity.this.setChanged(); }
	};

	private byte[] keyingCache;
	private String cacheKey = "";
	private long keyingStartTick;
	private boolean sessionActive;

	public CwBeaconBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.CW_BEACON_ENTITY, pos, state);
	}

	static void tick(Level level, BlockPos pos, BlockState state, CwBeaconBlockEntity beacon) {
		if (level.isClientSide()) return;
		if (beacon.transceiverPos != null && level.hasChunkAt(beacon.transceiverPos)
			&& !(level.getBlockEntity(beacon.transceiverPos) instanceof TransceiverBlockEntity)) {
			beacon.unlinkTransceiver(level, true);
		}
		boolean ready = beacon.enabled && beacon.chainBlocker(level) == null;
		if (ready) {
			TransceiverBlockEntity station = beacon.linkedStation();
			if (!beacon.sessionActive) {
				beacon.keyingStartTick = level.getGameTime();
				beacon.sessionActive = true;
			}
			beacon.energyStorage.amount = Math.max(0L, beacon.energyStorage.amount - ENERGY_PER_TICK);
			beacon.setChanged();
			if (station != null) station.feedExternalCwKeying(beacon.getBlockPos());
		} else {
			beacon.sessionActive = false;
		}
	}

	public TransceiverBlockEntity linkedStation() {
		Level level = this.level;
		if (level == null || transceiverPos == null || !level.hasChunkAt(transceiverPos)) return null;
		return level.getBlockEntity(transceiverPos) instanceof TransceiverBlockEntity st ? st : null;
	}

	public boolean isLinkedTo(BlockPos radioPos) {
		return transceiverPos != null && transceiverPos.equals(radioPos);
	}

	/** Physical-chain readiness, independent of the operator's on/off switch. */
	public String chainBlocker(Level level) {
		if (energyStorage.amount < ENERGY_PER_TICK) {
			return "信标未供电：用 PB-1 电源线给信标充电";
		}
		TransceiverBlockEntity st = linkedStation();
		if (transceiverPos == null || st == null) {
			return "未连电台：用控制线右键信标再右键电台";
		}
		if (!st.definition().modes().contains(Mode.CW)) {
			return "该电台机型不支持 CW 模式";
		}
		if (st.txAntenna() == null) {
			return "电台未接天线：查 ANT 同轴与天调";
		}
		if (st.mode != Mode.CW) {
			return "电台为 " + st.mode.name() + " 模式，需切到 CW";
		}
		long paNeed = SkyfieldRadios.paEnergyPerTick(st.definition(), st.foldedPowerWatts());
		if (st.energyStorage.amount < paNeed) {
			return "电台自身电量不足：请给电台供电";
		}
		return null;
	}

	public boolean operatingNow(Level level) {
		return enabled && level != null && chainBlocker(level) == null;
	}

	public long operatingFrequencyHz() {
		TransceiverBlockEntity st = linkedStation();
		return st != null ? st.frequencyHz : DEFAULT_FREQUENCY_HZ;
	}

	public String message() {
		long khz = Math.round(operatingFrequencyHz() / 1000.0);
		return "CQ CQ CQ DE " + callsign + " BEACON " + khz + " KHZ K";
	}

	/** Returns null on success or a human-readable reason on failure. */
	public String linkTransceiver(Level level, BlockPos radioPos, int meters, boolean cableOwned) {
		if (!(level.getBlockEntity(radioPos) instanceof TransceiverBlockEntity st)) {
			return "目标不是可用的 Skyfield 收发信机";
		}
		if (st.keyerPos != null && !st.keyerPos.equals(worldPosition)) {
			return "该电台已绑定另一台信标激励器，请先在那台信标上断开";
		}
		if (transceiverPos != null && !transceiverPos.equals(radioPos)) {
			unlinkTransceiver(level, true);
		}
		transceiverPos = radioPos.immutable();
		linkCableMeters = meters;
		linkCableOwned = linkCableOwned || cableOwned;
		st.keyerPos = worldPosition;
		st.keyerCableMeters = meters;
		st.sync();
		sync();
		return null;
	}

	void sync() {
		setChanged();
		if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
	}

	public void unlinkTransceiver(Level level, boolean dropCable) {
		if (transceiverPos != null && level.hasChunkAt(transceiverPos)
			&& level.getBlockEntity(transceiverPos) instanceof TransceiverBlockEntity st
			&& worldPosition.equals(st.keyerPos)) {
			st.keyerPos = null;
			st.keyerCableMeters = 0;
			st.keyerCableLabel = "";
			st.sync();
		}
		if (dropCable && linkCableOwned && linkCableMeters > 0) {
			Block.popResource(level, worldPosition, new ItemStack(SkyfieldMod.controlCable(linkCableMeters)));
		}
		transceiverPos = null;
		linkCableMeters = 0;
		linkCableOwned = false;
		sessionActive = false;
		sync();
	}

	public String setCallsign(String raw) {
		String clean = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9/\\-]", "");
		if (clean.isEmpty()) return "呼号不能为空，仅支持字母、数字、/ 和 -";
		if (clean.length() > 16) clean = clean.substring(0, 16);
		if (!clean.equals(callsign)) { callsign = clean; keyingCache = null; setChanged(); }
		return null;
	}

	public String setWpm(int value) {
		wpm = Math.clamp(value, 5, 40);
		keyingCache = null;
		setChanged();
		return null;
	}

	public void toggleEnabled() { enabled = !enabled; if (!enabled) sessionActive = false; setChanged(); }

	/** Keying envelope for this frame in absolute game-time phase relative to session start. */
	public double[] keying(int samples, long gameTick) {
		double[] out = new double[samples];
		if (!enabled) return out;
		byte[] keying = keying();
		long elapsedTicks = Math.max(0L, gameTick - keyingStartTick);
		long start = elapsedTicks * (long)(RATE / 20);
		for (int i = 0; i < samples; i++) out[i] = keying[(int)((start + i) % keying.length)] & 1;
		return out;
	}

	public boolean keyingNow(long gameTick) {
		if (!operatingNow(level)) return false;
		byte[] keying = keying();
		long start = Math.max(0L, gameTick - keyingStartTick) * (long)(RATE / 20);
		return keying[(int)(start % keying.length)] != 0;
	}

	private byte[] keying() {
		String text = message();
		String key = text + "|" + wpm;
		if (keyingCache == null || !key.equals(cacheKey)) {
			keyingCache = buildKeying(text, wpm);
			cacheKey = key;
		}
		return keyingCache;
	}

	private static byte[] buildKeying(String morse, int wpm) {
		int unitSamples = Math.max(480, (int)Math.round(1200.0 / wpm / 1000.0 * RATE));
		List<int[]> runs = new ArrayList<>(); // {on, units}
		for (int c = 0; c < morse.length(); c++) {
			char ch = morse.charAt(c);
			if (ch == ' ') { runs.add(new int[]{0, 7}); continue; }
			String code = MORSE(ch);
			for (int k = 0; k < code.length(); k++) {
				runs.add(new int[]{1, code.charAt(k) == '-' ? 3 : 1});
				if (k + 1 < code.length()) runs.add(new int[]{0, 1});
			}
			if (c + 1 < morse.length() && morse.charAt(c + 1) != ' ') runs.add(new int[]{0, 3});
		}
		runs.add(new int[]{0, 7});
		int total = 0;
		for (int[] run : runs) total += run[1] * unitSamples;
		byte[] out = new byte[total];
		int at = 0;
		for (int[] run : runs) {
			int n = run[1] * unitSamples;
			if (run[0] == 1) java.util.Arrays.fill(out, at, at + n, (byte)1);
			at += n;
		}
		return out;
	}

	private static String MORSE(char c) {
		return switch (c) {
			case 'A' -> ".-"; case 'B' -> "-..."; case 'C' -> "-.-."; case 'D' -> "-..";
			case 'E' -> "."; case 'F' -> "..-."; case 'G' -> "--."; case 'H' -> "....";
			case 'I' -> ".."; case 'J' -> ".---"; case 'K' -> "-.-"; case 'L' -> ".-..";
			case 'M' -> "--"; case 'N' -> "-."; case 'O' -> "---"; case 'P' -> ".--.";
			case 'Q' -> "--.-"; case 'R' -> ".-."; case 'S' -> "..."; case 'T' -> "-";
			case 'U' -> "..-"; case 'V' -> "...-"; case 'W' -> ".--"; case 'X' -> "-..-";
			case 'Y' -> "-.--"; case 'Z' -> "--.."; case '/' -> "-..-."; case '-' -> "-....-";
			case '0' -> "-----"; case '1' -> ".----"; case '2' -> "..---"; case '3' -> "...--";
			case '4' -> "....-"; case '5' -> "....."; case '6' -> "-...."; case '7' -> "--...";
			case '8' -> "---.."; case '9' -> "----.";
			default -> "";
		};
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		enabled = input.getBooleanOr("enabled", false);
		callsign = input.getStringOr("callsign", DEFAULT_CALLSIGN);
		wpm = Math.clamp(input.getIntOr("wpm", 20), 5, 40);
		energyStorage.amount = Math.clamp(input.getLongOr("energy", 0L), 0L, CAPACITY);
		long packed = input.getLongOr("transceiver_pos", 0L);
		transceiverPos = packed == 0L ? null : BlockPos.of(packed);
		linkCableMeters = input.getIntOr("link_cable_meters", 0);
		linkCableOwned = input.getBooleanOr("link_cable_owned", false);
		keyingCache = null;
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putBoolean("enabled", enabled);
		output.putString("callsign", callsign);
		output.putInt("wpm", wpm);
		output.putLong("energy", energyStorage.amount);
		output.putLong("transceiver_pos", transceiverPos == null ? 0L : transceiverPos.asLong());
		output.putInt("link_cable_meters", linkCableMeters);
		output.putBoolean("link_cable_owned", linkCableOwned);
	}
}
