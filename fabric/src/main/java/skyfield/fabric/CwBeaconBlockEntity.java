package skyfield.fabric;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Low-power automatic 7.030 MHz CW beacon: "CQ CQ CQ DE SKYFIELD BEACON 7030 KHZ K". */
public final class CwBeaconBlockEntity extends BlockEntity {
	public static final long FREQUENCY_HZ = 7_030_000L;
	public static final String MESSAGE = "CQ CQ CQ DE SKYFIELD BEACON 7030 KHZ K";
	private static final int RATE = 48_000;
	private static final int UNIT_SAMPLES = 2_880; // 60 ms keying unit, about 20 WPM
	private static final byte[] KEYING = buildKeying();
	public boolean enabled = true;

	public CwBeaconBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.CW_BEACON_ENTITY, pos, state);
	}

	static void tick(Level level, BlockPos pos, BlockState state, CwBeaconBlockEntity beacon) {
		if (!level.isClientSide()) BeaconIndex.track(level, pos);
	}

	/** Keying envelope for this 50 ms frame, in absolute game-time phase. */
	public double[] keying(int samples, long gameTick) {
		double[] out = new double[samples];
		if (!enabled) return out;
		long start = gameTick * 2_400L;
		for (int i = 0; i < samples; i++) out[i] = KEYING[(int)((start + i) % KEYING.length)] & 1;
		return out;
	}

	private static byte[] buildKeying() {
		String morse = "CQ CQ CQ DE SKYFIELD BEACON 7030 KHZ K";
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
		for (int[] run : runs) total += run[1] * UNIT_SAMPLES;
		byte[] out = new byte[total];
		int at = 0;
		for (int[] run : runs) {
			int n = run[1] * UNIT_SAMPLES;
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
			case 'Y' -> "-.--"; case 'Z' -> "--..";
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
	}
	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putBoolean("enabled", enabled);
	}
}
