package skyfield.fabric.client;

import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import skyfield.fabric.SkyfieldMod;
import skyfield.fabric.SkyfieldPackets;

/**
 * Generic renderer for a RadioDefinition's PanelSpec. The handheld archetype
 * gets a compact LCD panel; base/mobile use a larger panel. Radio-specific
 * layout comes from the payload, not from radio-id conditionals in the UI.
 */
final class TransceiverScreen extends Screen {
	private JsonObject data;
	private String lastJson;
	private int left;
	private int top;
	private int w;
	private int h;
	private EditBox frequencyBox;

	TransceiverScreen(JsonObject data) {
		super(Component.literal(data.has("model") ? data.get("model").getAsString() : "Skyfield™ F1-111"));
		this.data = data;
		this.lastJson = data.toString();
	}

	@Override
	protected void init() {
		this.clearWidgets();
		String archetype = this.str("archetype");
		boolean handheld = archetype.equals("HANDHELD");
		this.w = Math.min(handheld ? 300 : 380, this.width - 12);
		this.h = Math.min(handheld ? 176 : 184, this.height - 12);
		this.left = (this.width - this.w) / 2;
		this.top = (this.height - this.h) / 2;

		this.addRenderableWidget(
			Button.builder(Component.literal("×"), b -> this.onClose())
				.bounds(this.left + this.w - 22, this.top + 6, 16, 16)
				.build()
		);
		if (this.bool("handheld")) {
			this.addRenderableWidget(
				Button.builder(Component.literal(this.bool("monitoring") ? "停守" : "守听"), b -> this.send("monitor_toggle"))
					.bounds(this.left + this.w - 122, this.top + 6, 44, 16)
					.build()
			);
			this.addRenderableWidget(
				Button.builder(Component.literal("安装"), b -> this.send("open_install"))
					.bounds(this.left + this.w - 74, this.top + 6, 44, 16)
					.build()
			);
		}
		int y = this.top + this.h - 26;
		int gap = 4;
		if (handheld) {
			int inner = this.w - 20;
			int bw = (inner - 3 * gap) / 4;
			int rowA = y - 22;
			String[][] topOps = {{"VFO −", "vfo_down"}, {"VFO +", "vfo_up"}, {"模式", "mode"}, {"功率", "power"}};
			String[][] botOps = {{this.bool("transmitting") ? "停止" : "发射", "ptt"},
				{this.bool("microphoneEnabled") ? "关麦" : "开麦", "mic_toggle"},
				{this.bool("cwKeyed") ? "松键" : "电键", "cw_key"}, {"关闭", "__close"}};
			for (int i = 0; i < 4; i++) {
				final String op = botOps[i][1];
				int bx = this.left + 10 + i * (bw + gap);
				this.button(topOps[i][0], bx, rowA, bw, 18, topOps[i][1]);
				if ("__close".equals(op)) {
					this.addRenderableWidget(Button.builder(Component.literal("关闭"), b -> this.onClose()).bounds(bx, y, bw, 18).build());
				} else {
					this.button(botOps[i][0], bx, y, bw, 18, op);
				}
			}
		} else {
			int closeWidth = 46;
			int controlWidth = Math.max(32, (this.w - 20 - gap * 7 - closeWidth) / 7);
			int x = this.left + 10;
			this.button("VFO −", x, y, controlWidth, 18, "vfo_down");
			x += controlWidth + gap;
			this.button("VFO +", x, y, controlWidth, 18, "vfo_up");
			x += controlWidth + gap;
			this.button("模式", x, y, controlWidth, 18, "mode");
			x += controlWidth + gap;
			this.button("功率", x, y, controlWidth, 18, "power");
			x += controlWidth + gap;
			this.button(this.bool("transmitting") ? "停止" : "发射", x, y, controlWidth, 18, "ptt");
			x += controlWidth + gap;
			this.button(this.bool("microphoneEnabled") ? "关麦" : "开麦", x, y, controlWidth, 18, "mic_toggle");
			x += controlWidth + gap;
			this.button(this.bool("cwKeyed") ? "松键" : "电键", x, y, controlWidth, 18, "cw_key");
			this.addRenderableWidget(
				Button.builder(Component.literal("关闭"), b -> this.onClose())
					.bounds(this.left + this.w - 10 - closeWidth, y, closeWidth, 18)
					.build()
			);
			if (this.bool("duplex")) {
				int rxY = y - 22;
				this.button("RX −", this.left + 10, rxY, 48, 18, "rx_down");
				this.button("RX +", this.left + 62, rxY, 48, 18, "rx_up");
			}
		}
		if (!handheld && !this.bool("duplex")) {
			int boxY = y - 24;
			frequencyBox = new EditBox(this.font, this.left + 10, boxY, 116, 18, Component.literal("频率 MHz"));
			frequencyBox.setMaxLength(12);
			frequencyBox.setValue(String.format(java.util.Locale.ROOT, "%.3f", this.num("frequencyHz") / 1_000_000.0));
			this.addRenderableWidget(frequencyBox);
			EditBox freqRef = frequencyBox;
			this.addRenderableWidget(Button.builder(Component.literal("设定频率"), b -> this.send("set_frequency", freqRef.getValue().trim()))
				.bounds(this.left + 130, boxY, 64, 20).build());
		}
		RadioMic.update(this.data.has("pos") ? this.data.get("pos").getAsLong() : 0L,
			this.bool("transmitting") && this.bool("microphoneEnabled"));
	}

	private void button(String text, int x, int y, int bw, int bh, String op) {
		this.addRenderableWidget(
			Button.builder(Component.literal(text), b -> this.send(op))
				.bounds(x, y, bw, bh)
				.build()
		);
	}

	private void send(String op) {
		long pos = this.data.has("pos") ? this.data.get("pos").getAsLong() : 0L;
		ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(pos, op, ""));
	}
	private void send(String op, String arg) {
		long pos = this.data.has("pos") ? this.data.get("pos").getAsLong() : 0L;
		ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(pos, op, arg));
	}

	@Override
	public void onClose() {
		long pos = this.data.has("pos") ? this.data.get("pos").getAsLong() : 0L;
		// Closing the UI must stop capture even if PTT and the microphone switch
		// were still on. The server keeps the switch state, but no client frames
		// should continue to be sent while the screen is closed.
		RadioMic.update(pos, false);
		QuickPtt.clearActivePos(pos);
		SkyfieldMod.LOGGER.info("TransceiverScreen closed pos={} -> local RadioMic stopped", pos);
		ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(pos, "ui_closed", ""));
		RadioAudio.stop();
		super.onClose();
	}

	@Override
	public void removed() {
		long pos = this.data.has("pos") ? this.data.get("pos").getAsLong() : 0L;
		RadioMic.update(pos, false);
		QuickPtt.clearActivePos(pos);
		super.removed();
	}

	void update(JsonObject next) {
		String json = next.toString();
		if (json.equals(this.lastJson)) {
			return;
		}
		String prevKey = controlStateKey(this.data);
		this.data = next;
		this.lastJson = json;
		if (!prevKey.equals(controlStateKey(next))) {
			PanelEdits.reinitPreservingEdits(this, this::init);
		} else if (this.frequencyBox != null && !this.frequencyBox.isFocused()) {
			// Keep unfocused frequency box in sync when VFO buttons change frequency elsewhere.
			double newFreqHz = this.num("frequencyHz");
			if (Math.abs(numFromBox(this.frequencyBox.getValue()) - newFreqHz) > 1.0) {
				this.frequencyBox.setValue(String.format(java.util.Locale.ROOT, "%.3f", newFreqHz / 1_000_000.0));
			}
		}
	}

	private static String controlStateKey(JsonObject d) {
		StringBuilder sb = new StringBuilder();
		for (String k : new String[]{"transmitting", "microphoneEnabled", "cwKeyed", "monitoring", "duplex", "handheld"}) {
			sb.append(d.has(k) ? d.get(k).getAsString() : "").append('|');
		}
		return sb.toString();
	}

	private static double numFromBox(String s) {
		try { return Double.parseDouble(s.trim()) * 1_000_000.0; } catch (Exception e) { return -1.0; }
	}

	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		if ((event.key() == 257 || event.key() == 335) && this.frequencyBox != null && this.frequencyBox.isFocused()) {
			this.send("set_frequency", this.frequencyBox.getValue().trim());
			this.frequencyBox.setFocused(false);
			return true;
		}
		return super.keyPressed(event);
	}

	private String str(String key) {
		return this.data.has(key) ? this.data.get(key).getAsString() : "";
	}

	private double num(String key) {
		return this.data.has(key) ? this.data.get(key).getAsDouble() : 0.0;
	}

	private boolean bool(String key) {
		return this.data.has(key) && this.data.get(key).getAsBoolean();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		g.fill(0, 0, this.width, this.height, 0xC0000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		boolean handheld = this.str("archetype").equals("HANDHELD");
		int body = handheld ? 0xFF202820 : 0xFF1A2633;
		g.fill(this.left, this.top, this.left + this.w, this.top + this.h, 0xFF0A0F14);
		g.fill(this.left + 4, this.top + 4, this.left + this.w - 4, this.top + this.h - 4, body);
		this.text(g, this.getTitle().getString(), 10, 11, 0xFFE8EEF2);

		int lcdTop = this.top + 27;
		int lcdHeight = Math.max(38, (int)this.num("rows") * 13 + 12);
		g.fill(this.left + 10, lcdTop, this.left + this.w - 10, lcdTop + lcdHeight, handheld ? 0xFF9DBD83 : 0xFF0E1820);
		int lcdColor = handheld ? 0xFF17220F : 0xFF6FD1A8;
		String frequencyLine = this.bool("duplex")
			? "TX " + this.str("frequencyText") + "  " + this.str("rxFrequencyText") + "  " + this.str("mode")
			: this.str("frequencyText") + "  " + this.str("mode");
		this.text(g, frequencyLine, 16, 32, lcdColor);
		this.text(
			g,
			String.format(java.util.Locale.ROOT, "%.0f W   %d / %d E", this.num("power"), (long)this.num("energy"), (long)this.num("capacity")),
			16,
			46,
			lcdColor
		);
		int statusY = lcdTop + lcdHeight + 2;
		this.text(g, this.str("status"), 12, statusY - this.top, this.data.has("allowed") && this.data.get("allowed").getAsBoolean() ? 0xFF6FD1A8 : 0xFFFFC857);
		int detailY = statusY - this.top + 13;
		if (this.data.has("antennaConnected") && this.data.get("antennaConnected").getAsBoolean()) {
			this.text(g, String.format(java.util.Locale.ROOT, "馈线损耗 %.2f dB · 天线端 %.2f W",
				this.num("feedlineLossDb"), this.num("effectivePowerWatts")), 12, detailY, 0xFF9FB3C8);
			detailY += 13;
		}
		String signal;
		if (this.data.has("hasSignal") && this.data.get("hasSignal").getAsBoolean()) {
			signal = String.format(java.util.Locale.ROOT, "信号 %.1f dBm · %s · SNR %.1f dB · %s",
				this.num("signalDbm"), this.str("sMeterText"), this.num("snrDb"),
				this.bool("squelched") ? "静噪抑制" : "静噪开放");
		} else {
			signal = "接收：无信号";
		}
		this.text(g, signal, 12, detailY, 0xFF9FB3C8);
		super.extractRenderState(g, mouseX, mouseY, delta);
	}

	private void text(GuiGraphicsExtractor g, String text, int x, int y, int color) {
		g.text(this.font, this.font.plainSubstrByWidth(text, this.w - x - 8), this.left + x, this.top + y, color, false);
	}
}
