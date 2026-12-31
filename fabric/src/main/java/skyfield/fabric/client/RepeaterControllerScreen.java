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
	private EditBox callsignBox;

	RepeaterControllerScreen(JsonObject data) {
		super(Component.literal(data.has("title") ? data.get("title").getAsString() : "Skyfield™ RC-100"));
		this.data = data;
		this.lastJson = data.toString();
	}

	@Override
	protected void init() {
		this.clearWidgets();
		this.w = Math.min(340, this.width - 12);
		this.h = Math.min(210, this.height - 12);
		this.left = (this.width - this.w) / 2;
		this.top = (this.height - this.h) / 2;
		this.addRenderableWidget(Button.builder(Component.literal("×"), b -> this.onClose())
			.bounds(this.left + this.w - 22, this.top + 6, 16, 16).build());
		int y = this.top + this.h - 26;
		this.addRenderableWidget(Button.builder(Component.literal(this.data.has("enabled") && this.data.get("enabled").getAsBoolean() ? "关闭转发" : "开启转发"),
			b -> this.send("rc_toggle")).bounds(this.left + 12, y, 88, 18).build());
		this.addRenderableWidget(Button.builder(Component.literal("立即台标"), b -> this.send("rc_ident"))
			.bounds(this.left + 106, y, 80, 18).build());
		this.addRenderableWidget(Button.builder(Component.literal("刷新"), b -> this.send("rc_refresh"))
			.bounds(this.left + this.w - 62, y, 50, 18).build());
		this.callsignBox = new EditBox(this.font, this.left + 12, this.top + this.h - 52, 100, 18, Component.literal("台标呼号"));
		this.callsignBox.setMaxLength(20);
		this.callsignBox.setValue(this.str("callsign"));
		this.addRenderableWidget(this.callsignBox);
		this.addRenderableWidget(Button.builder(Component.literal("保存呼号"), b -> this.saveCallsign())
			.bounds(this.left + 116, this.top + this.h - 52, 66, 18).build());
	}

	private void send(String op) {
		long pos = this.data.has("pos") ? this.data.get("pos").getAsLong() : 0L;
		ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(pos, op, ""));
	}

	private void saveCallsign() {
		long pos = this.data.has("pos") ? this.data.get("pos").getAsLong() : 0L;
		ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(pos, "rc_callsign", this.callsignBox.getValue().trim()));
	}

	void update(JsonObject next) {
		if (next.toString().equals(this.lastJson)) return;
		String prevEnabled = str("enabled");
		this.data = next;
		this.lastJson = next.toString();
		if (!prevEnabled.equals(str("enabled"))) PanelEdits.reinitPreservingEdits(this, this::init);
	}

	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		if ((event.key() == 257 || event.key() == 335) && this.callsignBox != null && this.callsignBox.isFocused()) {
			this.saveCallsign();
			this.callsignBox.setFocused(false);
			return true;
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
		g.text(this.font, this.getTitle().getString(), this.left + 10, this.top + 11, 0xFFE8EEF2, false);
		long energy = (long)this.num("energy"), capacity = (long)this.num("capacity");
		int barLeft = this.left + 12, barRight = this.left + this.w - 12, barTop = this.top + 36;
		g.fill(barLeft, barTop, barRight, barTop + 10, 0xFF0B141A);
		if (capacity > 0L) {
			int used = (int)((barRight - barLeft) * Math.max(0.0, Math.min(1.0, (double)energy / capacity)));
			g.fill(barLeft, barTop, barLeft + used, barTop + 10, 0xFF63C7A2);
		}
		g.text(this.font, String.format(Locale.ROOT, "%d / %d E · %d E/t", energy, capacity, (long)this.num("energyPerTick")), barLeft, barTop + 16, 0xFFE8EEF2, false);
		g.text(this.font, "状态：" + this.str("state") + " · 转发：" + (this.data.has("enabled") && this.data.get("enabled").getAsBoolean() ? "开" : "关"), barLeft, this.top + 78, 0xFF6FD1A8, false);
		g.text(this.font, "TX " + this.str("txFrequencyText") + "   RX " + this.str("rxFrequencyText"), barLeft, this.top + 94, 0xFFE8EEF2, false);
		g.text(this.font, "用音频线连接 F3-151E 后，中继控制台会接管发射", barLeft, this.top + 116, 0xFF9FB3C8, false);
		g.text(this.font, "DTMF: * 切换转发   # 立即台标", barLeft, this.top + 132, 0xFF9FB3C8, false);
		g.text(this.font, "默认：超时 180 s · 尾音 400 ms · 台标 10 min", barLeft, this.top + 148, 0xFF9FB3C8, false);
		super.extractRenderState(g, mouseX, mouseY, delta);
	}
}
