package skyfield.fabric.client;

import com.google.gson.JsonObject;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import skyfield.fabric.SkyfieldPackets;

/** Compact GUI for A-GP-144 / A-GP-185 radial droop angle with automatic hub lift readouts. */
final class GpAngleScreen extends Screen {
	private JsonObject data;
	private String lastJson;
	private int left, top, w, h, btnH;
	private double ky = 1.0;
	private EditBox droopBox;

	GpAngleScreen(JsonObject data) {
		super(Component.literal(data.has("title") ? data.get("title").getAsString() : "地网下垂角控制"));
		this.data = data;
		this.lastJson = data.toString();
	}

	@Override
	protected void init() {
		String focusedDroop = droopBox != null && droopBox.isFocused() ? droopBox.getValue() : null;
		this.clearWidgets();
		int availW = Math.max(220, this.width - 16);
		int availH = Math.max(180, this.height - 16);
		this.w = Math.min(360, availW);
		this.h = Math.min(200, availH);
		this.ky = Math.min(1.0, availH / 200.0);
		this.btnH = Math.max(13, (int)Math.round(18 * ky));
		this.left = Math.max(0, (this.width - w) / 2);
		this.top = Math.max(2, (this.height - h) / 2);
		if (this.top + this.h > this.height - 2) this.top = Math.max(0, this.height - 2 - this.h);

		int innerW = w - 24;
		this.addRenderableWidget(Button.builder(Component.literal("×"), b -> this.onClose())
			.bounds(left + w - 24, y(3), 18, Math.max(14, btnH)).build());

		int gap = w < 280 ? 3 : 5;
		// 6 equal columns: -step, +step, and 4 model presets.
		double step = n("stepDeg") > 0 ? n("stepDeg") : 5.0;
		double[] presets = {15, 25, 45, 70};
		if (data.has("presets") && data.get("presets").isJsonArray()) {
			var arr = data.getAsJsonArray("presets");
			for (int i = 0; i < 4 && i < arr.size(); i++) presets[i] = arr.get(i).getAsDouble();
		}
		int bw6 = (innerW - 5 * gap) / 6;
		String[] labels6 = {"−" + fmtDeg(step) + "°", "+" + fmtDeg(step) + "°",
			fmtDeg(presets[0]) + "°", fmtDeg(presets[1]) + "°", fmtDeg(presets[2]) + "°", fmtDeg(presets[3]) + "°"};
		String[][] ops6 = {{"gp_droop_down", ""}, {"gp_droop_up", ""},
			{"gp_preset", String.valueOf(presets[0])}, {"gp_preset", String.valueOf(presets[1])},
			{"gp_preset", String.valueOf(presets[2])}, {"gp_preset", String.valueOf(presets[3])}};
		for (int i = 0; i < 6; i++) {
			String op = ops6[i][0], arg = ops6[i][1];
			this.addRenderableWidget(Button.builder(Component.literal(labels6[i]), b -> send(op, arg))
				.bounds(left + 12 + i * (bw6 + gap), y(110), bw6, btnH).build());
		}

		int boxW = Math.min(72, innerW / 3);
		droopBox = new EditBox(this.font, left + 12, y(144), boxW, btnH + 2, Component.literal("下垂角"));
		droopBox.setMaxLength(6);
		droopBox.setValue(focusedDroop != null ? focusedDroop : fmtDeg(n("droopDeg")));
		this.addRenderableWidget(droopBox);
		EditBox droopRef = droopBox;
		this.addRenderableWidget(Button.builder(Component.literal("设定下垂角"), b -> send("gp_droop_set", droopRef.getValue().trim()))
			.bounds(left + 12 + boxW + 6, y(144), Math.min(90, innerW - boxW - 6), btnH).build());

		// Bottom row: reset, refresh, close in 3 equal slots.
		int bw3 = (innerW - 2 * gap) / 3;
		double defaultDeg = data.has("defaultDeg") ? n("defaultDeg") : 45.0;
		this.addRenderableWidget(Button.builder(Component.literal("默认 " + fmtDeg(defaultDeg) + "°"), b -> send("gp_reset", ""))
			.bounds(left + 12, y(170), bw3, btnH).build());
		this.addRenderableWidget(Button.builder(Component.literal("刷新读数"), b -> send("gp_refresh", ""))
			.bounds(left + 12 + bw3 + gap, y(170), bw3, btnH).build());
		this.addRenderableWidget(Button.builder(Component.literal("关闭"), b -> this.onClose())
			.bounds(left + 12 + 2 * (bw3 + gap), y(170), bw3, btnH).build());
	}

	private int y(int designY) { return top + (int)Math.round(designY * ky); }

	private void send(String op, String arg) {
		ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(this.data.get("pos").getAsLong(), op, arg));
	}

	void update(JsonObject next) {
		String json = next.toString();
		if (json.equals(this.lastJson)) return;
		this.data = next;
		this.lastJson = json;
		// Only droop value is in a box; keep in-progress edits via PanelEdits.
		PanelEdits.reinitPreservingEdits(this, this::init);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == 257 || event.key() == 335) {
			if (droopBox != null && droopBox.isFocused()) {
				send("gp_droop_set", droopBox.getValue().trim());
				droopBox.setFocused(false);
				return true;
			}
		}
		return super.keyPressed(event);
	}

	private double n(String key) { return data.has(key) ? data.get(key).getAsDouble() : 0.0; }
	private String str(String key) { return data.has(key) ? data.get(key).getAsString() : ""; }

	private static String fmtDeg(double v) {
		if (Math.abs(v - Math.rint(v)) < 1.0e-6) return String.valueOf((long) Math.rint(v));
		return String.format(Locale.ROOT, "%.1f", v);
	}

	String debugBounds() {
		boolean fits = left >= 0 && top >= 0 && left + w <= width && top + h <= height;
		return String.format(Locale.ROOT, "left=%d,top=%d,w=%d,h=%d,screenW=%d,screenH=%d,fits=%b", left, top, w, h, width, height, fits);
	}

	@Override public boolean isPauseScreen() { return false; }
	@Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float d) { g.fill(0, 0, width, height, 0xC0000000); }

	@Override public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float d) {
		g.fill(left, top, left + w, top + h, 0xFF0A0F14);
		g.fill(left + 3, top + 3, left + w - 3, top + h - 3, 0xFF1A2633);
		g.text(font, this.getTitle().getString(), left + 12, y(7), 0xFFE8EEF2, false);

		int x = left + 12;
		int maxW = w - 24;
		g.fill(left + 10, y(24), left + w - 10, y(105), 0xFF071115);
		g.text(font, font.plainSubstrByWidth(str("modelName"), maxW - 8), x, y(28), 0xFF9FB3C8, false);
		double minDeg = data.has("minDeg") ? n("minDeg") : 15.0;
		double maxDeg = data.has("maxDeg") ? n("maxDeg") : 75.0;
		g.text(font, String.format(Locale.ROOT, "地网下垂角 %s°（%s–%s°）",
			fmtDeg(n("droopDeg")), fmtDeg(minDeg), fmtDeg(maxDeg)), x, y(40), 0xFF6FD1A8, false);
		g.text(font, font.plainSubstrByWidth(String.format(Locale.ROOT,
			"汇聚节高度 %.3f m · 上移抬升 +%.1f cm", n("hubHeightMeters"), n("liftMeters") * 100.0), maxW - 8),
			x, y(53), 0xFFE8EEF2, false);
		g.text(font, font.plainSubstrByWidth(String.format(Locale.ROOT,
			"地网末端离地 %.3f m（默认 %.3f m，不低于默认）", n("tipHeightMeters"), n("defaultTipHeightMeters")), maxW - 8),
			x, y(66), 0xFF6FD1A8, false);
		String freqLabel = data.has("swrFreqLabel") ? data.get("swrFreqLabel").getAsString() : "145.5 MHz";
		g.text(font, font.plainSubstrByWidth(String.format(Locale.ROOT,
			"SWR %s %.2f · 全段 %.2f–%.2f · 增益 %.2f dBi", freqLabel, n("swr1455"), n("swrMin"), n("swrMax"), n("maxGain")), maxW - 8),
			x, y(79), 0xFFE8EEF2, false);
		g.text(font, font.plainSubstrByWidth("角度越大汇聚节越高，防止下垂地网插地", maxW - 8), x, y(93), 0xFF9FB3C8, false);

		g.text(font, String.format(Locale.ROOT, "输入下垂角（%s–%s，回车应用）", fmtDeg(minDeg), fmtDeg(maxDeg)), x, y(131), 0xFF9FB3C8, false);
		super.extractRenderState(g, mx, my, d);
	}
}
