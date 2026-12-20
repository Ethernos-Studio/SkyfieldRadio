package skyfield.fabric.client;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import skyfield.fabric.SkyfieldMod;

/** Dedicated-thread PCM sink for the receiver test tone. */
final class RadioAudio {
	private static final float SAMPLE_RATE = 48_000.0F;
	private static final LinkedBlockingQueue<byte[]> QUEUE = new LinkedBlockingQueue<>(64);
	private static volatile boolean running;
	private static volatile SourceDataLine line;
	private static Thread writer;

	private RadioAudio() {
	}

	static synchronized void start() {
		if (running) {
			return;
		}
		QUEUE.clear();
		running = true;
		writer = new Thread(RadioAudio::run, "Skyfield Radio Audio");
		writer.setDaemon(true);
		writer.start();
	}

	static void play(byte[] pcm) {
		if (!running) {
			return;
		}
		if (!QUEUE.offer(pcm)) {
			QUEUE.poll();
			QUEUE.offer(pcm);
		}
	}

	static synchronized void stop() {
		running = false;
		QUEUE.clear();
		if (writer != null) {
			writer.interrupt();
			writer = null;
		}
		SourceDataLine current = line;
		if (current != null) {
			current.stop();
			current.close();
			line = null;
		}
	}

	private static void run() {
		try {
			AudioFormat format = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
			SourceDataLine current = AudioSystem.getSourceDataLine(format);
			current.open(format, 9_600);
			current.start();
			line = current;
			while (running) {
				byte[] frame = QUEUE.poll(200, TimeUnit.MILLISECONDS);
				if (frame != null) {
					current.write(frame, 0, frame.length);
				}
			}
		} catch (Exception exception) {
			SkyfieldMod.LOGGER.warn("Skyfield radio audio output unavailable: {}", exception.getMessage());
		} finally {
			running = false;
			SourceDataLine current = line;
			if (current != null) {
				current.stop();
				current.close();
				line = null;
			}
		}
	}
}
