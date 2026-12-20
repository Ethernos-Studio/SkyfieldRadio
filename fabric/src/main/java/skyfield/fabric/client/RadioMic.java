package skyfield.fabric.client;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.TargetDataLine;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import skyfield.fabric.SkyfieldMod;
import skyfield.fabric.SkyfieldPackets;

/**
 * Client microphone capture for PTT. A single capture thread feeds every radio
 * whose transmitter+microphone switches are on, so opening a receiver screen
 * does not stop a remote transmitter's microphone stream.
 */
final class RadioMic {
	private static final float SAMPLE_RATE = 48_000.0F;
	private static final int FRAME_BYTES = 4_800;
	private static final Set<Long> ACTIVE = new LinkedHashSet<>();
	private static volatile boolean running;
	private static volatile TargetDataLine microphone;
	private static Thread reader;

	private RadioMic() {
	}

	static synchronized void update(long pos, boolean active) {
		if (active) {
			if (ACTIVE.add(pos) && !running) {
				startLocked();
			}
		} else if (ACTIVE.remove(pos) && ACTIVE.isEmpty()) {
			stopLocked();
		}
	}

	static synchronized void stop() {
		ACTIVE.clear();
		stopLocked();
	}

	private static void startLocked() {
		running = true;
		reader = new Thread(RadioMic::readLoop, "Skyfield Radio Microphone");
		reader.setDaemon(true);
		reader.start();
	}

	private static void stopLocked() {
		running = false;
		TargetDataLine line = microphone;
		microphone = null;
		if (line != null) {
			try {
				line.stop();
				line.close();
			} catch (RuntimeException ignored) {
			}
		}
		if (reader != null) {
			reader.interrupt();
			reader = null;
		}
	}

	private static void readLoop() {
		TargetDataLine line = null;
		try {
			AudioFormat format = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
			line = AudioSystem.getTargetDataLine(format);
			line.open(format);
			line.start();
			microphone = line;
			byte[] buffer = new byte[FRAME_BYTES];
			while (running) {
				int read = 0;
				while (read < buffer.length && running) {
					int count = line.read(buffer, read, buffer.length - read);
					if (count <= 0) {
						break;
					}
					read += count;
				}
				if (read == buffer.length && running) {
					byte[] frame = Arrays.copyOf(buffer, buffer.length);
					List<Long> targets;
					synchronized (RadioMic.class) {
						targets = List.copyOf(ACTIVE);
					}
					for (long target : targets) {
						Minecraft.getInstance().execute(() ->
							ClientPlayNetworking.send(new SkyfieldPackets.MicFrame(target, frame)));
					}
				}
			}
		} catch (Exception exception) {
			SkyfieldMod.LOGGER.warn("Skyfield microphone unavailable: {}", exception.getMessage());
		} finally {
			running = false;
			if (microphone == line) {
				microphone = null;
			}
			if (line != null) {
				try {
					line.stop();
					line.close();
				} catch (RuntimeException ignored) {
				}
			}
		}
	}
}
