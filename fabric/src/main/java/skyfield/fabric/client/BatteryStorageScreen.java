package skyfield.fabric.client;

import com.google.gson.JsonObject;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import skyfield.fabric.SkyfieldPackets;

final class BatteryStorageScreen extends Screen {
	private JsonObject data;
	private String lastJson;
	private int left, top, w, h;

	BatteryStorageScreen(JsonObject data) {
		super(Component.literal(data.has("title") ? data.get("title").getAsString() : "Skyfield™ B-LiFePO48L"));
		this.data = data;
		this.lastJson = data.toString();
	}

	@Override
	protected void init() {
		this.clearWidgets();
		this.w = Math.min(300, this.width - 12);
		this.h = Math.min(140, this.height - 12);
		this.left = (this.width - this.w) / 2;
		this.top = (this.height - this.h) / 2;
		this.addRenderableWidget(Button.builder(Component.literal("×"), b -> this.onClose())
			.bounds(this.left + this.w - 22, this.top + 6, 16, 16).build());
		this.addRenderableWidget(Button.builder(Component.literal("刷新"), b -> this.send("storage_refresh"))
			.bounds(this.left + this.w - 68, this.top + this.h - 26, 56, 18).build());
	}

	private void send(String op) {
		long pos = this.data.has("pos") ? this.data.get("pos").getAsLong() : 0L;
		ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(pos, op, ""));
	}

	void update(JsonObject next) {
		if (next.toString().equals(this.lastJson)) return;
		this.data = next;
		this.lastJson = next.toString();
		this.init();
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
		long energy = (long)this.num("energy");
		long capacity = (long)this.num("capacity");
		int barLeft = this.left + 12, barRight = this.left + this.w - 12, barTop = this.top + 37;
		g.fill(barLeft, barTop, barRight, barTop + 10, 0xFF0B141A);
		if (capacity > 0L) {
			int used = (int)((barRight - barLeft) * Math.max(0.0, Math.min(1.0, (double)energy / capacity)));
			g.fill(barLeft, barTop, barLeft + used, barTop + 10, 0xFF63C7A2);
		}
		g.text(this.font, String.format(Locale.ROOT, "%d / %d E", energy, capacity), barLeft, barTop + 16, 0xFFE8EEF2, false);
		g.text(this.font, this.data.has("exporting") && this.data.get("exporting").getAsBoolean()
			? "电网模式：自动供电中" : "电网模式：自动（接上 Skyfield 电源线即可）",
			barLeft, barTop + 32, 0xFF6FD1A8, false);
		g.text(this.font, "接入适配器线路后自动充电；适配器缓冲不足时自动供电", barLeft, barTop + 46, 0xFF9FB3C8, false);
		super.extractRenderState(g, mouseX, mouseY, delta);
	}
}
