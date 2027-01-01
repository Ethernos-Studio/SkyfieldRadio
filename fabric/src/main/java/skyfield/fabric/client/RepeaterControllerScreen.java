package skyfield.fabric.client;

import com.google.gson.JsonObject;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import skyfield.fabric.SkyfieldPackets;

final class RepeaterControllerScreen extends Screen {
	private JsonObject data;
	private String lastJson;
	private int left, top, w, h;
	private EditBox callsignBox, rxToneBox, txToneBox;

	RepeaterControllerScreen(JsonObject data) {
		super(Component.literal(data.has("title") ? data.get("title").getAsString() : "Skyfield™ RC-100"));
		this.data = data;
		this.lastJson = data.toString();
	}

	@Override
	protected void init() {
		this.clearWidgets();
		this.w = Math.min(400, this.width - 12);
		this.h = Math.min(232, this.height - 12);
		this.left = (this.width - this.w) / 2;
		this.top = (this.height - this.h) / 2;

		this.addRenderableWidget(Button.builder(Component.literal("×"), b -> this.onClose())
			.bounds(this.left + this.w - 22, this.top + 6, 16, 16).build());

		// RX CTCSS row (y = top + 93)
		this.rxToneBox = new EditBox(this.font, this.left + 44, this.top + 93, 50, 18, Component.literal("接收CTCSS"));
		this.rxToneBox.setMaxLength(8);
		this.rxToneBox.setValue(toneBoxText(num("rxCtcssHz")));
		this.addRenderableWidget(this.rxToneBox);
		this.addRenderableWidget(Button.builder(Component.literal("<"), b -> send("rc_ctcss_rx_step", "-1"))
			.bounds(this.left + 98, this.top + 93, 20, 18).build());
		this.addRenderableWidget(Button.builder(Component.literal(">"), b -> send("rc_ctcss_rx_step", "1"))
			.bounds(this.left + 120, this.top + 93, 20, 18).build());
		this.addRenderableWidget(Button.builder(Component.literal("应用"), b -> applyToneBox(true))
			.bounds(this.left + 144, this.top + 93, 36, 18).build());

		// TX CTCSS row (y = top + 115)
		this.txToneBox = new EditBox(this.font, this.left + 44, this.top + 115, 50, 18, Component.literal("发射CTCSS"));
		this.txToneBox.setMaxLength(8);
		this.txToneBox.setValue(toneBoxText(num("txCtcssHz")));
		this.addRenderableWidget(this.txToneBox);
		this.addRenderableWidget(Button.builder(Component.literal("<"), b -> send("rc_ctcss_tx_step", "-1"))
			.bounds(this.left + 98, this.top + 115, 20, 18).build());
		this.addRenderableWidget(Button.builder(Component.literal(">"), b -> send("rc_ctcss_tx_step", "1"))
			.bounds(this.left + 120, this.top + 115, 20, 18).build());
		this.addRenderableWidget(Button.builder(Component.literal("应用"), b -> applyToneBox(false))
			.bounds(this.left + 144, this.top + 115, 36, 18).build());

		// Callsign row
		int csY = this.top + this.h - 50;
		this.callsignBox = new EditBox(this.font, this.left + 58, csY, 100, 18, Component.literal("台标呼号"));
		this.callsignBox.setMaxLength(20);
		this.callsignBox.setValue(this.str("callsign"));
		this.addRenderableWidget(this.callsignBox);
		this.addRenderableWidget(Button.builder(Component.literal("保存呼号"), b -> this.saveCallsign())
			.bounds(this.left + 164, csY, 66, 18).build());

		// Bottom action row
		int y = this.top + this.h - 26;
		this.addRenderableWidget(Button.builder(Component.literal(this.data.has("enabled") && this.data.get("enabled").getAsBoolean() ? "关闭转发" : "开启转发"),
			b -> this.send("rc_toggle")).bounds(this.left + 12, y, 88, 18).build());
		this.addRenderableWidget(Button.builder(Component.literal("立即台标"), b -> this.send("rc_ident"))
			.bounds(this.left + 106, y, 80, 18).build());
		this.addRenderableWidget(Button.builder(Component.literal("刷新"), b -> this.send("rc_refresh"))
			.bounds(this.left + this.w - 62, y, 50, 18).build());
	}

	private void send(String op) { send(op, ""); }

	private void send(String op, String arg) {
		long pos = this.data.has("pos") ? this.data.get("pos").getAsLong() : 0L;
		ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(pos, op, arg));
	}

	private void saveCallsign() {
		send("rc_callsign", this.callsignBox.getValue().trim());
	}

	private void applyToneBox(boolean rx) {
		EditBox box = rx ? rxToneBox : txToneBox;
		String t = box.getValue().trim().toLowerCase(Locale.ROOT);
		String arg;
		if (t.isEmpty() || t.equals("0") || t.equals("off") || t.equals("关")) {
			arg = "0";
		} else {
			try {
				double v = Double.parseDouble(t);
				arg = String.format(Locale.ROOT, "%.1f", v);
			} catch (NumberFormatException ex) {
				return;
			}
		}
		box.setFocused(false);
		send(rx ? "rc_ctcss_rx" : "rc_ctcss_tx", arg);
	}

	private static String toneBoxText(double hz) {
		return hz <= 0.0 ? "OFF" : String.format(Locale.ROOT, "%.1f", hz);
	}

	void update(JsonObject next) {
		if (next.toString().equals(this.lastJson)) return;
		String prevEnabled = str("enabled");
		this.data = next;
		this.lastJson = next.toString();
		if (!prevEnabled.equals(str("enabled"))) {
			PanelEdits.reinitPreservingEdits(this, this::init);
			return;
		}
		if (rxToneBox != null && !rxToneBox.isFocused()) rxToneBox.setValue(toneBoxText(num("rxCtcssHz")));
		if (txToneBox != null && !txToneBox.isFocused()) txToneBox.setValue(toneBoxText(num("txCtcssHz")));
	}

	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		if (event.key() == 257 || event.key() == 335) {
			if (this.callsignBox != null && this.callsignBox.isFocused()) {
				this.saveCallsign();
				this.callsignBox.setFocused(false);
				return true;
			}
			if (this.rxToneBox != null && this.rxToneBox.isFocused()) { applyToneBox(true); return true; }
			if (this.txToneBox != null && this.txToneBox.isFocused()) { applyToneBox(false); return true; }
		}
		return super.keyPressed(event);
	}

	private double num(String key) {
		return this.data.has(key) ? this.data.get(key).getAsDouble() : 0.0;
	}

	private String str(String key) {
		return this.data.has(key) ? this.data.get(key).getAsString() : "--";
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
		g.fill(this.left, this.top, this.left + this.w, this.top + this.h, 0xFF0A0F14);
		g.fill(this.left + 4, this.top + 4, this.left + this.w - 4, this.top + this.h - 4, 0xFF1A2633);
		g.text(this.font, this.getTitle().getString(), this.left + 10, this.top + 10, 0xFFE8EEF2, false);
		long energy = (long)this.num("energy"), capacity = (long)this.num("capacity");
		int barLeft = this.left + 12, barRight = this.left + this.w - 12, barTop = this.top + 25;
		g.fill(barLeft, barTop, barRight, barTop + 8, 0xFF0B141A);
		if (capacity > 0L) {
			int used = (int)((barRight - barLeft) * Math.max(0.0, Math.min(1.0, (double)energy / capacity)));
			g.fill(barLeft, barTop, barLeft + used, barTop + 8, 0xFF63C7A2);
		}
		g.text(this.font, String.format(Locale.ROOT, "%d / %d E · %d E/t", energy, capacity, (long)this.num("energyPerTick")), barLeft, this.top + 37, 0xFFE8EEF2, false);
		g.text(this.font, font.plainSubstrByWidth("状态：" + this.str("state") + " · " + this.str("modeText") + " · 转发：" + (this.data.has("enabled") && this.data.get("enabled").getAsBoolean() ? "开" : "关"), this.w - 24), barLeft, this.top + 51, 0xFF6FD1A8, false);

		g.text(this.font, "CTCSS 亚音频（67.0–254.1 Hz，OFF/0 关闭）", barLeft, this.top + 75, 0xFF6FD1A8, false);
		g.text(this.font, "接收", barLeft, this.top + 98, 0xFFE8EEF2, false);
		g.text(this.font, "发射", barLeft, this.top + 120, 0xFFE8EEF2, false);

		double rxHz = num("rxCtcssHz"), txHz = num("txCtcssHz");
		String rxInfo = rxHz <= 0.0 ? "未启用（任意信号开台）"
			: (bool("rxToneOk") ? "● 已检测到匹配亚音频" : "○ 等待亚音频开台");
		int rxCol = rxHz <= 0.0 ? 0xFF9FB3C8 : (bool("rxToneOk") ? 0xFF63C7A2 : 0xFFFFB74D);
		g.text(this.font, font.plainSubstrByWidth(rxInfo, this.w - 198), this.left + 188, this.top + 98, rxCol, false);
		String txInfo = txHz <= 0.0 ? "转发时不叠加亚音频" : "转发时持续叠加发射音";
		g.text(this.font, font.plainSubstrByWidth(txInfo, this.w - 198), this.left + 188, this.top + 120, txHz <= 0.0 ? 0xFF9FB3C8 : 0xFF6FD1A8, false);

		g.text(this.font, font.plainSubstrByWidth("开启接收亚音频后：仅带匹配亚音频的信号才触发转发与 DTMF 控制。", this.w - 24), barLeft, this.top + 138, 0xFF9FB3C8, false);
		g.text(this.font, font.plainSubstrByWidth("TX " + this.str("txFrequencyText") + " · RX " + this.str("rxFrequencyText") + " · 半双工同频自动存储转发，全双工实时转发", this.w - 24), barLeft, this.top + 151, 0xFF9FB3C8, false);
		g.text(this.font, "台标呼号", barLeft, this.top + this.h - 45, 0xFF9FB3C8, false);

		super.extractRenderState(g, mouseX, mouseY, delta);
	}

	private boolean bool(String key) {
		return this.data.has(key) && this.data.get(key).getAsBoolean();
	}
}
