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
	// Use the same 16 kHz capture format as HamRadio. The previous 48 kHz
	// format was rejected by the actual sound device ("format not supported"),
	// which silently left the transmitter running on an empty/stale frame.
	private static final float SAMPLE_RATE = 16_000.0F;
	private static final int FRAME_BYTES = 1_600;
	private static final Set<Long> ACTIVE = new LinkedHashSet<>();
	private static volatile boolean running;
	private static volatile TargetDataLine microphone;
	private static Thread reader;
	private static long framesCaptured;
	private static long framesSent;

	private RadioMic() {
	}

	static synchronized void update(long pos, boolean active) {
		if (active) {
			boolean added = ACTIVE.add(pos);
			if (added) {
				SkyfieldMod.LOGGER.info("RadioMic: add target pos={} active={} running={}", pos, ACTIVE, running);
			}
			// A failed capture thread clears running in its finally block, so
			// retry even when this target was already in ACTIVE.
			if (!running) startLocked();
		} else if (ACTIVE.remove(pos) && ACTIVE.isEmpty()) {
			SkyfieldMod.LOGGER.info("RadioMic: remove target pos={} active={} -> stop", pos, ACTIVE);
			stopLocked();
		}
	}

	static synchronized void stop() {
		SkyfieldMod.LOGGER.info("RadioMic: stop active={} framesCaptured={} framesSent={}", ACTIVE, framesCaptured, framesSent);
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
					framesCaptured++;
					byte[] frame = Arrays.copyOf(buffer, buffer.length);
					List<Long> targets;
					synchronized (RadioMic.class) {
						targets = List.copyOf(ACTIVE);
					}
					for (long target : targets) {
						framesSent++;
						// Send directly from the audio thread; routing through Minecraft.execute
						// batched packets behind render stalls and burst-overflowed mic queues.
						ClientPlayNetworking.send(new SkyfieldPackets.MicFrame(target, frame));
					}
					if (framesCaptured % 40 == 0) {
						SkyfieldMod.LOGGER.info("RadioMic: captured={} sent={} targets={} running={}",
							framesCaptured, framesSent, targets, running);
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
