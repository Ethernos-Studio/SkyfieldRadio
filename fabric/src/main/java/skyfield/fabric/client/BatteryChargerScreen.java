package skyfield.fabric.client;

import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import skyfield.fabric.SkyfieldPackets;

final class BatteryChargerScreen extends Screen {
	private JsonObject data;
	private int left;
	private int top;
	private int w;
	private int h;

	BatteryChargerScreen(JsonObject data) {
		super(Component.literal("Skyfield™ PBA E1 电池充电器"));
		this.data = data;
	}

	@Override
	protected void init() {
		this.clearWidgets();
		this.w = Math.min(300, this.width - 12);
		this.h = Math.min(164, this.height - 12);
		this.left = (this.width - this.w) / 2;
		this.top = (this.height - this.h) / 2;
		int y = this.top + this.h - 28;
		this.addRenderableWidget(Button.builder(Component.literal("装入电池"), b -> this.send("charger_insert"))
			.bounds(this.left + 10, y, 86, 18).build());
		this.addRenderableWidget(Button.builder(Component.literal("取出电池"), b -> this.send("charger_take"))
			.bounds(this.left + 100, y, 86, 18).build());
		this.addRenderableWidget(Button.builder(Component.literal("关闭"), b -> this.onClose())
			.bounds(this.left + this.w - 66, y, 56, 18).build());
	}

	private void send(String op) {
		ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(this.data.get("pos").getAsLong(), op, ""));
	}

	void update(JsonObject next) {
		this.data = next;
		this.init();
	}

	private long num(String key) {
		return this.data.has(key) ? this.data.get(key).getAsLong() : 0L;
	}

	private String str(String key) {
		return this.data.has(key) ? this.data.get(key).getAsString() : "";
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
		g.text(this.font, this.getTitle().getString(), this.left + 12, this.top + 10, 0xFFE8EEF2, false);
		g.text(this.font, String.format("供电缓冲：%d / %d E · 充电 %d E/t", this.num("energy"),
			this.num("capacity"), this.num("chargePerTick")), this.left + 14, this.top + 32, 0xFF9FB3C8, false);
		boolean has = this.data.has("hasBattery") && this.data.get("hasBattery").getAsBoolean();
		g.fill(this.left + 14, this.top + 48, this.left + this.w - 14, this.top + 100, 0xFF111B24);
		g.text(this.font, "电池槽", this.left + 22, this.top + 55, 0xFFE8EEF2, false);
		if (!has) {
			g.text(this.font, "空 — 点击“装入电池”从背包装入", this.left + 22, this.top + 72, 0xFF9FB3C8, false);
		} else {
			g.text(this.font, this.str("batteryName"), this.left + 22, this.top + 72, 0xFFE8EEF2, false);
			g.text(this.font, String.format("%d / %d E (%.1f%%)", this.num("batteryEnergy"),
				this.num("batteryCapacity"), (double)this.num("batteryPercent")), this.left + 22, this.top + 85, 0xFF7FE8C8, false);
		}
		g.text(this.font, "需通过 Skyfield 电源线连接适配器或集线器供电", this.left + 14, this.top + 110, 0xFF9FB3C8, false);
		super.extractRenderState(g, mouseX, mouseY, delta);
	}
}
