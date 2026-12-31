package skyfield.fabric.client;

import com.google.gson.JsonObject;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import skyfield.fabric.SkyfieldPackets;

/** External AT-100 tuner front panel: SWR, load, match memory and TUNE. */
final class AtuScreen extends Screen {
	private JsonObject data;
	private String lastJson;
	private String lastButtons = "";
	private int left, top, w = 340, h = 182;
	private int refreshTicks;
	private Button tuneButton;

	AtuScreen(JsonObject data) {
		super(Component.literal("Skyfield™ AT-100 自动天线调谐器"));
		this.data = data;
		this.lastJson = data.toString();
		this.lastButtons = buttonKey(data);
	}

	@Override
	protected void init() {
		this.clearWidgets();
		this.w = Math.min(340, this.width - 12);
		this.h = Math.min(172, this.height - 8);
		this.left = Math.max(0, (this.width - this.w) / 2);
		this.top = Math.max(2, (this.height - this.h) / 2);

		this.addRenderableWidget(Button.builder(Component.literal("×"), b -> this.onClose())
			.bounds(this.left + this.w - 22, this.top + 6, 16, 16).build());

		int bottomY = this.top + this.h - 25;
		int x0 = this.left + 12;
		int innerW = this.w - 24;
		int bw3 = (innerW - 12) / 3;
		boolean canTune = this.bool("antennaConnected") && this.bool("radioConnected") && !this.bool("tuning");
		this.tuneButton = Button.builder(Component.literal(this.bool("tuning") ? "调谐中…" : "TUNE 自动调谐"),
				b -> this.send("atu_tune"))
			.bounds(x0, bottomY, bw3, 20).build();
		this.tuneButton.active = canTune;
		this.addRenderableWidget(this.tuneButton);

		this.addRenderableWidget(Button.builder(Component.literal("清除记忆"), b -> this.send("atu_clear"))
			.bounds(x0 + bw3 + 6, bottomY, bw3, 20).build());
		this.addRenderableWidget(Button.builder(Component.literal("旋转90°"), b -> this.send("atu_rotate"))
			.bounds(x0 + 2 * (bw3 + 6), bottomY, bw3, 20).build());

		// Secondary action row: disconnect antenna feedline + close.
		int subY = bottomY - 24;
		this.addRenderableWidget(Button.builder(Component.literal("断开天线馈线"), b -> this.send("atu_disconnect_ant"))
			.bounds(x0, subY, 110, 20).build());
		this.addRenderableWidget(Button.builder(Component.literal("关闭"), b -> this.onClose())
			.bounds(this.left + this.w - 12 - 60, subY, 60, 20).build());
	}

	private static String buttonKey(JsonObject d) {
		return b(d, "tuning") + "|" + b(d, "antennaConnected") + "|" + b(d, "radioConnected") + "|" + b(d, "matched");
	}
	private static boolean b(JsonObject d, String k) { return d.has(k) && d.get(k).getAsBoolean(); }

	private void send(String op) {
		long pos = this.data.has("pos") ? this.data.get("pos").getAsLong() : 0L;
		ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(pos, op, ""));
	}
	@Override
	public void tick() {
		super.tick();
		if (++this.refreshTicks % 10 == 0) this.send("atu_refresh");
	}

	@Override public boolean isPauseScreen() { return false; }

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		g.fill(0, 0, this.width, this.height, 0xC0000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		g.fill(this.left, this.top, this.left + this.w, this.top + this.h, 0xFF0A0F14);
		g.fill(this.left + 4, this.top + 4, this.left + this.w - 4, this.top + this.h - 4, 0xFF1A2633);
		g.text(this.font, this.getTitle().getString(), this.left + 12, this.top + 10, 0xFFE8EEF2, false);
		int x = this.left + 12, y = this.top + 25;
		int maxW = this.w - 24;
		g.text(this.font, this.font.plainSubstrByWidth("工作频率  " + this.str("frequencyText"), maxW), x, y, 0xFF6FD1A8, false);
		g.text(this.font, String.format(Locale.ROOT, "天线侧 SWR  %.2f : 1", this.num("loadSwr")), x, y + 13, 0xFFE8EEF2, false);
		g.text(this.font, String.format(Locale.ROOT, "电台侧 SWR  %.2f : 1", this.num("swr")), x + 158, y + 13, 0xFFE8EEF2, false);
		g.text(this.font, String.format(Locale.ROOT, "插损 %.2f dB · 记忆 %s", this.num("insertionLossDb"), this.str("savedText")), x, y + 26, 0xFF9FB3C8, false);
		String radioLine = this.bool("radioConnected")
			? "ANT IN 已接电台：" + this.str("radioLabel") + " · OUT " + (this.bool("antennaConnected") ? "已接天线" : "未接天线")
			: "ANT IN 未接电台 · OUT " + (this.bool("antennaConnected") ? "已接天线" : "未接天线");
		g.text(this.font, this.font.plainSubstrByWidth(radioLine, maxW), x, y + 39, this.bool("radioConnected") ? 0xFF6FD1A8 : 0xFFFFC857, false);

		String state;
		int color;
		if (!this.bool("antennaConnected")) { state = "未接天线：用同轴把 OUT 接到天线"; color = 0xFFFFC857; }
		else if (!this.bool("radioConnected")) { state = "未接电台：电台 ANT 口接到本机"; color = 0xFFFFC857; }
		else if (this.bool("tuning")) { state = "正在调谐：约 2 秒，请稍候…"; color = 0xFFFFC857; }
		else if (this.bool("matched")) { state = "已匹配：当前频率窗口与负载范围内生效"; color = 0xFF6FD1A8; }
		else if (this.bool("needsRetune")) { state = "负载已变化或失谐：请重新点 TUNE"; color = 0xFFFF8A65; }
		else { state = "未匹配：按原始 SWR 折返功率"; color = 0xFFFFC857; }
		g.text(this.font, this.font.plainSubstrByWidth(state, maxW), x, y + 52, color, false);
		g.text(this.font, this.font.plainSubstrByWidth("朝向 " + this.str("facing") + " · 匹配范围 ≤10:1", maxW), x, y + 65, 0xFF7F93A6, false);
		g.text(this.font, this.font.plainSubstrByWidth("记忆窗 max(300Hz, f/1000)，负载变了要重调", maxW), x, y + 77, 0xFF7F93A6, false);
		super.extractRenderState(g, mouseX, mouseY, delta);
	}

	void update(JsonObject next) {
		String json = next.toString();
		if (json.equals(this.lastJson)) return;
		String nextKey = buttonKey(next);
		this.data = next;
		this.lastJson = json;
		if (!nextKey.equals(this.lastButtons)) {
			this.lastButtons = nextKey;
			PanelEdits.reinitPreservingEdits(this, this::init);
		} else if (this.tuneButton != null) {
			this.tuneButton.active = this.bool("antennaConnected") && this.bool("radioConnected") && !this.bool("tuning");
		}
	}

	private String str(String key) { return this.data.has(key) ? this.data.get(key).getAsString() : ""; }
	private double num(String key) { return this.data.has(key) ? this.data.get(key).getAsDouble() : 0.0; }
	private boolean bool(String key) { return this.data.has(key) && this.data.get(key).getAsBoolean(); }
}
