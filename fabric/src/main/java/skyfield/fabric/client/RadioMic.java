package skyfield.fabric.client;

import java.util.Arrays;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.TargetDataLine;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import skyfield.fabric.SkyfieldMod;
import skyfield.fabric.SkyfieldPackets;

/** Client microphone capture for PTT. Sends 50 ms mono PCM frames to the server. */
final class RadioMic {
	private static final float SAMPLE_RATE = 48_000.0F;
	private static final int FRAME_BYTES = 4_800;
	private static volatile boolean running;
	private static volatile long activePos;
	private static volatile TargetDataLine microphone;
	private static Thread reader;

	private RadioMic() {
	}

	static synchronized void update(long pos, boolean transmitting) {
		if (!transmitting) {
			if (running) {
				stopLocked();
			}
			return;
		}
		if (running && activePos == pos) {
			return;
		}
		stopLocked();
		activePos = pos;
		running = true;
		reader = new Thread(RadioMic::readLoop, "Skyfield Radio Microphone");
		reader.setDaemon(true);
		reader.start();
	}

	static synchronized void stop() {
		if (running || reader != null) {
			stopLocked();
		}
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
		long sessionPos = activePos;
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
					Minecraft.getInstance().execute(() ->
						ClientPlayNetworking.send(new SkyfieldPackets.MicFrame(sessionPos, frame)));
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
