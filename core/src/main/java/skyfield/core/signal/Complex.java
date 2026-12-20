package skyfield.core.signal;

/**
 * Immutable complex value used by the baseband/DSP core. This class has no
 * Minecraft dependency and is unit-testable on a plain JVM.
 */
public record Complex(double re, double im) {
	public static final Complex ZERO = new Complex(0.0, 0.0);
	public static final Complex ONE = new Complex(1.0, 0.0);

	public Complex add(Complex other) {
		return new Complex(this.re + other.re, this.im + other.im);
	}

	public Complex subtract(Complex other) {
		return new Complex(this.re - other.re, this.im - other.im);
	}

	public Complex multiply(Complex other) {
		return new Complex(
			this.re * other.re - this.im * other.im,
			this.re * other.im + this.im * other.re
		);
	}

	public Complex scale(double factor) {
		return new Complex(this.re * factor, this.im * factor);
	}

	public double phase() {
		return Math.atan2(this.im, this.re);
	}

	public Complex conjugate() {
		return new Complex(this.re, -this.im);
	}

	public double absSq() {
		return this.re * this.re + this.im * this.im;
	}

	public double abs() {
		return Math.hypot(this.re, this.im);
	}

	public static Complex expJ(double radians) {
		return new Complex(Math.cos(radians), Math.sin(radians));
	}
}
