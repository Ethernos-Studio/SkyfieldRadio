package skyfield.fabric;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Built-in tones plus WAV programs from config/skyfield-console/*.wav.
 * WAVs are converted to 48 kHz, 16-bit signed mono and cached in memory.
 */
final class ProgramLibrary {
	static final String TONE_1K = "tone:1k";
	static final String TONE_440 = "tone:440";
	private static final String WAV_PREFIX = "wav:";
	private static final List<String> WAV_IDS = new ArrayList<>();
	private static final Map<String, double[]> CLIPS = new HashMap<>();
	private static boolean refreshed;

	private ProgramLibrary() {
	}

	static synchronized void refresh() {
		WAV_IDS.clear();
		Path dir = FabricLoader.getInstance().getConfigDir().resolve("skyfield-console");
		try {
			Files.createDirectories(dir);
			if (Files.isDirectory(dir)) {
				try (var stream = Files.list(dir)) {
					stream.filter(Files::isRegularFile)
						.filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".wav"))
						.sorted((a, b) -> a.getFileName().toString().compareToIgnoreCase(b.getFileName().toString()))
						.forEach(path -> {
							String name = path.getFileName().toString();
							WAV_IDS.add(WAV_PREFIX + name.substring(0, name.length() - 4));
						});
				}
			}
		} catch (IOException exception) {
			SkyfieldMod.LOGGER.warn("Cannot scan Skyfield console WAV directory {}: {}", dir, exception.getMessage());
		}
		CLIPS.keySet().removeIf(id -> !WAV_IDS.contains(id));
		refreshed = true;
	}

	static synchronized List<String> programIds() {
		if (!refreshed) {
			refresh();
		}
		List<String> ids = new ArrayList<>(2 + WAV_IDS.size());
		ids.add(TONE_1K);
		ids.add(TONE_440);
		ids.addAll(WAV_IDS);
		return ids;
	}

	static synchronized String next(String current) {
		List<String> ids = programIds();
		int index = ids.indexOf(current);
		return ids.get((index + 1) % ids.size());
	}

	static synchronized String label(String id) {
		if (TONE_1K.equals(id)) {
			return "1 kHz 测试音";
		}
		if (TONE_440.equals(id)) {
			return "440 Hz 持续音";
		}
		if (id != null && id.startsWith(WAV_PREFIX)) {
			return "WAV · " + id.substring(WAV_PREFIX.length());
		}
		return id == null ? "" : id;
	}

	static synchronized double[] clip(String id) {
		if (id == null || !id.startsWith(WAV_PREFIX)) {
			return null;
		}
		if (CLIPS.containsKey(id)) {
			return CLIPS.get(id);
		}
		String name = id.substring(WAV_PREFIX.length());
		Path file = FabricLoader.getInstance().getConfigDir().resolve("skyfield-console").resolve(name + ".wav");
		try (AudioInputStream original = AudioSystem.getAudioInputStream(file.toFile());
			AudioInputStream converted = AudioSystem.getAudioInputStream(
				new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, 48_000.0F, 16, 1, 2, 48_000.0F, false),
				original
			)) {
			byte[] bytes = converted.readAllBytes();
			double[] samples = new double[bytes.length / 2];
			for (int i = 0; i < samples.length; i++) {
				short value = (short)((bytes[i * 2] & 0xFF) | (bytes[i * 2 + 1] << 8));
				samples[i] = value / 32768.0;
			}
			CLIPS.put(id, samples);
			SkyfieldMod.LOGGER.info("Loaded Skyfield console WAV program {} ({} samples @ 48 kHz)", name, samples.length);
			return samples;
		} catch (Exception exception) {
			SkyfieldMod.LOGGER.warn("Cannot load Skyfield console WAV program {}: {}", file, exception.getMessage());
			CLIPS.put(id, new double[0]);
			return null;
		}
	}
}
