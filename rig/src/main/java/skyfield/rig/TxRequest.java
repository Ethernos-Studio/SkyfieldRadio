package skyfield.rig;

/**
 * Snapshot used for transmit validation. All values are measured at the moment
 * of the check; no UI code decides whether transmission is allowed.
 */
public record TxRequest(
	RadioDefinition radio,
	long frequencyHz,
	Mode mode,
	double powerWatts,
	boolean antennaConnected,
	double swr,
	boolean tunerMatched,
	double availableInputWatts,
	double paEfficiency
) {
}
