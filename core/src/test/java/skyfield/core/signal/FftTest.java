package skyfield.core.signal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class FftTest {
	@Test
	void toneAtBin37PeaksAtBin37() {
		int n = 1024;
		double[] samples = new double[n];
		for (int i = 0; i < n; i++) {
			samples[i] = Math.sin(2.0 * Math.PI * 37.0 * i / n);
		}
		double[] spectrum = Fft.powerSpectrumDb(samples);

		int peak = 0;
		for (int i = 1; i < spectrum.length; i++) {
			if (spectrum[i] > spectrum[peak]) {
				peak = i;
			}
		}
		assertEquals(37, peak);
		assertTrue(spectrum[37] > spectrum[36] + 20.0);
		assertTrue(spectrum[37] > spectrum[38] + 20.0);
	}

	@Test
	void complexTransformIsLinear() {
		Complex[] a = {new Complex(1, 0), new Complex(2, 0), new Complex(3, 0), new Complex(4, 0)};
		Fft.transform(a);
		assertEquals(10.0, a[0].re(), 1e-12);
		assertEquals(0.0, a[0].im(), 1e-12);
	}
}
