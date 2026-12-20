package skyfield.rig;

/**
 * Structured result of {@link TxRules#evaluate(TxRequest)}. On failure
 * measured/limit carry the numbers the UI should show next to the reason.
 */
public record TxEvaluation(boolean allowed, Code code, String message, double measured, double limit) {
	public enum Code {
		OK,
		FREQUENCY_NOT_ALLOWED,
		MODE_NOT_ALLOWED,
		POWER_TOO_HIGH,
		NO_ANTENNA,
		SWR_TOO_HIGH,
		NO_POWER
	}

	public static TxEvaluation ok(String message) {
		return new TxEvaluation(true, Code.OK, message, 0.0, 0.0);
	}

	public static TxEvaluation fail(Code code, String message, double measured, double limit) {
		return new TxEvaluation(false, code, message, measured, limit);
	}
}
