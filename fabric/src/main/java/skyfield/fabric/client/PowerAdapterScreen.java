package skyfield.fabric.client;

import com.google.gson.JsonObject;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import skyfield.fabric.SkyfieldPackets;

final class PowerAdapterScreen extends Screen {
	private JsonObject data;
	private String lastJson;
	private int left;
	private int top;
	private int w;
	private int h;

	PowerAdapterScreen(JsonObject data) {
		super(Component.literal(data.has("title") ? data.get("title").getAsString() : "Skyfield™ Standard Power Adapter"));
		this.data = data;
		this.lastJson = data.toString();
	}

	@Override
	protected void init() {
		this.clearWidgets();
		this.w = Math.min(270, this.width - 12);
		this.h = Math.min(142, this.height - 12);
		this.left = (this.width - this.w) / 2;
		this.top = (this.height - this.h) / 2;
		this.addRenderableWidget(
			Button.builder(Component.literal("×"), b -> this.onClose())
				.bounds(this.left + this.w - 22, this.top + 6, 16, 16)
				.build()
		);
		this.addRenderableWidget(
			Button.builder(Component.literal("刷新"), b -> this.sendRefresh())
				.bounds(this.left + this.w - 68, this.top + this.h - 26, 56, 18)
				.build()
		);
		this.addRenderableWidget(
			Button.builder(Component.literal("回收全部线"), b -> this.sendReclaim())
				.bounds(this.left + this.w - 134, this.top + this.h - 26, 62, 18)
				.build()
		);
	}

	private void sendRefresh() {
		long pos = this.data.has("pos") ? this.data.get("pos").getAsLong() : 0L;
		ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(pos, "refresh_adapter", ""));
	}

	private void sendReclaim() {
		long pos = this.data.has("pos") ? this.data.get("pos").getAsLong() : 0L;
		ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(pos, "reclaim_wires", ""));
	}

	void update(JsonObject next) {
		String json = next.toString();
		if (json.equals(this.lastJson)) {
			return;
		}
		this.data = next;
		this.lastJson = json;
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
		int barLeft = this.left + 12;
		int barRight = this.left + this.w - 12;
		int barTop = this.top + 37;
		int barBottom = barTop + 10;
		g.fill(barLeft, barTop, barRight, barBottom, 0xFF0B141A);
		if (capacity > 0L) {
			int filled = barRight - barLeft - Math.max(0, Math.min(1, (int)((barRight - barLeft) * (double)energy / capacity)));
			g.fill(barLeft, barTop, barRight - filled, barBottom, 0xFF63C7A2);
		}
		g.text(this.font, String.format(Locale.ROOT, "Energy: %d / %d E", energy, capacity), barLeft, barTop + 15, 0xFFE8EEF2, false);
		g.text(this.font, String.format(Locale.ROOT, "Links: %d / %d", (int)this.num("links"), (int)this.num("maxLinks")), barLeft, barTop + 28, 0xFF9FB3C8, false);
		g.text(this.font, String.format(Locale.ROOT, "Output: up to %d E/t", (int)this.num("transferPerTick")), barLeft, barTop + 41, 0xFF9FB3C8, false);
		g.text(this.font, "Input: Team Reborn Energy (front textured face)", barLeft, barTop + 54, 0xFF6FD1A8, false);
		super.extractRenderState(g, mouseX, mouseY, delta);
	}
}
