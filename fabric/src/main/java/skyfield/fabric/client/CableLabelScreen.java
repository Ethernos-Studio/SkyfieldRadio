package skyfield.fabric.client;

import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import skyfield.fabric.SkyfieldPackets;

/** Small text-entry dialog opened by Alt+right-clicking an aimed cable. */
final class CableLabelScreen extends Screen {
	private final JsonObject data;
	private EditBox edit;

	CableLabelScreen(JsonObject data) {
		super(Component.literal("线缆标签"));
		this.data = data;
	}

	@Override
	protected void init() {
		int cx = this.width / 2;
		int cy = this.height / 2;
		this.edit = new EditBox(this.font, cx - 110, cy - 12, 220, 20, Component.literal("线缆标签"));
		this.edit.setMaxLength(32);
		this.edit.setValue(this.data.has("label") ? this.data.get("label").getAsString() : "");
		this.addRenderableWidget(this.edit);
		this.setInitialFocus(this.edit);
		this.addRenderableWidget(Button.builder(Component.literal("保存"), b -> this.save()).bounds(cx - 110, cy + 16, 108, 20).build());
		this.addRenderableWidget(Button.builder(Component.literal("取消"), b -> this.onClose()).bounds(cx + 2, cy + 16, 108, 20).build());
	}

	private void save() {
		String label = this.edit.getValue().trim();
		ClientPlayNetworking.send(new SkyfieldPackets.SetCableLabel(
			this.data.get("source").getAsLong(), this.data.get("target").getAsLong(), label));
		this.onClose();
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
		int w = 280;
		int h = 92;
		int x = (this.width - w) / 2;
		int y = (this.height - h) / 2;
		g.fill(x, y, x + w, y + h, 0xFF0A0F14);
		g.fill(x + 4, y + 4, x + w - 4, y + h - 4, 0xFF1A2633);
		String type = this.data.has("cableType") ? this.data.get("cableType").getAsString() : "";
		String kindLabel = switch (type) {
			case "power" -> "电源线";
			case "coax" -> "同轴馈线";
			case "audio" -> "音频线";
			case "control_rc" -> "RC-100 控制线";
			case "control_beacon" -> "信标键控控制线";
			default -> "线缆";
		};
		g.text(this.font, kindLabel + "标签（最多 32 字符，留空清除）", x + 12, y + 10, 0xFFE8EEF2, false);
		super.extractRenderState(g, mouseX, mouseY, delta);
	}
}
