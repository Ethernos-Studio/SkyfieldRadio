package skyfield.fabric.client;

import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import skyfield.fabric.SkyfieldPackets;

final class HandheldInstallScreen extends Screen {
	private final JsonObject data;
	private int left;
	private int top;

	HandheldInstallScreen(JsonObject data) {
		super(Component.literal("Skyfield™ F1-111M · 电池 / 天线安装"));
		this.data = data;
	}

	@Override
	protected void init() {
		this.clearWidgets();
		int w = Math.min(340, this.width - 12);
		int h = Math.min(190, this.height - 12);
		this.left = (this.width - w) / 2;
		this.top = (this.height - h) / 2;
		int y = this.top + 116;
		this.addRenderableWidget(Button.builder(Component.literal("装入电池"), b -> this.send("install_battery"))
			.bounds(this.left + 12, y, 92, 18).build());
		this.addRenderableWidget(Button.builder(Component.literal("取下电池"), b -> this.send("remove_battery"))
			.bounds(this.left + 108, y, 92, 18).build());
		this.addRenderableWidget(Button.builder(Component.literal("装入天线"), b -> this.send("install_antenna"))
			.bounds(this.left + 12, y + 24, 92, 18).build());
		this.addRenderableWidget(Button.builder(Component.literal("取下天线"), b -> this.send("remove_antenna"))
			.bounds(this.left + 108, y + 24, 92, 18).build());
		this.addRenderableWidget(Button.builder(Component.literal("返回"), b -> this.onClose())
			.bounds(this.left + w - 70, y + 24, 58, 18).build());
	}

	private void send(String op) {
		ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(this.data.get("pos").getAsLong(), op, ""));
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
		int w = Math.min(340, this.width - 12);
		int h = Math.min(190, this.height - 12);
		int x = (this.width - w) / 2;
		int y = (this.height - h) / 2;
		g.fill(x, y, x + w, y + h, 0xFF0A0F14);
		g.fill(x + 4, y + 4, x + w - 4, y + h - 4, 0xFF1A2633);
		g.text(this.font, this.getTitle().getString(), x + 12, y + 10, 0xFFE8EEF2, false);
		boolean hasBat = this.data.has("hasBattery") && this.data.get("hasBattery").getAsBoolean();
		boolean hasAnt = this.data.has("hasAntenna") && this.data.get("hasAntenna").getAsBoolean();
		g.text(this.font, hasBat
			? String.format("电池槽：Skyfield™ B-L2A 电池 — %d / %d E", this.data.get("batteryEnergy").getAsLong(),
				this.data.get("batteryCapacity").getAsLong()) : "电池槽：空（需要 Skyfield™ B-L2A 电池）",
			x + 14, y + 38, hasBat ? 0xFF7FE8C8 : 0xFFFFC857, false);
		g.text(this.font, hasAnt ? "天线槽：Skyfield™ A-B-0487 胶棒天线已安装" : "天线槽：空（需要 MCX A-B-0487 胶棒天线）",
			x + 14, y + 62, hasAnt ? 0xFF7FE8C8 : 0xFFFFC857, false);
		g.text(this.font, "装入会从背包自动取对应物品；可随时取下。", x + 14, y + 86, 0xFF9FB3C8, false);
		g.text(this.font, "MCX 天线直接插在手台上，不需要馈线。", x + 14, y + 100, 0xFF9FB3C8, false);
		super.extractRenderState(g, mouseX, mouseY, delta);
	}
}
