package skyfield.rig;

/**
 * Single source of truth for transmit validation. Every refusal carries a
 * reason and measured/limit values; UI and servers must both call this class.
 */
public final class TxRules {
	/**
	 * Above this the PA is hard-cut; below it a mismatch is allowed and the
	 * transmitter folds output back via RfMath.swrFoldbackFactor. 1.5 remains
	 * the point where foldback starts, not a transmit veto.
	 */
	public static final double HF_MAX_SWR = 5.0;
	public static final long HF_UPPER_LIMIT_HZ = 30_000_000L;

	private TxRules() {
	}

	public static TxEvaluation evaluate(TxRequest request) {
		RadioDefinition radio = request.radio();
		if (radio == null) {
			throw new IllegalArgumentException("radio is required");
		}
		if (request.frequencyHz() <= 0 || radio.bands().stream().noneMatch(b -> b.contains(request.frequencyHz()))) {
			return TxEvaluation.fail(
				TxEvaluation.Code.FREQUENCY_NOT_ALLOWED,
				String.format("频率 %.3f MHz 不在该机型的允许波段内", request.frequencyHz() / 1_000_000.0),
				request.frequencyHz(),
				radio.bands().stream().mapToLong(Band::highHz).max().orElse(0L)
			);
		}
		if (request.mode() == null || !radio.modes().contains(request.mode())) {
			return TxEvaluation.fail(
				TxEvaluation.Code.MODE_NOT_ALLOWED,
				"该机型不支持此模式",
				0.0,
				radio.modes().size()
			);
		}
		if (!(request.powerWatts() > 0.0) || request.powerWatts() > radio.maxPowerWatts() + 1e-9) {
			return TxEvaluation.fail(
				TxEvaluation.Code.POWER_TOO_HIGH,
				"发射功率超过机型上限",
				request.powerWatts(),
				radio.maxPowerWatts()
			);
		}
		if (!request.antennaConnected()) {
			return TxEvaluation.fail(TxEvaluation.Code.NO_ANTENNA, "没有连接天线", 0.0, 1.0);
		}
		boolean hf = request.frequencyHz() <= HF_UPPER_LIMIT_HZ;
		if (hf && request.swr() > HF_MAX_SWR && !request.tunerMatched()) {
			return TxEvaluation.fail(
				TxEvaluation.Code.SWR_TOO_HIGH,
				String.format("HF SWR %.2f 超过 %.2f，且天调未匹配", request.swr(), HF_MAX_SWR),
				request.swr(),
				HF_MAX_SWR
			);
		}
		double efficiency = request.paEfficiency();
		if (!(efficiency > 0.0)) {
			efficiency = 0.5;
		}
		double requiredInput = request.powerWatts() / efficiency;
		if (request.availableInputWatts() + 1e-9 < requiredInput) {
			return TxEvaluation.fail(
				TxEvaluation.Code.NO_POWER,
				"供电不足",
				requiredInput,
				request.availableInputWatts()
			);
		}
		return TxEvaluation.ok(String.format("可发射 · %.1f W · %s · %.3f MHz", request.powerWatts(), request.mode(), request.frequencyHz() / 1_000_000.0));
	}
}
