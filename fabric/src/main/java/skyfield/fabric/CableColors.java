package skyfield.fabric;

/** Shared cable line colors: type picks the hue, length picks the shade. */
public final class CableColors {
	public enum Type {
		POWER(0xE28A3E),
		COAX(0x5F9BE1),
		AUDIO(0x54CDA0),
		CONTROL(0xE6C84F);

		private final int rgb;

		Type(int rgb) {
			this.rgb = rgb;
		}
	}

	private static final int[] LENGTHS = {2, 5, 10, 20, 50};
	private static final double[] SHADES = {1.28, 1.14, 1.0, 0.84, 0.68};

	private CableColors() {
	}

	public static int lineColor(Type type, int metres) {
		double shade = 0.68;
		for (int i = 0; i < LENGTHS.length; i++) {
			if (metres <= LENGTHS[i]) {
				shade = SHADES[i];
				break;
			}
		}
		int rgb = type.rgb;
		int r = Math.clamp((int)Math.round(((rgb >> 16) & 0xFF) * shade), 0, 255);
		int g = Math.clamp((int)Math.round(((rgb >> 8) & 0xFF) * shade), 0, 255);
		int b = Math.clamp((int)Math.round((rgb & 0xFF) * shade), 0, 255);
		return 0xFF000000 | r << 16 | g << 8 | b;
	}
}
