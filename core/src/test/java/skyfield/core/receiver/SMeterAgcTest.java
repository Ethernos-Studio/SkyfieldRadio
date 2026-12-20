package skyfield.core.receiver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SMeterAgcTest {
	@Test
	void attackIsFasterThanRelease() {
		SMeterAgc meter = new SMeterAgc();
		assertEquals(-80.0, meter.update(-80.0), 1.0e-9);
		double attack = meter.update(-40.0);
		double release = meter.update(-80.0);
		assertTrue(attack > -80.0 && release > -80.0);
		assertTrue(attack > -80.0 && attack < -40.0);
		assertTrue(attack - (-80.0) > attack - release, "upward attack must be faster than downward release");
		assertTrue(release < attack && release > -80.0);
	}

	@Test
	void resetMakesNextReadingImmediate() {
		SMeterAgc meter = new SMeterAgc();
		meter.update(-90.0);
		meter.reset();
		assertEquals(-50.0, meter.update(-50.0), 0.0);
	}
}
