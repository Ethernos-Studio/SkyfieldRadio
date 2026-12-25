package skyfield.fabric.client;

import com.google.gson.JsonObject;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import skyfield.fabric.SkyfieldPackets;

final class MountScreen extends Screen {
	private JsonObject data;
	private String lastJson;
	private int left, top, w, h;

	MountScreen(JsonObject data) {
		super(Component.literal(data.has("title") ? data.get("title").getAsString() : "Antenna Mount"));
		this.data = data;
		this.lastJson = data.toString();
	}

	@Override
	protected void init() {
		this.clearWidgets();
		this.w = 320; this.h = 210;
		this.left = (this.width - w) / 2; this.top = (this.height - h) / 2;
		this.addRenderableWidget(Button.builder(Component.literal("×"), b -> this.onClose()).bounds(left + w - 24, top + 6, 18, 18).build());
		add("Yaw −", 12, 68, "mount_yaw_down"); add("Yaw +", 78, 68, "mount_yaw_up");
		add("Pitch −", 150, 68, "mount_pitch_down"); add("Pitch +", 216, 68, "mount_pitch_up");
		add("高度 −", 12, 96, "mount_height_down"); add("高度 +", 78, 96, "mount_height_up");
		add("归零", 150, 96, "mount_zero"); add("刷新", 216, 96, "mount_refresh");
		add("取下天线", 150, 126, "mount_remove");
	}

	private void add(String text, int x, int y, String op) {
		this.addRenderableWidget(Button.builder(Component.literal(text), b -> this.send(op)).bounds(left + x, top + y, 58, 20).build());
	}

	private void send(String op) { ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(this.data.get("pos").getAsLong(), op, "")); }

	void update(JsonObject next) {
		if (next.toString().equals(lastJson)) return;
		this.data = next; this.lastJson = next.toString(); this.init();
	}

	private double n(String key) { return data.has(key) ? data.get(key).getAsDouble() : 0.0; }
	private String s(String key) { return data.has(key) ? data.get(key).getAsString() : ""; }

	@Override public boolean isPauseScreen() { return false; }
	@Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float d) { g.fill(0,0,width,height,0xC0000000); }
	@Override public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float d) {
		g.fill(left, top, left + w, top + h, 0xFF0A0F14);
		g.fill(left + 4, top + 4, left + w - 4, top + h - 4, 0xFF1A2633);
		g.text(font, getTitle().getString(), left + 10, top + 11, 0xFFE8EEF2, false);
		g.text(font, "天线：" + s("antenna"), left + 12, top + 32, 0xFF9FB3C8, false);
		g.text(font, String.format(Locale.ROOT, "Yaw %.1f°   Pitch %.1f°   高度 %.2f / %.2f m",
			n("yaw"), n("pitch"), n("height"), n("maxHeight")), left + 12, top + 46, 0xFF6FD1A8, false);
		g.text(font, "右键调节目标姿态，服务端按机械限位平滑转动", left + 12, top + 126, 0xFF9FB3C8, false);
		super.extractRenderState(g, mx, my, d);
	}
}
