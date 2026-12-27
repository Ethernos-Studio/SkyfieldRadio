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
	private int left, top, w = 300, h = 148;
	private int refreshTicks;

	AtuScreen(JsonObject data) {
		super(Component.literal("Skyfield™ AT-100 自动天线调谐器"));
		this.data = data;
		this.lastJson = data.toString();
	}

	@Override
	protected void init() {
		this.clearWidgets();
		this.w = Math.min(320, this.width - 12);
		this.h = Math.min(154, this.height - 12);
		this.left = (this.width - this.w) / 2;
		this.top = (this.height - this.h) / 2;
		this.addRenderableWidget(Button.builder(Component.literal("×"), b -> this.onClose())
			.bounds(this.left + this.w - 22, this.top + 6, 16, 16).build());
		this.addRenderableWidget(Button.builder(Component.literal(this.bool("tuning") ? "调谐中…" : "TUNE  开始自动调谐"),
				b -> this.send("atu_tune")).bounds(this.left + 12, this.top + this.h - 30, 148, 20).build());
		this.addRenderableWidget(Button.builder(Component.literal("清除匹配记忆"), b -> this.send("atu_clear"))
			.bounds(this.left + 166, this.top + this.h - 30, 98, 20).build());
		this.addRenderableWidget(Button.builder(Component.literal("关闭"), b -> this.onClose())
			.bounds(this.left + this.w - 50, this.top + this.h - 30, 40, 20).build());
	}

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
		g.text(this.font, this.getTitle().getString(), this.left + 10, this.top + 10, 0xFFE8EEF2, false);
		int x = this.left + 12, y = this.top + 30;
		g.text(this.font, "工作频率  " + this.str("frequencyText"), x, y, 0xFF6FD1A8, false);
		g.text(this.font, "天线侧 SWR  " + String.format(Locale.ROOT, "%.2f : 1", this.num("loadSwr")), x, y + 16, 0xFFE8EEF2, false);
		g.text(this.font, "电台侧 SWR  " + String.format(Locale.ROOT, "%.2f : 1", this.num("swr")), x + 150, y + 16, 0xFFE8EEF2, false);
		g.text(this.font, "插入损耗  " + String.format(Locale.ROOT, "%.2f dB", this.num("insertionLossDb")), x, y + 32, 0xFF9FB3C8, false);
		g.text(this.font, "记忆频率  " + this.str("savedText"), x + 150, y + 32, 0xFF9FB3C8, false);
		String state;
		int color;
		if (!this.bool("antennaConnected")) { state = "ANT OUT 未接天线"; color = 0xFFFFC857; }
		else if (this.bool("tuning")) { state = "正在调谐：继电器切换中，约 2 秒…"; color = 0xFFFFC857; }
		else if (this.bool("matched")) { state = "已匹配，允许匹配后 SWR 与插损生效"; color = 0xFF6FD1A8; }
		else { state = "未匹配：当前使用天线原始 SWR，按失配规则折返发射功率"; color = 0xFFFFC857; }
		g.text(this.font, this.font.plainSubstrByWidth(state, this.w - 24), x, y + 52, color, false);
		g.text(this.font, "AT-100 使用同轴天线调谐网络；记忆窗口约 max(300Hz, 频率/1000)。", x, y + 70, 0xFF7F93A6, false);
		super.extractRenderState(g, mouseX, mouseY, delta);
	}

	void update(JsonObject next) {
		String json = next.toString();
		if (json.equals(this.lastJson)) return;
		this.data = next;
		this.lastJson = json;
		this.init();
	}

	private String str(String key) { return this.data.has(key) ? this.data.get(key).getAsString() : ""; }
	private double num(String key) { return this.data.has(key) ? this.data.get(key).getAsDouble() : 0.0; }
	private boolean bool(String key) { return this.data.has(key) && this.data.get(key).getAsBoolean(); }
}
