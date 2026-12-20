package skyfield.core.spectrum;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import java.util.List;
import org.junit.jupiter.api.Test;
import skyfield.core.receiver.FmReceiver;
import skyfield.core.signal.Complex;
import skyfield.core.signal.FmBaseband;

class SpectrumAnalyzerTest {
	private static final double SR = 48000.0;

	private static int peakIndex(double[] values) {
		int peak = 0;
		for (int i = 1; i < values.length; i++) {
			if (values[i] > values[peak]) {
				peak = i;
			}
		}
		return peak;
	}

	@Test
	void hannWindowCompensatedToneStaysAtZeroDb() {
		int n = 1024;
		Complex[] tone = new Complex[n];
		double offset = 1500.0;
		for (int i = 0; i < n; i++) {
			tone[i] = Complex.expJ(2.0 * Math.PI * offset * i / SR);
		}
		SpectrumAnalyzer analyzer = new SpectrumAnalyzer(SR, n, SpectrumAnalyzer.Window.HANN);
		SpectrumFrame frame = analyzer.analyze(tone);
		int peak = peakIndex(frame.powerDb());
		assertEquals(offset, frame.offsetHz()[peak], 1.0);
		assertEquals(0.0, frame.powerDb()[peak], 1.0);
	}

	@Test
	void waterfallKeepsNewestRowsAndIsBounded() {
		WaterfallHistory waterfall = new WaterfallHistory(3);
		waterfall.push(new double[]{1});
		waterfall.push(new double[]{2});
		waterfall.push(new double[]{3});
		waterfall.push(new double[]{4});
		List<double[]> rows = waterfall.rows();
		assertEquals(3, rows.size());
		assertEquals(2.0, rows.get(0)[0]);
		assertEquals(4.0, rows.get(2)[0]);
	}

	@Test
	void fmReceiverResultCarriesSpectrumOfTheSameInput() {
		double[] silence = new double[4800];
		Complex[] signal = FmBaseband.modulate(silence, SR, 5000.0, 10000.0);
		FmReceiver receiver = new FmReceiver(SR, 5000.0, 15000.0, 8.0, 2.0, 1024);
		FmReceiver.Result result = receiver.receive(signal, -120.0);
		SpectrumFrame frame = result.spectrum();
		int peak = peakIndex(frame.powerDb());
		assertTrue(Math.abs(frame.offsetHz()[peak] - 10000.0) < 100.0);
	}
}
