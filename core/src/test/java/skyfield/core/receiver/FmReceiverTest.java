package skyfield.core.receiver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import skyfield.core.rf.RfMath;
import skyfield.core.rf.SMeter;
import skyfield.core.signal.Awgn;
import skyfield.core.signal.Complex;
import skyfield.core.signal.ComplexLowPass;
import skyfield.core.signal.FmBaseband;

class FmReceiverTest {
	private static final double SR = 48000.0;

	@Test
	void offsetCarrierLosesSignalPowerAndSnrInsideThePassband() {
		double[] silence = new double[24000];
		Complex[] onChannel = FmBaseband.modulate(silence, SR, 5000.0, 0.0);
		Complex[] offChannel = FmBaseband.modulate(silence, SR, 5000.0, 10000.0);
		FmReceiver receiver = new FmReceiver(SR, 5000.0, 15000.0, 8.0, 2.0);
		FmReceiver.Result on = receiver.receive(onChannel, -120.0);
		receiver.reset();
		FmReceiver.Result off = receiver.receive(offChannel, -120.0);

		assertFalse(on.squelched());
		assertTrue(on.snrDb() > off.snrDb() + 8.0, "10 kHz offset should degrade SNR continuously");
	}

	@Test
	void squelchGateHasHysteresis() {
		SquelchGate gate = new SquelchGate(8.0, 2.0);
		assertFalse(gate.update(7.9));
		assertTrue(gate.update(8.1));
		assertTrue(gate.update(6.5), "open gate stays open until below threshold - hysteresis");
		assertFalse(gate.update(5.5));
		assertFalse(gate.update(7.0), "closed gate needs full threshold to reopen");
		assertTrue(gate.update(8.0));
	}

	@Test
	void weakSignalBelowSquelchThresholdIsMuted() {
		double[] silence = new double[24000];
		Complex[] tx = FmBaseband.modulate(silence, SR, 5000.0, 0.0);
		// Signal amplitude 10^-26/20 gives ~-26 dBm; noise floor -20 dBm → SNR -6 dB.
		double amplitude = Math.pow(10.0, -26.0 / 20.0);
		for (int i = 0; i < tx.length; i++) {
			tx[i] = tx[i].scale(amplitude);
		}
		Awgn.add(tx, Math.pow(10.0, -20.0 / 10.0), 1234L);
		FmReceiver receiver = new FmReceiver(SR, 5000.0, 15000.0, 8.0, 2.0);
		FmReceiver.Result result = receiver.receive(tx, -20.0);
		assertTrue(result.squelched());
		assertEquals(0.0, java.util.Arrays.stream(result.audio()).map(Math::abs).max().orElse(0.0), 1e-12);
	}

	@Test
	void sMeterUsesSixDbPerUnitAndDifferentVhfReference() {
		SMeter hfS9 = SMeter.of(-73.0, false);
		assertEquals(9.0, hfS9.sUnits(), 1e-9);
		assertEquals("S9+6", SMeter.of(-67.0, false).display());
		assertEquals(9.0, SMeter.of(-93.0, true).sUnits(), 1e-9);
		assertEquals(-174.0 + 10.0 * Math.log10(12500.0) + 10.0, RfMath.thermalNoiseDbm(12500.0, 10.0), 1e-9);
	}

	@Test
	void awgnHasRequestedMeanPower() {
		Complex[] samples = new Complex[100000];
		for (int i = 0; i < samples.length; i++) {
			samples[i] = Complex.ZERO;
		}
		Awgn.add(samples, 0.01, 42L);
		double power = 0.0;
		for (Complex sample : samples) {
			power += sample.absSq();
		}
		assertEquals(0.01, power / samples.length, 0.0003);
	}

	@Test
	void complexLowPassAttenuatesAsMagnitudeSays() {
		ComplexLowPass filter = new ComplexLowPass(7500.0, SR, 3);
		double measured = 20.0 * Math.log10(filter.magnitudeAt(0.0));
		assertEquals(0.0, measured, 1e-9);
		assertTrue(filter.magnitudeAt(10000.0) < filter.magnitudeAt(5000.0));
	}
}
