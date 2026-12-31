package skyfield.fabric.client;

import com.google.gson.JsonObject;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import skyfield.fabric.SkyfieldPackets;

/**
 * Compact, window-size-aware GUI for A-IV-070 arm angle and azimuth. Fits inside
 * Screen.width × Screen.height (including 854x480 windows at GUI scale 2, where
 * the scaled screen height is only 240 px).
 */
final class IvAngleScreen extends Screen {
	private JsonObject data;
	private String lastJson;
	private int left, top, w, h, btnH;
	private double ky = 1.0;
	private EditBox angleBox, yawBox;

	IvAngleScreen(JsonObject data) {
		super(Component.literal("A-IV-070 倒 V 角度与方位控制"));
		this.data = data;
		this.lastJson = data.toString();
	}

	@Override
	protected void init() {
		String focusedAngle = angleBox != null && angleBox.isFocused() ? angleBox.getValue() : null;
		String focusedYaw = yawBox != null && yawBox.isFocused() ? yawBox.getValue() : null;
		this.clearWidgets();

		int availW = Math.max(140, this.width - 16);
		int availH = Math.max(120, this.height - 16);
		this.w = Math.min(340, availW);
		this.h = Math.min(206, availH);
		this.ky = Math.min(1.0, availH / 206.0);
		this.btnH = Math.max(13, (int)Math.round(18 * ky));
		this.left = Math.max(0, (this.width - w) / 2);
		this.top = Math.max(2, (this.height - h) / 2);
		// Guarantee the panel never extends past the screen bounds.
		if (this.top + this.h > this.height - 2) this.top = Math.max(0, this.height - 2 - this.h);

		int innerW = w - 24;
		this.addRenderableWidget(Button.builder(Component.literal("×"), b -> this.onClose())
			.bounds(left + w - 24, y(3), 18, Math.max(14, btnH)).build());

		// Angle buttons row (6 equal-width buttons).
		int gap = w < 280 ? 3 : 5;
		int bw6 = (innerW - 5 * gap) / 6;
		String[] labels6 = {"−2°", "+2°", "20°", "28°", "34°", "36°"};
		String[][] ops6 = {{"iv_angle_down", ""}, {"iv_angle_up", ""}, {"iv_preset", "20"},
			{"iv_preset", "28"}, {"iv_preset", "34"}, {"iv_preset", "36"}};
		for (int i = 0; i < 6; i++) {
			String op = ops6[i][0], arg = ops6[i][1];
			int bx = left + 12 + i * (bw6 + gap);
			this.addRenderableWidget(Button.builder(Component.literal(labels6[i]), b -> send(op, arg))
				.bounds(bx, y(67), bw6, btnH).build());
		}

		angleBox = new EditBox(this.font, left + 12, y(90), Math.min(78, innerW / 3), btnH + 2, Component.literal("下倾角"));
		angleBox.setMaxLength(8);
		angleBox.setValue(focusedAngle != null ? focusedAngle : String.format(Locale.ROOT, "%.0f", n("angleDeg")));
		this.addRenderableWidget(angleBox);
		EditBox angleRef = angleBox;
		this.addRenderableWidget(Button.builder(Component.literal("设定下倾角"), b -> send("iv_angle_set", angleRef.getValue()))
			.bounds(left + 18 + Math.min(78, innerW / 3), y(90), Math.min(84, innerW / 3), btnH).build());

		// Azimuth buttons row (4 equal-width buttons).
		int bw4 = (innerW - 3 * gap) / 4;
		String[] labels4 = {"方位 −15°", "方位 +15°", "回正北 0°", "西 270°"};
		String[][] ops4 = {{"iv_yaw_down", ""}, {"iv_yaw_up", ""}, {"iv_yaw_north", ""}, {"iv_yaw_set", "270"}};
		for (int i = 0; i < 4; i++) {
			String op = ops4[i][0], arg = ops4[i][1];
			int bx = left + 12 + i * (bw4 + gap);
			this.addRenderableWidget(Button.builder(Component.literal(labels4[i]), b -> send(op, arg))
				.bounds(bx, y(128), bw4, btnH).build());
		}

		yawBox = new EditBox(this.font, left + 12, y(151), Math.min(78, innerW / 3), btnH + 2, Component.literal("方位角"));
		yawBox.setMaxLength(8);
		yawBox.setValue(focusedYaw != null ? focusedYaw : String.format(Locale.ROOT, "%.1f", n("yawDeg")));
		this.addRenderableWidget(yawBox);
		EditBox yawRef = yawBox;
		this.addRenderableWidget(Button.builder(Component.literal("设定方位角"), b -> send("iv_yaw_set", yawRef.getValue()))
			.bounds(left + 18 + Math.min(78, innerW / 3), y(151), Math.min(84, innerW / 3), btnH).build());

		int bwBottom = Math.min(120, (innerW - gap) / 2);
		this.addRenderableWidget(Button.builder(Component.literal("恢复默认 (36°/北)"), b -> send("iv_reset", ""))
			.bounds(left + 12, y(178), bwBottom, btnH).build());
		this.addRenderableWidget(Button.builder(Component.literal("刷新读数"), b -> send("iv_refresh", ""))
			.bounds(left + 12 + bwBottom + gap, y(178), Math.min(90, innerW - bwBottom - gap), btnH).build());
	}

	private int y(int designY) { return top + (int)Math.round(designY * ky); }

	private void send(String op, String arg) {
		ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(this.data.get("pos").getAsLong(), op, arg));
	}

	void update(JsonObject next) {
		if (next.toString().equals(lastJson)) return;
		this.data = next;
		this.lastJson = next.toString();
		PanelEdits.reinitPreservingEdits(this, this::init);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == 257 || event.key() == 335) { // Enter / keypad Enter
			if (angleBox != null && angleBox.isFocused()) {
				send("iv_angle_set", angleBox.getValue());
				angleBox.setFocused(false);
				return true;
			}
			if (yawBox != null && yawBox.isFocused()) {
				send("iv_yaw_set", yawBox.getValue());
				yawBox.setFocused(false);
				return true;
			}
		}
		return super.keyPressed(event);
	}

	private double n(String key) { return data.has(key) ? data.get(key).getAsDouble() : 0.0; }

	String debugBounds() {
		boolean fits = left >= 0 && top >= 0 && left + w <= width && top + h <= height;
		return String.format(Locale.ROOT, "left=%d,top=%d,w=%d,h=%d,screenW=%d,screenH=%d,fits=%b",
			left, top, w, h, width, height, fits);
	}

	@Override public boolean isPauseScreen() { return false; }
	@Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float d) { g.fill(0, 0, width, height, 0xC0000000); }

	@Override public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float d) {
		g.fill(left, top, left + w, top + h, 0xFF0A0F14);
		g.fill(left + 3, top + 3, left + w - 3, top + h - 3, 0xFF1A2633);
		g.text(font, "A-IV-070 倒 V 角度与方位控制", left + 12, y(8), 0xFFE8EEF2, false);

		g.text(font, String.format(Locale.ROOT, "下倾角 %.0f° · 方位 %.1f° · 臂端离地 %.2f m",
			n("angleDeg"), n("yawDeg"), n("endHeight")), left + 12, y(24), 0xFF6FD1A8, false);
		g.text(font, String.format(Locale.ROOT, "SWR 7.05: %.2f · 7.0–7.3: %.2f–%.2f · 最大 %.2f dBi",
			n("swr705"), n("swrMin"), n("swrMax"), n("maxGain")), left + 12, y(37), 0xFF9FB3C8, false);

		g.text(font, "臂下倾角（20°–38°，各档独立 NEC-2 匹配）", left + 12, y(56), 0xFF6FD1A8, false);
		g.text(font, "水平方位角（0°=北，90°=东，正值向右）", left + 12, y(117), 0xFF6FD1A8, false);

		if (w >= 300 && y(90) + btnH + 10 < y(117)) {
			g.text(font, "回车直接设定", left + 210, y(94), 0xFF9FB3C8, false);
			g.text(font, "回车直接设定", left + 210, y(155), 0xFF9FB3C8, false);
		}
		super.extractRenderState(g, mx, my, d);
	}
}
