package skyfield.core.spectrum;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Ring buffer of spectrum rows for a waterfall display. Each push copies the
 * row so a renderer can draw frames without holding a reference to the DSP
 * buffer.
 */
public final class WaterfallHistory {
	private final int capacity;
	private final Deque<double[]> rows = new ArrayDeque<>();

	public WaterfallHistory(int capacity) {
		if (capacity < 1) {
			throw new IllegalArgumentException("capacity must be >= 1");
		}
		this.capacity = capacity;
	}

	public synchronized void push(double[] powerDb) {
		if (this.rows.size() == this.capacity) {
			this.rows.removeFirst();
		}
		this.rows.addLast(powerDb.clone());
	}

	public synchronized List<double[]> rows() {
		List<double[]> out = new ArrayList<>(this.rows.size());
		for (double[] row : this.rows) {
			out.add(row.clone());
		}
		return out;
	}

	public synchronized void clear() {
		this.rows.clear();
	}

	public int size() {
		return this.rows.size();
	}

	public int capacity() {
		return this.capacity;
	}
}
