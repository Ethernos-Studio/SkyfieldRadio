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

/** BC-7030 automatic CW beacon control panel. */
final class BeaconScreen extends Screen {
	private JsonObject data;
	private String lastJson;
	private int left, top, w = 360, h = 196;
	private EditBox callsignBox, wpmBox;
	private int refreshTicks;

	BeaconScreen(JsonObject data) {
		super(Component.literal("Skyfield™ BC-7030 CW 信标激励器"));
		this.data = data;
		this.lastJson = data.toString();
	}

	@Override
	protected void init() {
		this.clearWidgets();
		this.w = Math.min(360, this.width - 12);
		this.h = Math.min(196, this.height - 12);
		this.left = (this.width - this.w) / 2;
		this.top = (this.height - this.h) / 2;
		this.addRenderableWidget(Button.builder(Component.literal("×"), b -> this.onClose())
			.bounds(this.left + this.w - 22, this.top + 6, 16, 16).build());
		int cx = this.left + 12;
		callsignBox = new EditBox(this.font, cx, this.top + 82, 104, 18, Component.literal("呼号"));
		callsignBox.setMaxLength(12);
		callsignBox.setValue(this.str("callsign"));
		this.addRenderableWidget(callsignBox);
		this.button("应用呼号", cx + 108, this.top + 81, 54, 20, "beacon_callsign", () -> callsignBox.getValue());
		wpmBox = new EditBox(this.font, cx + 184, this.top + 82, 38, 18, Component.literal("WPM"));
		wpmBox.setMaxLength(2);
		wpmBox.setValue(Integer.toString((int)this.num("wpm")));
		this.addRenderableWidget(wpmBox);
		this.button("应用速度", cx + 226, this.top + 81, 54, 20, "beacon_wpm", () -> wpmBox.getValue());
		this.button("−5 WPM", cx + 184, this.top + 106, 48, 18, "beacon_wpm", () -> Integer.toString(Math.max(5, (int)this.num("wpm") - 5)));
		this.button("+5 WPM", cx + 236, this.top + 106, 48, 18, "beacon_wpm", () -> Integer.toString(Math.min(40, (int)this.num("wpm") + 5)));
		this.addRenderableWidget(Button.builder(Component.literal(this.bool("enabled") ? "停止发报" : "开始发报"),
				b -> this.send("beacon_toggle", ""))
			.bounds(cx, this.top + this.h - 30, 118, 20).build());
		this.addRenderableWidget(Button.builder(Component.literal("关闭"), b -> this.onClose())
			.bounds(this.left + this.w - 52, this.top + this.h - 30, 42, 20).build());
	}

	private void button(String label, int x, int y, int bw, int bh, String op, java.util.function.Supplier<String> arg) {
		this.addRenderableWidget(Button.builder(Component.literal(label), b -> this.send(op, arg.get())).bounds(x, y, bw, bh).build());
	}

	private void send(String op, String arg) {
		long pos = this.data.has("pos") ? this.data.get("pos").getAsLong() : 0L;
		ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(pos, op, arg));
	}

	@Override public void tick() {
		super.tick();
		if (++refreshTicks % 6 == 0) send("beacon_refresh", "");
	}
	@Override public boolean isPauseScreen() { return false; }
	@Override public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		g.fill(0, 0, this.width, this.height, 0xC0000000);
	}
	@Override public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		g.fill(this.left, this.top, this.left + this.w, this.top + this.h, 0xFF090D12);
		g.fill(this.left + 4, this.top + 4, this.left + this.w - 4, this.top + this.h - 4, 0xFF18222D);
		g.text(this.font, this.getTitle().getString(), this.left + 10, this.top + 10, 0xFFE8EEF2, false);
		int x = this.left + 12, y = this.top + 32;
		g.fill(this.left + 10, this.top + 28, this.left + this.w - 10, this.top + 68, 0xFF071115);
		g.text(this.font, "频率  " + this.str("frequencyText") + "   ·   7.030 MHz 固定", x, y, 0xFF6FD1A8, false);
		g.text(this.font, (this.bool("enabled") ? "● 发射中" : "○ 已停止") + "    " + (this.bool("keyingNow") ? "键 控 中" : "间 隔"),
			x, y + 18, this.bool("enabled") ? (this.bool("keyingNow") ? 0xFFFFC857 : 0xFF6FD1A8) : 0xFF9FB3C8, false);
		g.text(this.font, "呼号", x, y + 48, 0xFF9FB3C8, false);
		g.text(this.font, "速度 (5–40 WPM)", x + 184, y + 48, 0xFF9FB3C8, false);
		g.text(this.font, "当前报文:  " + this.str("message"), x, y + 112, 0xFFD6E4F3, false);
		g.text(this.font, "标准 CQ 信标：点 60 ms@20WPM，自动循环；5 W 低功率，接入真实 HF 传播。", x, y + 128, 0xFF7F93A6, false);
		super.extractRenderState(g, mouseX, mouseY, delta);
	}
	void update(JsonObject next) {
		String json = next.toString();
		if (json.equals(this.lastJson)) return;
		this.data = next; this.lastJson = json; this.init();
	}
	private String str(String key) { return this.data.has(key) ? this.data.get(key).getAsString() : ""; }
	private double num(String key) { return this.data.has(key) ? this.data.get(key).getAsDouble() : 0.0; }
	private boolean bool(String key) { return this.data.has(key) && this.data.get(key).getAsBoolean(); }
}
