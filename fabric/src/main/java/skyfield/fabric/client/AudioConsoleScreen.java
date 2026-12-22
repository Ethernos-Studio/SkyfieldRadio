package skyfield.fabric.client;

import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import skyfield.fabric.SkyfieldPackets;

final class AudioConsoleScreen extends Screen {
	private JsonObject data;
	private String lastJson;
	private int left;
	private int top;
	private int w;
	private int h;

	AudioConsoleScreen(JsonObject data) {
		super(Component.literal("Skyfield™ AVC-100 自动语音控制台"));
		this.data = data;
		this.lastJson = data.toString();
	}

	@Override
	protected void init() {
		this.clearWidgets();
		this.w = Math.min(280, this.width - 12);
		this.h = Math.min(142, this.height - 12);
		this.left = (this.width - this.w) / 2;
		this.top = (this.height - this.h) / 2;
		this.addRenderableWidget(
			Button.builder(Component.literal("×"), b -> this.onClose())
				.bounds(this.left + this.w - 22, this.top + 6, 16, 16)
				.build()
		);
		int y = this.top + this.h - 28;
		this.addRenderableWidget(
			Button.builder(Component.literal(this.bool("broadcasting") ? "停播" : "开播"), b -> this.send("console_toggle"))
				.bounds(this.left + 10, y, 80, 18)
				.build()
		);
		this.addRenderableWidget(
			Button.builder(Component.literal("下一节目"), b -> this.send("console_program"))
				.bounds(this.left + 96, y, 80, 18)
				.build()
		);
		this.addRenderableWidget(
			Button.builder(Component.literal("刷新"), b -> this.send("console_refresh"))
				.bounds(this.left + this.w - 66, y, 56, 18)
				.build()
		);
	}

	private void send(String op) {
		long pos = this.data.has("pos") ? this.data.get("pos").getAsLong() : 0L;
		ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(pos, op, ""));
	}

	void update(JsonObject next) {
		if (next.toString().equals(this.lastJson)) {
			return;
		}
		this.data = next;
		this.lastJson = next.toString();
		this.init();
	}

	private String str(String key) {
		return this.data.has(key) ? this.data.get(key).getAsString() : "";
	}

	private boolean bool(String key) {
		return this.data.has(key) && this.data.get(key).getAsBoolean();
	}

	private double num(String key) {
		return this.data.has(key) ? this.data.get(key).getAsDouble() : 0.0;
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
		g.text(this.font, this.getTitle().getString(), this.left + 10, this.top + 11, 0xFFE8EEF2, false);
		g.fill(this.left + 10, this.top + 30, this.left + this.w - 10, this.top + 80, 0xFF0B141A);
		g.text(this.font, this.bool("broadcasting") ? "状态：正在播放" : "状态：已停止", this.left + 16, this.top + 36, 0xFF63C7A2, false);
		g.text(this.font, "节目：" + this.str("program"), this.left + 16, this.top + 49, 0xFFE8EEF2, false);
		g.text(this.font, String.format(java.util.Locale.ROOT, "能量：%d / %d E · %d E/t",
			(long)this.num("energy"), (long)this.num("capacity"), (long)this.num("energyPerTick")),
			this.left + 16, this.top + 64, 0xFF9FB3C8, false);
		super.extractRenderState(g, mouseX, mouseY, delta);
	}
}
