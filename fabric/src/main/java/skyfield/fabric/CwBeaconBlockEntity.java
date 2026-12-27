package skyfield.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Professional 7.030 MHz CW beacon: editable callsign / speed / enable, real Morse keyer. */
public final class CwBeaconBlockEntity extends BlockEntity {
	public static final long FREQUENCY_HZ = 7_030_000L;
	public static final String DEFAULT_CALLSIGN = "SKYFIELD";
	private static final int RATE = 48_000;
	public boolean enabled = true;
	public String callsign = DEFAULT_CALLSIGN;
	public int wpm = 20;
	private byte[] keyingCache;
	private String cacheKey = "";

	public CwBeaconBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.CW_BEACON_ENTITY, pos, state);
	}

	static void tick(Level level, BlockPos pos, BlockState state, CwBeaconBlockEntity beacon) {
		if (!level.isClientSide()) BeaconIndex.track(level, pos);
	}

	public String message() {
		return "CQ CQ CQ DE " + callsign + " BEACON 7030 KHZ K";
	}

	public void setCallsign(String raw) {
		String clean = raw == null ? "" : raw.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9/]", "");
		if (clean.isEmpty()) clean = DEFAULT_CALLSIGN;
		if (clean.length() > 12) clean = clean.substring(0, 12);
		if (!clean.equals(callsign)) { callsign = clean; keyingCache = null; setChanged(); }
	}

	public void setWpm(int value) {
		int clamped = Math.clamp(value, 5, 40);
		if (clamped != wpm) { wpm = clamped; keyingCache = null; setChanged(); }
	}

	public void toggleEnabled() { enabled = !enabled; setChanged(); }

	/** Keying envelope for this 50 ms frame in absolute game-time phase. */
	public double[] keying(int samples, long gameTick) {
		double[] out = new double[samples];
		if (!enabled) return out;
		byte[] keying = keying();
		long start = gameTick * 2_400L;
		for (int i = 0; i < samples; i++) out[i] = keying[(int)((start + i) % keying.length)] & 1;
		return out;
	}

	public boolean keyingNow(long gameTick) {
		if (!enabled) return false;
		byte[] keying = keying();
		return keying[(int)((gameTick * 2_400L) % keying.length)] != 0;
	}

	private byte[] keying() {
		String key = callsign + "|" + wpm;
		if (keyingCache == null || !key.equals(cacheKey)) {
			keyingCache = buildKeying(message(), wpm);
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
			case 'Y' -> "-.--"; case 'Z' -> "--.."; case '/' -> "-..-.";
			case '0' -> "-----"; case '1' -> ".----"; case '2' -> "..---"; case '3' -> "...--";
			case '4' -> "....-"; case '5' -> "....."; case '6' -> "-...."; case '7' -> "--...";
			case '8' -> "---.."; case '9' -> "----.";
			default -> "";
		};
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		enabled = input.getBooleanOr("enabled", true);
		callsign = input.getStringOr("callsign", DEFAULT_CALLSIGN);
		wpm = Math.clamp(input.getIntOr("wpm", 20), 5, 40);
		keyingCache = null;
	}
	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putBoolean("enabled", enabled);
		output.putString("callsign", callsign);
		output.putInt("wpm", wpm);
	}
}
