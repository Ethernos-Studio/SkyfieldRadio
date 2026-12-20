package skyfield.core.receiver;

import skyfield.core.rf.RfMath;
import skyfield.core.signal.Complex;
import skyfield.core.signal.ComplexLowPass;
import skyfield.core.signal.FmBaseband;
import skyfield.core.spectrum.SpectrumAnalyzer;
import skyfield.core.spectrum.SpectrumFrame;

/**
 * VHF/FM receiver slice: IF selectivity, SNR estimate, hysteresis squelch and
 * FM discrimination. It consumes the same complex baseband that the spectrum
 * analyser will use, so the waterfall and the audio cannot disagree.
 *
 * <p>Noise floor is supplied as the noise power in the demodulated channel
 * after the IF filter. For the first slice this is enough to calibrate squelch;
 * the propagation layer will later derive it from antenna noise and bandwidth.</p>
 */
public final class FmReceiver {
	private final double sampleRate;
	private final double deviationHz;
	private final ComplexLowPass ifFilter;
	private final SquelchGate squelch;
	private final SpectrumAnalyzer spectrum;

	public FmReceiver(double sampleRate, double deviationHz, double ifBandwidthHz, double squelchThresholdDb, double hysteresisDb) {
		this(sampleRate, deviationHz, ifBandwidthHz, squelchThresholdDb, hysteresisDb, 1024);
	}

	public FmReceiver(double sampleRate, double deviationHz, double ifBandwidthHz, double squelchThresholdDb, double hysteresisDb, int fftSize) {
		this.sampleRate = sampleRate;
		this.deviationHz = deviationHz;
		this.ifFilter = new ComplexLowPass(ifBandwidthHz / 2.0, sampleRate, 3);
		this.squelch = new SquelchGate(squelchThresholdDb, hysteresisDb);
		this.spectrum = new SpectrumAnalyzer(sampleRate, fftSize, SpectrumAnalyzer.Window.HANN);
	}

	public Result receive(Complex[] baseband, double noiseFloorDbm) {
		Complex[] filtered = this.ifFilter.process(baseband);
		double totalPower = meanPower(filtered);
		double noisePower = Math.pow(10.0, noiseFloorDbm / 10.0);
		double signalPower = Math.max(0.0, totalPower - noisePower);
		double snrDb = 10.0 * Math.log10(Math.max(signalPower, 1e-300) / Math.max(noisePower, 1e-300));
		boolean open = this.squelch.update(snrDb);
		double[] audio = new double[filtered.length];
		if (open) {
			audio = FmBaseband.discriminate(filtered, this.sampleRate, this.deviationHz);
		}
		return new Result(audio, snrDb, RfMath.complexPowerDbm(totalPower), !open, this.spectrum.analyze(baseband));
	}

	public void reset() {
		this.ifFilter.reset();
		this.squelch.reset();
	}

	private static double meanPower(Complex[] samples) {
		double power = 0.0;
		for (Complex sample : samples) {
			power += sample.absSq();
		}
		return power / Math.max(1, samples.length);
	}

	/**
	 * @param audio         demodulated audio (zero-filled while squelched)
	 * @param snrDb         in-band signal-to-noise ratio after IF filtering
	 * @param signalPowerDbm total filtered power in this project's baseband dBm convention
	 * @param squelched     true when the squelch gate is closed
	 */
	public record Result(double[] audio, double snrDb, double signalPowerDbm, boolean squelched, SpectrumFrame spectrum) {
	}
}
