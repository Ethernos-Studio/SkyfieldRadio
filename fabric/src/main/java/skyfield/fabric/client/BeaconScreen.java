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

/** BC-7030 CW beacon keyer exciter control panel (power + linked transceiver + antenna required). */
final class BeaconScreen extends Screen {
	private JsonObject data;
	private String lastJson;
	private String lastStructure = "";
	private int left, top, w = 400, h = 232, btnH = 19;
	private double ky = 1.0;
	private EditBox callsignBox, wpmBox;
	private int refreshTicks;

	BeaconScreen(JsonObject data) {
		super(Component.literal("Skyfield™ BC-7030 CW 信标激励器"));
		this.data = data;
		this.lastJson = data.toString();
		this.lastStructure = structureOf(data);
	}

	@Override
	protected void init() {
		this.clearWidgets();
		int availW = Math.max(260, this.width - 12);
		int availH = Math.max(200, this.height - 8);
		this.w = Math.min(400, availW);
		this.h = Math.min(232, availH);
		this.ky = Math.min(1.0, this.h / 232.0);
		this.btnH = Math.max(14, (int)Math.round(19 * ky));
		this.left = Math.max(0, (this.width - this.w) / 2);
		this.top = Math.max(2, (this.height - this.h) / 2);

		int x0 = this.left + 12;
		int innerW = this.w - 24;
		this.addRenderableWidget(Button.builder(Component.literal("×"), b -> this.onClose())
			.bounds(this.left + this.w - 22, dy(4), 16, Math.max(14, btnH)).build());

		// Callsign row: label well above the box (no overlap).
		callsignBox = new EditBox(this.font, x0, dy(115), Math.min(140, innerW / 2 - 8), btnH + 1, Component.literal("呼号"));
		callsignBox.setMaxLength(16);
		callsignBox.setValue(this.str("callsign"));
		this.addRenderableWidget(callsignBox);
		EditBox callRef = callsignBox;
		this.addRenderableWidget(Button.builder(Component.literal("应用呼号"), b -> this.send("beacon_callsign", callRef.getValue().trim()))
			.bounds(x0 + Math.min(140, innerW / 2 - 8) + 6, dy(115), Math.min(66, innerW / 4), btnH + 1).build());

		// WPM row.
		wpmBox = new EditBox(this.font, x0, dy(147), 42, btnH + 1, Component.literal("WPM"));
		wpmBox.setMaxLength(3);
		wpmBox.setValue(Integer.toString((int)this.num("wpm")));
		this.addRenderableWidget(wpmBox);
		EditBox wpmRef = wpmBox;
		this.addRenderableWidget(Button.builder(Component.literal("−5"), b -> this.send("beacon_wpm", Integer.toString(Math.max(5, (int)this.num("wpm") - 5))))
			.bounds(x0 + 48, dy(147), 34, btnH + 1).build());
		this.addRenderableWidget(Button.builder(Component.literal("+5"), b -> this.send("beacon_wpm", Integer.toString(Math.min(40, (int)this.num("wpm") + 5))))
			.bounds(x0 + 86, dy(147), 34, btnH + 1).build());
		this.addRenderableWidget(Button.builder(Component.literal("应用速度"), b -> this.send("beacon_wpm", wpmRef.getValue().trim()))
			.bounds(x0 + 124, dy(147), 62, btnH + 1).build());

		// Link / mode / rotate row: three equal columns so text always fits.
		int gap = 5;
		int bw3 = (innerW - 2 * gap) / 3;
		String[] labels = this.bool("linked")
			? new String[]{"电台设为 CW", "断开连接", "旋转 90°"}
			: new String[]{"绑定附近电台", "旋转 90°", "手控线接入"};
		String[] ops = this.bool("linked")
			? new String[]{"beacon_radio_cw", "beacon_unlink", "beacon_rotate"}
			: new String[]{"beacon_link_nearest", "beacon_rotate", ""};
		for (int i = 0; i < 3; i++) {
			String op = ops[i];
			final int col = i;
			Button b = Button.builder(Component.literal(labels[i]), btn -> {
				if (op.isEmpty()) return;
				this.send(op, "");
			}).bounds(x0 + col * (bw3 + gap), dy(170), bw3, btnH).build();
			if (op.isEmpty()) {
				b.active = false;
				b.setMessage(Component.literal("或接控制线"));
			}
			this.addRenderableWidget(b);
		}

		this.addRenderableWidget(Button.builder(Component.literal(this.bool("enabled") ? "停止发报" : "开始发报"),
				b -> this.send("beacon_toggle", ""))
			.bounds(x0, dy(208), Math.min(128, innerW / 2), btnH).build());
		this.addRenderableWidget(Button.builder(Component.literal("关闭"), b -> this.onClose())
			.bounds(this.left + this.w - 12 - 54, dy(208), 54, btnH).build());
	}

	private int dy(int designY) { return this.top + (int)Math.round(designY * this.ky); }

	private static String structureOf(JsonObject d) {
		return (d.has("enabled") && d.get("enabled").getAsBoolean()) + "|"
			+ (d.has("linked") && d.get("linked").getAsBoolean());
	}

	private void send(String op, String arg) {
		long pos = this.data.has("pos") ? this.data.get("pos").getAsLong() : 0L;
		ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(pos, op, arg));
	}

	@Override
	public void tick() {
		super.tick();
		if (++this.refreshTicks % 10 == 0) this.send("beacon_refresh", "");
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == 257 || event.key() == 335) {
			if (this.callsignBox != null && this.callsignBox.isFocused()) {
				this.send("beacon_callsign", this.callsignBox.getValue().trim());
				this.callsignBox.setFocused(false);
				return true;
			}
			if (this.wpmBox != null && this.wpmBox.isFocused()) {
				this.send("beacon_wpm", this.wpmBox.getValue().trim());
				this.wpmBox.setFocused(false);
				return true;
			}
		}
		return super.keyPressed(event);
	}

	@Override public boolean isPauseScreen() { return false; }
	@Override public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		g.fill(0, 0, this.width, this.height, 0xC0000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		int right = this.left + this.w - 4;
		g.fill(this.left, this.top, this.left + this.w, this.top + this.h, 0xFF090D12);
		g.fill(this.left + 4, this.top + 4, right, this.top + this.h - 4, 0xFF18222D);
		g.text(this.font, this.getTitle().getString(), this.left + 12, dy(8), 0xFFE8EEF2, false);

		int maxTextW = this.w - 24;
		g.fill(this.left + 10, dy(24), right - 6, dy(76), 0xFF071115);
		int x = this.left + 14;
		String freqMode = this.bool("linked")
			? "频率 " + this.str("frequencyText") + " · 模式 " + this.str("stationMode")
			: "未接电台（预设参考 " + this.str("frequencyText") + "）";
		g.text(this.font, this.font.plainSubstrByWidth(freqMode, maxTextW - 8), x, dy(28), 0xFF6FD1A8, false);

		boolean operating = this.bool("operating");
		String stateLine = operating
			? String.format(Locale.ROOT, "● 发射中 · 经电台天线输出 %.1f W", this.num("powerWatts"))
			: this.bool("enabled") ? "… 已开启，等待链路" : "○ 已停止";
		g.text(this.font, this.font.plainSubstrByWidth(stateLine, maxTextW - 8), x, dy(42),
			operating ? 0xFFFFC857 : 0xFF9FB3C8, false);

		String blocker = this.str("blocker");
		String sub = !blocker.isEmpty() ? blocker : (operating ? "供电、收发信机、天线链路全部就绪" : "供电、电台与天线链路已就绪，可直接开始");
		g.text(this.font, this.font.plainSubstrByWidth(sub, maxTextW - 8), x, dy(57), blocker.isEmpty() ? 0xFF6FD1A8 : 0xFFFF8A65, false);

		// Energy bar for the keyer exciter itself.
		long energy = (long)this.num("energy"), cap = Math.max(1L, (long)this.num("capacity"));
		int barL = this.left + 12, barR = this.left + this.w - 12;
		g.fill(barL, dy(81), barR, dy(87), 0xFF0B141A);
		int fillW = (int)((barR - barL) * Math.min(1.0, (double)energy / cap));
		if (fillW > 0) g.fill(barL, dy(81), barL + fillW, dy(87), energy > 0 ? 0xFF63C7A2 : 0xFF9E3B32);
		g.text(this.font, this.font.plainSubstrByWidth(String.format(Locale.ROOT,
			"信标能量 %d / %d E · 朝向 %s", energy, (long)this.num("capacity"), this.str("facing")), maxTextW),
			barL, dy(90), 0xFF9FB3C8, false);

		g.text(this.font, "呼号（≤16 字符，回车应用）", this.left + 12, dy(103), 0xFF9FB3C8, false);
		g.text(this.font, "速度 WPM（5–40，回车应用）", this.left + 12, dy(135), 0xFF9FB3C8, false);
		g.text(this.font, this.font.plainSubstrByWidth("报文: " + this.str("message"), maxTextW),
			this.left + 12, dy(192), 0xFFD6E4F3, false);
		super.extractRenderState(g, mouseX, mouseY, delta);
	}

	void update(JsonObject next) {
		String json = next.toString();
		if (json.equals(this.lastJson)) return;
		String nextStructure = structureOf(next);
		this.data = next;
		this.lastJson = json;
		// Only rebuild widgets when button labels/visibility change; text renders straight from data.
		if (!nextStructure.equals(this.lastStructure)) {
			this.lastStructure = nextStructure;
			PanelEdits.reinitPreservingEdits(this, this::init);
		}
	}
	private String str(String key) { return this.data.has(key) ? this.data.get(key).getAsString() : ""; }
	private double num(String key) { return this.data.has(key) ? this.data.get(key).getAsDouble() : 0.0; }
	private boolean bool(String key) { return this.data.has(key) && this.data.get(key).getAsBoolean(); }
}
