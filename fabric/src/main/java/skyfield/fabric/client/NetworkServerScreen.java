package skyfield.fabric.client;

import com.google.gson.JsonObject;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import skyfield.fabric.SkyfieldPackets;

/** In-game front-panel menu for the NS-2832 network server + RTL2832U-R820T SDR module. */
final class NetworkServerScreen extends Screen {
	private JsonObject data;
	private String lastJson = "";
	private String lastKey = "";
	private EditBox portBox;
	private Button moduleBtn, webBtn;
	private int left, top, w = 432, h = 228;
	private int refreshTicks;
	private String toast = "";
	private long toastUntilMs;

	NetworkServerScreen(JsonObject data) {
		super(Component.literal("Skyfield™ NS-2832 网络服务器"));
		this.data = data;
		this.lastJson = data.toString();
		this.lastKey = stateKey(data);
	}

	private static String stateKey(JsonObject d) {
		return b(d, "hasModule") + "|" + b(d, "webRunning") + "|" + num(d, "port")
			+ "|" + b(d, "antennaLink");
	}

	@Override
	protected void init() {
		this.clearWidgets();
		this.w = Math.min(432, this.width - 8);
		this.h = Math.min(228, this.height - 6);
		this.left = Math.max(0, (this.width - this.w) / 2);
		this.top = Math.max(2, (this.height - this.h) / 2);
		int lx = this.left, ty = this.top;
		int innerW = this.w - 24;

		this.addRenderableWidget(Button.builder(Component.literal("×"), b -> this.onClose())
			.bounds(lx + this.w - 24, ty + 4, 16, 16).build());

		// Row 1: module slot / global web server start-stop / rotate.
		this.moduleBtn = Button.builder(
				Component.literal(this.bool("hasModule") ? "取出 SDR 模块" : "装入 SDR 模块"),
				b -> this.send(this.bool("hasModule") ? "ns_take" : "ns_insert", ""))
			.bounds(lx + 12, ty + 112, 126, 20).build();
		this.addRenderableWidget(this.moduleBtn);

		this.webBtn = Button.builder(
				Component.literal(this.bool("webRunning") ? "停止总服务器" : "开始总服务器"),
				b -> this.send(this.bool("webRunning") ? "ns_web_stop" : "ns_web_start", ""))
			.bounds(lx + 144, ty + 112, 150, 20).build();
		this.addRenderableWidget(this.webBtn);

		this.addRenderableWidget(Button.builder(Component.literal("旋转90°"), b -> this.send("ns_rotate", ""))
			.bounds(lx + 300, ty + 112, Math.max(60, this.w - 312), 20).build());

		// Row 2: port edit + apply / disconnect coax / refresh.
		this.portBox = new EditBox(this.font, lx + 42, ty + 138, 76, 20, Component.literal("Web 端口"));
		this.portBox.setMaxLength(5);
		int portVal = (int)num(this.data, "port");
		this.portBox.setValue(String.valueOf(portVal > 0 ? portVal : 18283));
		this.portBox.setEditable(!this.bool("webRunning"));
		this.addRenderableWidget(this.portBox);

		this.addRenderableWidget(Button.builder(Component.literal("应用端口"), b ->
			this.send("ns_port_set", this.portBox.getValue().trim()))
			.bounds(lx + 124, ty + 138, 76, 20).build());

		Button disconnect = Button.builder(Component.literal("断开同轴"), b -> this.send("ns_disconnect_coax", ""))
			.bounds(lx + 206, ty + 138, 86, 20).build();
		disconnect.active = this.bool("antennaLink");
		this.addRenderableWidget(disconnect);

		this.addRenderableWidget(Button.builder(Component.literal("刷新"), b -> this.send("ns_refresh", ""))
			.bounds(lx + 298, ty + 138, Math.max(50, this.w - 310), 20).build());

		// Row 3: clipboard helpers (never opens browser).
		int halfW = (innerW - 8) / 2;
		this.addRenderableWidget(Button.builder(Component.literal("复制总服务地址"), b -> {
			copyClipboard(this.str("browserUrl"), "已复制浏览器入口：" + this.str("browserUrl"));
			this.toast = "已复制到剪贴板：" + this.str("browserUrl");
			this.toastUntilMs = System.currentTimeMillis() + 5000L;
		}).bounds(lx + 12, ty + 164, halfW, 20).build());

		this.addRenderableWidget(Button.builder(Component.literal("复制本机直达链接"), b -> {
			copyClipboard(this.str("nodeUrl"), "已复制本机节点链接：" + this.str("nodeUrl"));
			this.toast = "已复制直达链接：" + this.str("nodeUrl");
			this.toastUntilMs = System.currentTimeMillis() + 5000L;
		}).bounds(lx + 12 + halfW + 8, ty + 164, halfW, 20).build());
	}

	private static void copyClipboard(String text, String okMsg) {
		try {
			long window = GLFW.glfwGetCurrentContext();
			GLFW.glfwSetClipboardString(window, text);
		} catch (Throwable ignored) {
		}
		// Overlay message via Minecraft client player if available.
		var mc = net.minecraft.client.Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.sendOverlayMessage(Component.literal(okMsg));
		}
	}

	private void send(String op, String arg) {
		long pos = this.data.has("pos") ? this.data.get("pos").getAsLong() : 0L;
		ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(pos, op, arg == null ? "" : arg));
	}

	@Override
	public void tick() {
		super.tick();
		if (++this.refreshTicks % 10 == 0) this.send("ns_refresh", "");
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
		int lx = this.left, ty = this.top;
		int rw = this.w - 28;
		g.fill(lx, ty, lx + this.w, ty + this.h, 0xFF10151C);
		g.fill(lx + 2, ty + 2, lx + this.w - 2, ty + this.h - 2, 0xFF1D2733);
		g.fill(lx + 3, ty + 3, lx + this.w - 3, ty + 21, 0xFF2A3747);
		g.text(this.font, this.getTitle().getString(), lx + 10, ty + 8, 0xFFE8EEF2, false);
		// Power LED on top bezel.
		g.fill(lx + this.w - 36, ty + 9, lx + this.w - 30, ty + 15, this.bool("powered") ? 0xFF4ADE80 : 0xFFF87171);

		// LCD screen region (y 24..106).
		g.fill(lx + 10, ty + 24, lx + this.w - 10, ty + 106, 0xFF061512);
		g.fill(lx + 12, ty + 26, lx + this.w - 12, ty + 104, 0xFF0A211C);
		int x = lx + 20;
		String modLine = this.bool("hasModule")
			? "模块: RTL2832U-R820T 已就绪  0.5–1766 MHz (含HF直采)"
			: "模块: 未安装（点下方「装入 SDR 模块」或手持模块右键本机）";
		g.text(this.font, this.font.plainSubstrByWidth(modLine, rw), x, ty + 29, this.bool("hasModule") ? 0xFF6FD1A8 : 0xFFFFC857, false);

		g.text(this.font, "分配的地址:", x, ty + 40, 0xFF8FB8C8, false);
		g.text(this.font, this.str("ip"), x + 72, ty + 40, 0xFF4ADE80, false);
		g.text(this.font, this.font.plainSubstrByWidth("Web 端口 " + (long)num(this.data, "effectivePort"), rw), lx + this.w - 122, ty + 40, 0xFF8FB8C8, false);

		String webLine = this.bool("webRunning")
			? "总服务器: 运行中  入口 http://127.0.0.1:" + (long)num(this.data, "effectivePort") + "/"
			: "总服务器: 未启动（点下方「开始总服务器」手动开启）";
		g.text(this.font, this.font.plainSubstrByWidth(webLine, rw), x, ty + 51, this.bool("webRunning") ? 0xFF6FD1A8 : 0xFFFFC857, false);

		String powerLine = String.format(Locale.ROOT, "供电: %s (%d/%d E, 耗 %d E/t)",
			this.bool("powered") ? "正常" : "未供电", (long)num(this.data, "energy"),
			(long)num(this.data, "capacity"), (long)num(this.data, "energyPerTick"));
		g.text(this.font, this.font.plainSubstrByWidth(powerLine, rw), x, ty + 62, this.bool("powered") ? 0xFF6FD1A8 : 0xFFFF8A65, false);

		String antLine = this.bool("antennaConnected")
			? String.format(Locale.ROOT, "天线: 已连接  馈线 %d m  SWR %.2f @ %s", (long)num(this.data, "coaxMeters"),
				num(this.data, "swr"), this.str("refFreqText"))
			: "天线: 未连接（同轴右键本机 ANT 口，再右键天线）";
		g.text(this.font, this.font.plainSubstrByWidth(antLine, rw), x, ty + 73, this.bool("antennaConnected") ? 0xFF6FD1A8 : 0xFFFFC857, false);

		String stats = String.format(Locale.ROOT, "在线节点 %d · Web 客户端 %d · 朝向 %s",
			(long)num(this.data, "onlineNodes"), (long)num(this.data, "webClients"), this.str("directionName"));
		g.text(this.font, this.font.plainSubstrByWidth(stats, rw), x, ty + 84, 0xFF7FA3B8, false);
		g.text(this.font, this.font.plainSubstrByWidth("浏览器入口 " + this.str("browserUrl"), rw), x, ty + 94, 0xFF38BDF8, false);

		g.text(this.font, "端口", lx + 14, ty + 144, 0xFF9FB3C8, false);
		g.text(this.font, this.font.plainSubstrByWidth("供电：PB-1 电源线接到本机  |  天线：同轴右键本机 ANT 再右键天线", rw), lx + 14, ty + 190, 0xFF9FB3C8, false);
		g.text(this.font, this.font.plainSubstrByWidth("浏览器打开上方入口地址，点列表中的「分配的地址」即可收听 WebSDR。", rw), lx + 14, ty + 200, 0xFF6FD1A8, false);
		if (System.currentTimeMillis() < this.toastUntilMs) {
			g.text(this.font, this.font.plainSubstrByWidth(this.toast, rw), lx + 14, ty + 211, 0xFF4ADE80, false);
		} else {
			g.text(this.font, this.font.plainSubstrByWidth("不会自动开浏览器/自启 Web；退出存档自动停止服务。", rw), lx + 14, ty + 211, 0xFF7F93A6, false);
		}

		super.extractRenderState(g, mouseX, mouseY, delta);
	}

	void update(JsonObject next) {
		String json = next.toString();
		if (json.equals(this.lastJson)) return;
		String nextKey = stateKey(next);
		this.data = next;
		this.lastJson = json;
		if (!nextKey.equals(this.lastKey)) {
			this.lastKey = nextKey;
			PanelEdits.reinitPreservingEdits(this, this::init);
		} else if (this.portBox != null && !this.portBox.isFocused()) {
			this.portBox.setEditable(!this.bool("webRunning"));
		}
	}

	private String str(String key) { return this.data.has(key) ? this.data.get(key).getAsString() : ""; }
	private double num(String key) { return this.data.has(key) ? this.data.get(key).getAsDouble() : 0.0; }
	private static double num(JsonObject o, String key) { return o.has(key) ? o.get(key).getAsDouble() : 0.0; }
	private static boolean b(JsonObject o, String key) { return o.has(key) && o.get(key).getAsBoolean(); }
	private boolean bool(String key) { return b(this.data, key); }
}
