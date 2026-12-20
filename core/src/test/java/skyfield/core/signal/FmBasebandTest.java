package skyfield.core.signal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class FmBasebandTest {
	private static final double SR = 48000.0;

	@Test
	void fmLoopbackRecoversTheAudioTone() {
		double[] audio = FmBaseband.audioTone(48000, SR, 1000.0);
		Complex[] tx = FmBaseband.modulate(audio, SR, 5000.0, 0.0);
		double[] rx = FmBaseband.discriminate(tx, SR, 5000.0);

		// Compare a half-second window away from the start-up transient.
		double corr = 0.0;
		double energy = 0.0;
		for (int i = 4800; i < 28800; i++) {
			corr += rx[i] * audio[i];
			energy += audio[i] * audio[i];
		}
		assertTrue(corr / energy > 0.9, "FM loopback should preserve the 1 kHz tone");
	}

	@Test
	void adjacentChannelIsAttenuatedByTheIfFilter() {
		double[] audio = new double[24000];
		ComplexLowPass center = new ComplexLowPass(7500.0, SR, 3);
		ComplexLowPass adjacent = new ComplexLowPass(7500.0, SR, 3);
		double centerDb = FmBaseband.filteredPowerDb(FmBaseband.modulate(audio, SR, 5000.0, 0.0), center);
		double adjacentDb = FmBaseband.filteredPowerDb(FmBaseband.modulate(audio, SR, 5000.0, 10000.0), adjacent);

		assertTrue(centerDb > -1.0);
		assertTrue(adjacentDb < centerDb - 8.0, "10 kHz offset must not have the same power as on-channel");
	}

	@Test
	void complexSpectrumShowsTheCarrierOffsetAtTheRightFrequency() {
		int n = 4096;
		Complex[] tone = new Complex[n];
		// Exactly on bin 128 (1500 Hz at 48 kHz / 4096 points), so the peak is
		// unambiguous. Non-bin-centred tones are covered by windowing later.
		double offset = 1500.0;
		for (int i = 0; i < n; i++) {
			tone[i] = Complex.expJ(2.0 * Math.PI * offset * i / SR);
		}
		double[] spec = Fft.complexPowerSpectrumDb(tone);
		double[] freqs = Fft.binFrequencies(n, SR);
		int peak = 0;
		for (int i = 1; i < spec.length; i++) {
			if (spec[i] > spec[peak]) {
				peak = i;
			}
		}
		assertEquals(offset, freqs[peak], SR / n);
	}

	@Test
	void selectiveFilterMagnitudeMatchesMeasuredToneGain() {
		ComplexLowPass f = new ComplexLowPass(7500.0, SR, 3);
		double offset = 10000.0;
		Complex[] tone = new Complex[24000];
		for (int i = 0; i < tone.length; i++) {
			tone[i] = Complex.expJ(2.0 * Math.PI * offset * i / SR);
		}
		double measured = FmBaseband.filteredPowerDb(tone, f);
		double expected = 20.0 * Math.log10(f.magnitudeAt(offset));
		assertEquals(expected, measured, 0.1);
	}
}
