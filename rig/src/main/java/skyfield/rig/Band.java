package skyfield.rig;

public record Band(String name, long lowHz, long highHz) {
	public Band {
		if (lowHz <= 0 || highHz <= lowHz) {
			throw new IllegalArgumentException("invalid band range");
		}
	}

	public boolean contains(long hz) {
		return hz >= this.lowHz && hz <= this.highHz;
	}
}
