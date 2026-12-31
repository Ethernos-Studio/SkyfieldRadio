package skyfield.fabric.client;

import com.google.gson.JsonObject;
import java.math.BigDecimal;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import skyfield.fabric.SkyfieldPackets;

/**
 * Realistic front-panel UI prototype for the placed F1-111 VHF transceiver
 * (skyfield:transceiver only; F1-111M handheld and HF rigs keep their own screens).
 *
 * <p>Only the recessed LCD area changes content (VFO page, parameter menu, memory
 * channels, RF/antenna status, direct frequency entry). All hardware controls outside
 * the LCD — six softkeys labelled by the LCD bottom row, 3x4 numeric keypad, MENU/FREQ
 * function keys, VFO knob and PTT/MIC keys — stay in fixed positions. Rendered in
 * unscaled integer coordinates so MC 26.2 glyph quads stay crisp.
 */
final class F111Screen extends Screen {
	private static final int W = 380, H = 232;
	private static final int LCD_X = 17, LCD_Y = 25, LCD_W = 346, LCD_H = 106;
	private static final int MENU_COUNT = 5;

	private static final int C_EDGE_HI = 0xFF525C66, C_EDGE_LO = 0xFF12161A;
	private static final int C_KEY_DOWN = 0xFF252B32;
	private static final int C_LCD_BG = 0xFF0C1A1F, C_LCD_BORDER = 0xFF21414A, C_LCD_TAB = 0xFF17353E;
	private static final int C_LCD_SEL = 0xFF1C4853, C_MINT = 0xFF67E8B5, C_MINT_HI = 0xFFA8F5D2;
	private static final int C_MINT_DIM = 0xFF5D9B88, C_TEXT = 0xFFDBE6EE, C_TEXT_DIM = 0xFF8A99A8;
	private static final int C_AMBER = 0xFFFFB74D, C_RED = 0xFFFF5F52, C_GHOST = 0xFF142C33;

	private JsonObject data;
	private String lastJson;
	private int left, top;

	private int page = 0;               // 0 VFO, 1 menu, 2 memory, 3 RF detail, 4 repeater/CTCSS
	private boolean freqEntry = false;
	private String entryBuf = "";
	private int entryTarget = 0;        // 0 main freq, 1 RX freq, 2 TX freq, 3 TX CTCSS Hz, 4 RX CTCSS Hz
	private int entryReturnPage = 0;
	private int memSel = 0, menuSel = 0, rptSel = 0;
	private float knobAngleDeg = 35f;
	private String flashMsg = "";
	private long flashUntilMs = 0L;
	private String pressedId = null;
	private long pressedUntilMs = 0L;

	F111Screen(JsonObject data) {
		super(Component.literal(data.has("model") ? data.get("model").getAsString() : "Skyfield™ F1-111"));
		this.data = data;
		this.lastJson = data.toString();
	}

	@Override
	protected void init() {
		super.init();
		this.left = (this.width - W) / 2;
		this.top = (this.height - H) / 2;
		syncMic();
	}

	private long pos() { return data.has("pos") ? data.get("pos").getAsLong() : 0L; }

	private void syncMic() {
		RadioMic.update(pos(), bool("transmitting") && bool("microphoneEnabled"));
	}

	private void send(String op) { send(op, ""); }

	private void send(String op, String arg) {
		ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(pos(), op, arg));
	}

	@Override
	public void onClose() {
		long p = pos();
		RadioMic.update(p, false);
		QuickPtt.clearActivePos(p);
		ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(p, "ui_closed", ""));
		RadioAudio.stop();
		super.onClose();
	}

	@Override
	public void removed() {
		RadioMic.update(pos(), false);
		QuickPtt.clearActivePos(pos());
		super.removed();
	}

	void update(JsonObject next) {
		String json = next.toString();
		if (json.equals(this.lastJson)) return;
		this.data = next;
		this.lastJson = json;
		syncMic();
	}

	private String str(String k) { return data.has(k) ? data.get(k).getAsString() : ""; }
	private double num(String k) { return data.has(k) ? data.get(k).getAsDouble() : 0.0; }
	private boolean bool(String k) { return data.has(k) && data.get(k).getAsBoolean(); }

	private long bandLowHz() { return data.has("bandLowHz") ? (long) num("bandLowHz") : 144_000_000L; }
	private long bandHighHz() { return data.has("bandHighHz") ? (long) num("bandHighHz") : 148_000_000L; }

	// ---------------- Input ----------------

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		if (freqEntry) return true;
		if (page == 1) menuSel = (menuSel + (sy > 0 ? -1 : 1) + MENU_COUNT) % MENU_COUNT;
		else if (page == 2) memSel = (memSel + (sy > 0 ? -1 : 1) + 6) % 6;
		else if (page == 4) rptSel = (rptSel + (sy > 0 ? -1 : 1) + 5) % 5;
		else tuneStep(sy > 0 ? 1 : -1);
		return true;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() != 0) return super.mouseClicked(event, doubleClick);
		double x = event.x() - left, y = event.y() - top;

		if (in(x, y, 350, 6, 20, 14)) { onClose(); return true; }

		for (int i = 0; i < 6; i++) {
			if (in(x, y, softX(i), 136, 55, 12)) { pressVisual("soft" + i); onSoftkey(i); return true; }
		}

		if (!freqEntry && page == 2) {
			for (int r = 0; r < 6; r++) {
				if (in(x, y, 21, 42 + r * 12, 338, 11)) {
					if (memSel == r || doubleClick) recallMemory(r);
					else memSel = r;
					return true;
				}
			}
		} else if (!freqEntry && page == 1) {
			for (int r = 0; r < MENU_COUNT; r++) {
				int ry = 43 + r * 13;
				if (in(x, y, 21, ry, 338, 12)) {
					boolean wasSelected = menuSel == r;
					menuSel = r;
					if (in(x, y, 258, ry, 30, 12)) menuAdjust(r, -1);
					else if (in(x, y, 326, ry, 32, 12)) menuAdjust(r, 1);
					else if (r == MENU_COUNT - 1 && doubleClick) openEntry();
					else if (wasSelected && doubleClick) menuToggle(r);
					return true;
				}
			}
		} else if (!freqEntry && page == 4) {
			for (int r = 0; r < 5; r++) {
				int ry = 42 + r * 14;
				if (in(x, y, 21, ry, 338, 12)) {
					boolean wasSelected = rptSel == r;
					rptSel = r;
					if (in(x, y, 240, ry, 28, 12)) rptAdjust(r, -1);
					else if (in(x, y, 334, ry, 25, 12)) rptAdjust(r, 1);
					else if (wasSelected && doubleClick) rptActivate(r);
					return true;
				}
			}
		}

		// Numeric keypad 3x4: 1..9, ., 0, ENT (x=14/66/118 w=46, y=152+r*19 h=16).
		String[][] pad = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {".", "0", "ENT"}};
		for (int r = 0; r < 4; r++) {
			for (int c = 0; c < 3; c++) {
				if (in(x, y, 14 + c * 52, 152 + r * 19, 46, 16)) {
					String label = pad[r][c];
					pressVisual("key_" + label);
					if ("ENT".equals(label)) onEnterKey();
					else onDigitKey(label);
					return true;
				}
			}
		}

		if (in(x, y, 172, 152, 41, 16)) { pressVisual("menu"); onMenuButton(); return true; }
		if (in(x, y, 217, 152, 41, 16)) { pressVisual("freq"); openEntry(); return true; }
		if (in(x, y, 172, 171, 41, 16)) { pressVisual("vd"); tuneStep(-1); return true; }
		if (in(x, y, 217, 171, 41, 16)) { pressVisual("vu"); tuneStep(1); return true; }
		if (in(x, y, 172, 190, 41, 16)) { pressVisual("mem"); freqEntry = false; page = 2; return true; }
		if (in(x, y, 217, 190, 41, 16)) { pressVisual("clr"); onClr(); return true; }
		if (in(x, y, 172, 209, 86, 16)) { pressVisual("exit"); onExit(); return true; }

		if (Math.hypot(x - 290, y - 182) <= 22) {
			pressVisual("knob");
			tuneStep(x < 290 ? -1 : 1);
			return true;
		}
		if (in(x, y, 316, 152, 52, 42)) { pressVisual("ptt"); send("ptt"); return true; }
		if (in(x, y, 316, 199, 52, 16)) { pressVisual("mic"); send("mic_toggle"); return true; }
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (k >= 48 && k <= 57) { onDigitKey(String.valueOf(k - 48)); return true; }
		if (k >= 320 && k <= 329) { onDigitKey(String.valueOf(k - 320)); return true; }
		if (k == 46 || k == 330) { onDigitKey("."); return true; }
		if (k == 257 || k == 335) { onEnterKey(); return true; }
		if (k == 259) { onClr(); return true; }
		if (k == 256) {
			if (freqEntry || page != 0) onExit();
			else onClose();
			return true;
		}
		if (k == 265) {
			if (freqEntry) return true;
			if (page == 1) menuSel = (menuSel + MENU_COUNT - 1) % MENU_COUNT;
			else if (page == 2) memSel = (memSel + 5) % 6;
			else if (page == 4) rptSel = (rptSel + 4) % 5;
			else tuneStep(1);
			return true;
		}
		if (k == 264) {
			if (freqEntry) return true;
			if (page == 1) menuSel = (menuSel + 1) % MENU_COUNT;
			else if (page == 2) memSel = (memSel + 1) % 6;
			else if (page == 4) rptSel = (rptSel + 1) % 5;
			else tuneStep(-1);
			return true;
		}
		if (k == 263) { if (!freqEntry && page == 1) menuAdjust(menuSel, -1); else if (!freqEntry && page == 4) rptAdjust(rptSel, -1); else tuneStep(-1); return true; }
		if (k == 262) { if (!freqEntry && page == 1) menuAdjust(menuSel, 1); else if (!freqEntry && page == 4) rptAdjust(rptSel, 1); else tuneStep(1); return true; }
		return super.keyPressed(event);
	}

	private static boolean in(double px, double py, double x, double y, double w, double h) {
		return px >= x && px < x + w && py >= y && py < y + h;
	}

	private static int softX(int i) { return 19 + i * 57; }

	private void pressVisual(String id) {
		this.pressedId = id;
		this.pressedUntilMs = System.currentTimeMillis() + 130L;
	}

	private void flash(String msg) {
		this.flashMsg = msg;
		this.flashUntilMs = System.currentTimeMillis() + 2800L;
	}

	private boolean flashActive() {
		return flashMsg != null && !flashMsg.isEmpty() && System.currentTimeMillis() < flashUntilMs;
	}

	private void tuneStep(int dir) {
		if (freqEntry) return;
		if (page == 4) { rptAdjust(rptSel, dir); return; }
		knobAngleDeg = (knobAngleDeg + dir * 12.5f) % 360f;
		send(dir < 0 ? "vfo_down" : "vfo_up");
	}

	private void openEntryFor(int target, int returnPage) {
		freqEntry = true;
		entryBuf = "";
		entryTarget = target;
		entryReturnPage = returnPage;
		flashMsg = "";
	}

	private void rptAdjust(int row, int dir) {
		long step = (long) num("tuneStepHz");
		if (step <= 0) step = 12_500L;
		switch (row) {
			case 0 -> send("repeater_split");
			case 1 -> {
				long hz = Math.round(num("rxFrequencyHz")) + dir * step;
				send("rx_freq_set", String.format(Locale.ROOT, "%.6f", hz / 1_000_000.0));
			}
			case 2 -> {
				long hz = (long) num("frequencyHz") + dir * step;
				send("tx_freq_set", String.format(Locale.ROOT, "%.6f", hz / 1_000_000.0));
			}
			case 3 -> send("ctcss_tx_step", dir >= 0 ? "1" : "-1");
			case 4 -> send("ctcss_rx_step", dir >= 0 ? "1" : "-1");
			default -> { }
		}
	}

	private void rptActivate(int row) {
		switch (row) {
			case 0 -> send("repeater_split");
			case 1 -> openEntryFor(1, 4);
			case 2 -> openEntryFor(2, 4);
			case 3 -> openEntryFor(3, 4);
			case 4 -> openEntryFor(4, 4);
			default -> { }
		}
	}

	private void onDigitKey(String s) {
		if (!freqEntry) {
			int target = 0, ret = 0;
			if (page == 4) {
				ret = 4;
				target = switch (rptSel) {
					case 2 -> 2;
					case 3 -> 3;
					case 4 -> 4;
					default -> 1;
				};
			}
			openEntryFor(target, ret);
			entryBuf = s.equals(".") ? "0." : s;
			return;
		}
		if (".".equals(s)) {
			if (entryBuf.contains(".")) return;
			if (entryBuf.isEmpty()) s = "0";
		}
		if (entryBuf.length() < 10) entryBuf += s;
	}

	private double parseEntryMhz() {
		try {
			String t = entryBuf.trim();
			if (t.isEmpty() || t.equals(".")) return Double.NaN;
			if (t.contains(".")) return Double.parseDouble(t);
			if (t.length() > 3) return Double.parseDouble(new StringBuilder(t).insert(3, '.').toString());
			return Double.parseDouble(t);
		} catch (NumberFormatException e) {
			return Double.NaN;
		}
	}

	private void onEnterKey() {
		if (freqEntry) {
			int target = entryTarget;
			if (target >= 3) {
				double hz;
				try { hz = entryBuf.trim().isEmpty() ? 0.0 : Double.parseDouble(entryBuf.trim()); }
				catch (NumberFormatException e) { flash("输入无效"); return; }
				if (hz != 0.0 && (hz < 67.0 || hz > 254.1)) { flash("亚音频范围 67–254.1 Hz 或 0"); return; }
				send(target == 3 ? "ctcss_tx_set" : "ctcss_rx_set", String.format(Locale.ROOT, "%.1f", hz));
				freqEntry = false;
				entryBuf = "";
				page = entryReturnPage;
				flash("亚音频已设定");
				return;
			}
			double mhz = parseEntryMhz();
			if (!Double.isFinite(mhz)) { flash("输入无效"); return; }
			long hz = Math.round(mhz * 1_000_000.0);
			if (hz < bandLowHz() || hz > bandHighHz()) {
				flash("超出波段范围");
				return;
			}
			String arg = String.format(Locale.ROOT, "%.6f", mhz);
			if (target == 1) send("rx_freq_set", arg);
			else if (target == 2) send("tx_freq_set", arg);
			else send("set_frequency", arg);
			freqEntry = false;
			entryBuf = "";
			page = entryReturnPage;
			flash(target == 1 ? "下行 RX 已设定" : target == 2 ? "上行 TX 已设定" : "频率已设定");
			return;
		}
		if (page == 1) menuToggle(menuSel);
		else if (page == 2) recallMemory(memSel);
		else if (page == 4) rptActivate(rptSel);
	}

	private void onClr() {
		if (freqEntry) {
			if (entryBuf.isEmpty()) { freqEntry = false; return; }
			entryBuf = entryBuf.substring(0, entryBuf.length() - 1);
			flashMsg = "";
		} else {
			onExit();
		}
	}

	private void onMenuButton() {
		if (freqEntry) { freqEntry = false; entryBuf = ""; }
		page = (page == 0) ? 1 : 0;
	}

	private void openEntry() {
		if (page == 4) {
			rptActivate(rptSel == 0 ? 1 : rptSel);
			return;
		}
		openEntryFor(0, 0);
	}

	private void onExit() {
		if (freqEntry) {
			freqEntry = false;
			entryBuf = "";
			page = entryReturnPage;
			flashMsg = "";
		} else page = 0;
	}

	private String[] softLabels() {
		if (freqEntry) {
			if (entryTarget >= 3) return new String[]{"取消", "退格", "确定", "88.5", "100.0", "OFF"};
			return new String[]{"取消", "退格", "确定", "145.0", "145.5", "146.0"};
		}
		return switch (page) {
			case 1 -> new String[]{"◀ 减", "增 ▶", "切换", "上移", "下移", "返回"};
			case 2 -> new String[]{"调入", "存入", "清除", "上移", "下移", "返回"};
			case 3 -> new String[]{"频率", "信道", "菜单", "刷新", "步进+", "返回"};
			case 4 -> new String[]{"同频", "-0.6M", "+0.6M", "-5M", "+5M", "返回"};
			default -> new String[]{"模式", "中继", "信道", "菜单", "输频", "状态"};
		};
	}

	private void onSoftkey(int i) {
		if (freqEntry) {
			switch (i) {
				case 0 -> onExit();
				case 1 -> onClr();
				case 2 -> onEnterKey();
				case 3 -> quickEntryFreq(entryTarget >= 3 ? "88.5" : "145.000");
				case 4 -> quickEntryFreq(entryTarget >= 3 ? "100.0" : "145.500");
				case 5 -> {
					if (entryTarget >= 3) quickEntryFreq("0");
					else quickEntryFreq("146.000");
				}
			}
			return;
		}
		switch (page) {
			case 1 -> {
				switch (i) {
					case 0 -> menuAdjust(menuSel, -1);
					case 1 -> menuAdjust(menuSel, 1);
					case 2 -> menuToggle(menuSel);
					case 3 -> menuSel = (menuSel + MENU_COUNT - 1) % MENU_COUNT;
					case 4 -> menuSel = (menuSel + 1) % MENU_COUNT;
					case 5 -> page = 0;
				}
			}
			case 2 -> {
				switch (i) {
					case 0 -> recallMemory(memSel);
					case 1 -> { send("mem_store", String.valueOf(memSel)); flash("已存入 M" + (memSel + 1)); }
					case 2 -> { send("mem_clear", String.valueOf(memSel)); flash("已清空 M" + (memSel + 1)); }
					case 3 -> memSel = (memSel + 5) % 6;
					case 4 -> memSel = (memSel + 1) % 6;
					case 5 -> page = 0;
				}
			}
			case 3 -> {
				switch (i) {
					case 0 -> openEntry();
					case 1 -> page = 2;
					case 2 -> page = 1;
					case 3 -> { send("refresh"); flash("已刷新"); }
					case 4 -> tuneStep(1);
					case 5 -> page = 0;
				}
			}
			case 4 -> {
				switch (i) {
					case 0 -> { send("repeater_offset", "0"); flash("已切回同频收发"); }
					case 1 -> { send("repeater_offset", "-0.6"); flash("上行 = 下行 -0.6 MHz"); }
					case 2 -> { send("repeater_offset", "0.6"); flash("上行 = 下行 +0.6 MHz"); }
					case 3 -> { send("repeater_offset", "-5"); flash("上行 = 下行 -5 MHz"); }
					case 4 -> { send("repeater_offset", "5"); flash("上行 = 下行 +5 MHz"); }
					case 5 -> page = 0;
				}
			}
			default -> {
				switch (i) {
					case 0 -> send("mode");
					case 1 -> page = 4;
					case 2 -> page = 2;
					case 3 -> page = 1;
					case 4 -> openEntry();
					case 5 -> page = 3;
				}
			}
		}
	}

	private void quickEntryFreq(String mhzText) {
		entryBuf = mhzText;
		onEnterKey();
	}

	private void recallMemory(int slot) {
		long f = memFreq(slot);
		if (f <= 0) { flash("M" + (slot + 1) + " 为空信道"); return; }
		send("mem_recall", String.valueOf(slot));
		freqEntry = false;
		page = 0;
		flash("已调入 M" + (slot + 1));
	}

	private long memFreq(int i) {
		if (data.has("memFreq") && data.get("memFreq").isJsonArray()) {
			var a = data.getAsJsonArray("memFreq");
			if (i < a.size()) return a.get(i).getAsLong();
		}
		return 0L;
	}

	private String memMode(int i) {
		if (data.has("memMode") && data.get("memMode").isJsonArray()) {
			var a = data.getAsJsonArray("memMode");
			if (i < a.size()) return a.get(i).getAsString();
		}
		return "FM";
	}

	private int activeMemIndex() {
		long f = (long) num("frequencyHz");
		for (int i = 0; i < 6; i++) if (memFreq(i) == f && memFreq(i) > 0) return i;
		return -1;
	}

	private void menuAdjust(int idx, int dir) {
		switch (idx) {
			case 0 -> send("mode_set", "FM".equals(str("mode")) ? "NFM" : "FM");
			case 1 -> send("power_set", num("power") < 7.5 ? "10" : "5");
			case 2 -> send("mic_toggle");
			case 3 -> send("ptt");
			case 4 -> openEntry();
		}
	}

	private void menuToggle(int idx) { menuAdjust(idx, 1); }

	// ---------------- Rendering (unscaled integer coords) ----------------

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float d) {
		g.fill(0, 0, this.width, this.height, 0xC8000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		int mxL = (int)Math.round(mx - left), myL = (int)Math.round(my - top);

		// Chassis body and bevels.
		g.fillGradient(left, top, left + W, top + H, 0xFF2E353D, 0xFF1F242A);
		g.fill(left, top, left + W, top + 1, C_EDGE_HI);
		g.fill(left, top, left + 1, top + H, C_EDGE_HI);
		g.fill(left, top + H - 1, left + W, top + H, C_EDGE_LO);
		g.fill(left + W - 1, top, left + W, top + H, C_EDGE_LO);
		g.outline(left + 1, top + 1, W - 2, H - 2, 0xFF39424B);
		screw(g, 5, 5); screw(g, 370, 5); screw(g, 5, 222); screw(g, 370, 222);

		text(g, str("model"), 20, 10, C_TEXT);
		text(g, "VHF 2m · FM/NFM", 150, 10, C_TEXT_DIM);
		key(g, 350, 6, 20, 14, "×", "close", 0, false, in(mxL, myL, 350, 6, 20, 14));

		// Recessed LCD bezel and screen.
		g.fill(left + 13, top + 22, left + 367, top + 133, 0xFF0A0E11);
		g.fill(left + 14, top + 23, left + 366, top + 132, 0xFF131A20);
		g.fill(left + LCD_X, top + LCD_Y, left + LCD_X + LCD_W, top + LCD_Y + LCD_H, C_LCD_BG);
		g.fill(left + LCD_X, top + LCD_Y, left + LCD_X + LCD_W, top + LCD_Y + 1, 0xFF071115);
		g.outline(left + LCD_X, top + LCD_Y, LCD_W, LCD_H, C_LCD_BORDER);

		// LCD content (only this region changes with page).
		drawLcd(g);

		// Six fixed physical softkeys under the LCD (blank keycaps labelled by LCD).
		for (int i = 0; i < 6; i++) {
			key(g, softX(i), 136, 55, 12, "", "soft" + i, 0, false, in(mxL, myL, softX(i), 136, 55, 12));
		}

		// Fixed numeric keypad 3x4.
		String[][] pad = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {".", "0", "ENT"}};
		for (int r = 0; r < 4; r++) {
			for (int c = 0; c < 3; c++) {
				String label = pad[r][c];
				key(g, 14 + c * 52, 152 + r * 19, 46, 16, label, "key_" + label, label.equals("ENT") ? 2 : 0, false,
					in(mxL, myL, 14 + c * 52, 152 + r * 19, 46, 16));
			}
		}

		// Fixed function keys.
		key(g, 172, 152, 41, 16, "MENU", "menu", 1, page != 0 && !freqEntry, in(mxL, myL, 172, 152, 41, 16));
		key(g, 217, 152, 41, 16, "FREQ", "freq", 1, freqEntry, in(mxL, myL, 217, 152, 41, 16));
		key(g, 172, 171, 41, 16, "VFO-", "vd", 0, false, in(mxL, myL, 172, 171, 41, 16));
		key(g, 217, 171, 41, 16, "VFO+", "vu", 0, false, in(mxL, myL, 217, 171, 41, 16));
		key(g, 172, 190, 41, 16, "MEM", "mem", 1, page == 2, in(mxL, myL, 172, 190, 41, 16));
		key(g, 217, 190, 41, 16, "CLR", "clr", 0, false, in(mxL, myL, 217, 190, 41, 16));
		key(g, 172, 209, 86, 16, "EXIT", "exit", 0, false, in(mxL, myL, 172, 209, 86, 16));

		drawKnob(g);
		for (int i = 0; i < 4; i++) {
			int y = 216 + i * 4;
			g.fill(left + 268, top + y, left + 310, top + y + 2, 0xFF151A1E);
			g.fill(left + 268, top + y + 2, left + 310, top + y + 3, 0xFF3B444D);
		}

		boolean tx = bool("transmitting");
		boolean mic = bool("microphoneEnabled");
		key(g, 316, 152, 52, 42, "PTT", "ptt", 3, tx, in(mxL, myL, 316, 152, 52, 42));
		led(g, 359, 157, tx ? C_RED : 0xFF3A2422);
		key(g, 316, 199, 52, 16, "MIC", "mic", 0, false, in(mxL, myL, 316, 199, 52, 16));
		led(g, 359, 203, mic ? C_MINT : 0xFF2B332F);

		super.extractRenderState(g, mx, my, delta);
	}

	private void drawKnob(GuiGraphicsExtractor g) {
		int cx = left + 290, cy = top + 182;
		disc(g, cx, cy, 22, 0xFF11161A);
		disc(g, cx, cy, 20, 0xFF49535E);
		disc(g, cx, cy, 18, 0xFF2D343C);
		for (int k = 0; k < 24; k++) {
			double a = Math.toRadians(k * 15.0);
			int tx = cx + (int)Math.round(Math.cos(a) * 19);
			int ty = cy + (int)Math.round(Math.sin(a) * 19);
			g.fill(tx - 1, ty - 1, tx + 1, ty + 1, k % 2 == 0 ? 0xFF68737E : 0xFF1E242A);
		}
		disc(g, cx, cy, 13, 0xFF3B434C);
		disc(g, cx, cy, 11, 0xFF313942);
		double rad = Math.toRadians(knobAngleDeg - 90.0);
		for (double r = 4; r <= 11; r += 1.5) {
			int px = cx + (int)Math.round(Math.cos(rad) * r);
			int py = cy + (int)Math.round(Math.sin(rad) * r);
			g.fill(px - 1, py - 1, px + 1, py + 1, C_AMBER);
		}
		g.centeredText(font, "VFO", cx, top + 206, C_TEXT_DIM);
	}

	private void screw(GuiGraphicsExtractor g, int dx, int dy) {
		int x = left + dx, y = top + dy;
		g.fill(x, y, x + 5, y + 5, 0xFF5B656F);
		g.fill(x + 1, y + 1, x + 4, y + 4, 0xFF2A3036);
		g.fill(x + 1, y + 2, x + 4, y + 3, 0xFF161A1E);
	}

	private void led(GuiGraphicsExtractor g, int dx, int dy, int color) {
		int x = left + dx, y = top + dy;
		g.fill(x - 1, y - 1, x + 5, y + 5, 0xFF14191D);
		g.fill(x, y, x + 4, y + 4, color);
	}

	private void key(GuiGraphicsExtractor g, int dx, int dy, int w, int h, String label, String id, int style,
			boolean activeState, boolean hover) {
		int x = left + dx, y = top + dy;
		long now = System.currentTimeMillis();
		boolean pressed = id.equals(this.pressedId) && now < pressedUntilMs;
		int off = pressed ? 1 : 0;
		if (!pressed) g.fill(x, y + 2, x + w, y + h + 2, 0xFF101418);

		int body = switch (style) {
			case 1 -> activeState ? 0xFF2D5A63 : 0xFF2C474F;
			case 2 -> 0xFF2E5245;
			case 3 -> activeState ? 0xFF8A3A30 : 0xFF523333;
			default -> activeState ? 0xFF2D4D55 : 0xFF363E47;
		};
		if (hover && !pressed) body = style == 3 ? (activeState ? 0xFFA3473A : 0xFF674040) : 0xFF4A5560;
		if (pressed) body = C_KEY_DOWN;

		g.fill(x, y + off, x + w, y + h + off, body);
		g.fill(x, y + off, x + w, y + off + 1, activeState || style == 2 ? 0xFF6AC7A4 : C_EDGE_HI);
		g.fill(x, y + h - 1 + off, x + w, y + h + off, C_EDGE_LO);
		g.fill(x, y + off, x + 1, y + h + off, 0xFF59636E);
		g.fill(x + w - 1, y + off, x + w, y + h + off, 0xFF1A1F25);
		if (activeState && style != 3) g.fill(x + 3, y + h - 2 + off, x + w - 3, y + h - 1 + off, C_MINT);

		if (!label.isEmpty()) {
			if (label.equals(".")) {
				g.fill(x + w / 2 - 1, y + off + h - 5, x + w / 2 + 2, y + off + h - 2, C_TEXT);
			} else {
				int tw = font.width(label);
				g.text(font, label, x + (w - tw) / 2, y + off + (h - 9) / 2, C_TEXT, false);
			}
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ---------------- LCD content ----------------

	private void drawLcd(GuiGraphicsExtractor g) {
		drawLcdTopBar(g);
		if (freqEntry) drawEntryPage(g);
		else if (page == 1) drawMenuPage(g);
		else if (page == 2) drawMemoryPage(g);
		else if (page == 3) drawDetailPage(g);
		else if (page == 4) drawRepeaterPage(g);
		else drawMainPage(g);

		// Bottom softkey tabs inside LCD, aligned 1:1 with the physical softkeys below.
		String[] labels = softLabels();
		for (int i = 0; i < 6; i++) {
			int x = left + softX(i), w = 55, y = top + 115, h = 14;
			boolean hot = (freqEntry && i == 2) || (!freqEntry && page != 0 && i == 5);
			g.fill(x, y, x + w, y + h, hot ? C_LCD_SEL : C_LCD_TAB);
			g.fill(x, y + h - 1, x + w, y + h, hot ? C_AMBER : 0xFF2E5E6B);
			String s = font.plainSubstrByWidth(labels[i], w - 4);
			g.text(font, s, x + (w - font.width(s)) / 2, y + 2, hot ? C_MINT_HI : C_MINT, false);
		}
	}

	private void drawLcdTopBar(GuiGraphicsExtractor g) {
		String mode = str("mode");
		int bx = left + 23, by = top + 28, bw = font.width(mode) + 8;
		g.fill(bx, by, bx + bw, by + 11, C_MINT);
		text(g, mode, 27, 29, 0xFF0A221B);

		int am = activeMemIndex();
		if (am >= 0) text(g, "M" + (am + 1), 62, 29, C_AMBER);
		else text(g, "VFO-A", 62, 29, C_MINT_DIM);

		String tag;
		int tagColor = C_AMBER;
		if (flashActive()) tag = flashMsg;
		else {
			tag = switch (page) {
				case 1 -> "参数菜单";
				case 2 -> "存储信道";
				case 3 -> "电台状态";
				case 4 -> "中继与亚音频";
				default -> freqEntry ? "频率直输" : (page == 0 && bool("repeaterSplit") ? "中继异频" : "");
			};
		}
		if (!tag.isEmpty()) text(g, font.plainSubstrByWidth(tag, 104), 104, 29, tagColor);

		boolean ant = bool("antennaConnected");
		text(g, ant ? "ANT" : "NO ANT", 218, 29, ant ? C_MINT : C_RED);
		g.fill(left + 259, top + 31, left + 265, top + 37, bool("transmitting") ? C_RED : 0xFF24433B);
		text(g, bool("transmitting") ? "TX" : "RX", 268, 29, bool("transmitting") ? C_AMBER : C_MINT_DIM);

		long cap = Math.max(1L, (long) num("capacity"));
		int pct = (int)Math.round(num("energy") * 100.0 / cap);
		text(g, String.format(Locale.ROOT, "%d%%", pct), 328, 29, pct < 20 ? C_AMBER : C_MINT_DIM);
	}

	private void drawMainPage(GuiGraphicsExtractor g) {
		long mainHz = bool("repeaterSplit") ? (long) num("rxFrequencyHz") : (long) num("frequencyHz");
		String freqStr = formatFreqDigits(mainHz);
		sevenSegmentText(g, freqStr, left + 27, top + 44, 15, 29, 3, C_MINT, C_GHOST);
		text(g, "MHz", 27, 77, C_MINT_HI);
		if (bool("repeaterSplit")) {
			text(g, String.format(Locale.ROOT, "TX %.3f", num("frequencyHz") / 1e6), 62, 77, C_AMBER);
		} else {
			text(g, String.format(Locale.ROOT, "步进 %.1f kHz", num("tuneStepHz") / 1000.0), 62, 77, C_MINT_DIM);
		}

		int mx = 194, mw = 158;
		text(g, bool("transmitting") ? "发射功率 PWR" : "接收信号 S 表", mx, 43, bool("transmitting") ? C_AMBER : C_MINT_DIM);
		int segs = 20, sw = 6, gap = 1, lit = 0;
		if (bool("transmitting")) {
			double ratio = num("maxPower") > 0 ? num("power") / num("maxPower") : 0.5;
			lit = Math.max(1, Math.min(segs, (int)Math.round(ratio * segs)));
		} else if (bool("hasSignal")) {
			lit = Math.max(1, Math.min(segs, (int)Math.round((num("signalDbm") + 120.0) / 80.0 * segs)));
		}
		for (int i = 0; i < segs; i++) {
			int x = left + mx + i * (sw + gap);
			int col = i < lit ? (i < 11 ? C_MINT : (i < 16 ? C_AMBER : C_RED)) : C_GHOST;
			g.fill(x, top + 53, x + sw, top + 63, col);
		}
		text(g, "S1", mx, 66, C_MINT_DIM);
		text(g, "S5", mx + 28, 66, C_MINT_DIM);
		text(g, "S9", mx + 62, 66, C_MINT_DIM);
		text(g, "+40", mx + 134, 66, C_MINT_DIM);

		if (bool("transmitting")) {
			text(g, String.format(Locale.ROOT, "天线端 %.1f W", num("effectivePowerWatts")), mx, 78, C_MINT_HI);
		} else if (bool("hasSignal")) {
			text(g, font.plainSubstrByWidth(str("sMeterText") + " · " + (int)Math.round(num("signalDbm")) + " dBm", mw), mx, 78, C_MINT_HI);
		} else {
			text(g, "静噪 · 无信号", mx, 78, C_MINT_DIM);
		}

		boolean allowed = bool("allowed");
		text(g, font.plainSubstrByWidth(str("status"), 328), 25, 90, allowed ? C_MINT : C_AMBER);
		String line2;
		if (bool("antennaConnected")) {
			line2 = String.format(Locale.ROOT, "馈线损耗 %.2f dB · 馈线 %d m", num("feedlineLossDb"), (int)num("coaxMeters"));
		} else {
			line2 = "未接天线馈线";
		}
		text(g, font.plainSubstrByWidth(line2, 328), 25, 102, bool("antennaConnected") ? C_MINT_DIM : C_AMBER);
	}

	private void drawEntryPage(GuiGraphicsExtractor g) {
		text(g, entryTarget >= 3 ? "输入亚音频 Hz（67–254.1，0 关闭）" : "数字键输入频率 · ENT 确认 · CLR 退格", 25, 43, C_MINT_HI);

		String disp = entryBuf;
		if (entryTarget < 3 && !disp.contains(".") && disp.length() > 3) {
			disp = disp.substring(0, 3) + "." + disp.substring(3);
		}
		if (disp.isEmpty()) disp = " ";
		if (disp.length() > 9) disp = disp.substring(disp.length() - 9);
		int cursorX = drawSevenSegFit(g, disp, left + 28, top + 58, 308, C_MINT_HI, C_GHOST);
		if ((System.currentTimeMillis() / 500L) % 2L == 0L) {
			int cx = Math.min(cursorX, left + 344);
			g.fill(cx, top + 87, cx + 9, top + 90, C_AMBER);
		}

		if (entryTarget >= 3) {
			double hzVal = 0.0;
			try { if (!entryBuf.trim().isEmpty()) hzVal = Double.parseDouble(entryBuf.trim()); } catch (NumberFormatException ignored) { }
			boolean ok = hzVal == 0.0 || (hzVal >= 67.0 && hzVal <= 254.1);
			text(g, String.format(Locale.ROOT, ok ? "→ %.1f Hz（ENT 确认，0 为关闭）" : "→ 超出范围（需 67–254.1 Hz 或 0）", hzVal), 25, 100, ok ? C_MINT : C_AMBER);
			return;
		}
		double mhz = parseEntryMhz();
		if (Double.isFinite(mhz)) {
			long hz = Math.round(mhz * 1_000_000.0);
			boolean inBand = hz >= bandLowHz() && hz <= bandHighHz();
			String info = inBand
				? String.format(Locale.ROOT, "→ %.4f MHz（可按 ENT 确认）", hz / 1e6)
				: String.format(Locale.ROOT, "→ %.4f MHz（超出台内波段）", mhz);
			text(g, font.plainSubstrByWidth(info, 328), 25, 100, inBand ? C_MINT : C_AMBER);
		} else {
			text(g, "示例：输入 145500 → 145.500 MHz", 25, 100, C_MINT_DIM);
		}
	}

	private void drawMenuPage(GuiGraphicsExtractor g) {
		String[] names = {"发射模式", "发射功率", "麦克风", "发射状态 PTT", "频率直输"};
		String[] vals = {
			str("mode"),
			String.format(Locale.ROOT, "%.0f W", num("power")),
			bool("microphoneEnabled") ? "开启" : "关闭",
			bool("transmitting") ? "发射中" : "待机",
			"进入 >"
		};
		for (int r = 0; r < MENU_COUNT; r++) {
			int y = 43 + r * 13;
			boolean sel = r == menuSel;
			if (sel) g.fill(left + 21, top + y, left + 359, top + y + 12, C_LCD_SEL);
			text(g, (sel ? "> " : "  ") + names[r], 25, y + 1, sel ? C_MINT_HI : C_MINT);
			if (r < MENU_COUNT - 1) {
				text(g, "<", 270, y + 1, sel ? C_AMBER : C_MINT_DIM);
				String v = vals[r];
				g.text(font, v, left + 305 - font.width(v) / 2, top + y + 1, sel ? C_MINT_HI : C_TEXT, false);
				text(g, ">", 338, y + 1, sel ? C_AMBER : C_MINT_DIM);
			} else {
				text(g, vals[r], 310, y + 1, C_AMBER);
			}
		}
	}

	private void drawMemoryPage(GuiGraphicsExtractor g) {
		for (int r = 0; r < 6; r++) {
			int y = 42 + r * 12;
			boolean sel = r == memSel;
			if (sel) g.fill(left + 21, top + y, left + 359, top + y + 11, C_LCD_SEL);
			text(g, String.format(Locale.ROOT, "%sM%d", sel ? ">" : " ", r + 1), 25, y + 1, sel ? C_AMBER : C_MINT);
			long f = memFreq(r);
			if (f > 0) {
				text(g, formatFreqWithUnit(f), 64, y + 1, sel ? C_MINT_HI : C_MINT);
				text(g, memMode(r), 168, y + 1, C_MINT_DIM);
				if (f == (long) num("frequencyHz")) text(g, "当前", 204, y + 1, C_MINT_HI);
			} else {
				text(g, "--- 空信道 ---", 64, y + 1, C_MINT_DIM);
			}
		}
	}

	private void drawDetailPage(GuiGraphicsExtractor g) {
		String[][] rows = {
			{"天线", bool("antennaConnected") ? "已连接" : "未连接", "同轴", ((long)num("coaxMeters")) + " m"},
			{"馈线损耗", String.format(Locale.ROOT, "%.2f dB", num("feedlineLossDb")), "失配损耗", String.format(Locale.ROOT, "%.2f dB", num("swrMismatchLossDb"))},
			{"天线SWR", String.format(Locale.ROOT, "%.2f", num("antennaSwr")), "输入SWR", String.format(Locale.ROOT, "%.2f", num("inputSwr"))},
			{"设定功率", String.format(Locale.ROOT, "%.0f W", num("power")), "天线端功率", String.format(Locale.ROOT, "%.2f W", num("effectivePowerWatts"))},
			{"信号强度", bool("hasSignal") ? String.format(Locale.ROOT, "%.1f dBm", num("signalDbm")) : "无信号", "信噪比", bool("hasSignal") ? String.format(Locale.ROOT, "%.1f dB", num("snrDb")) : "---"},
			{"静噪", !bool("hasSignal") ? "无信号" : (bool("squelched") ? "抑制中" : "开放"), "储能", String.format(Locale.ROOT, "%d/%d E", (long)num("energy"), (long)num("capacity"))}
		};
		for (int r = 0; r < rows.length; r++) {
			int y = 42 + r * 12;
			text(g, rows[r][0], 25, y + 1, C_MINT_DIM);
			text(g, font.plainSubstrByWidth(rows[r][1], 98), 80, y + 1, C_MINT_HI);
			text(g, rows[r][2], 188, y + 1, C_MINT_DIM);
			text(g, font.plainSubstrByWidth(rows[r][3], 108), 242, y + 1, C_MINT_HI);
		}
	}

	private void drawRepeaterPage(GuiGraphicsExtractor g) {
		String[] names = {"中继异频开关", "下行 RX (接收)", "上行 TX (发射)", "发射 CTCSS", "接收 CTCSS"};
		String[] vals = {
			bool("repeaterSplit") ? "已开启" : "关闭（同频）",
			String.format(Locale.ROOT, "%.4f MHz", num("rxFrequencyHz") / 1e6),
			String.format(Locale.ROOT, "%.4f MHz", num("frequencyHz") / 1e6),
			num("ctcssTxHz") <= 0.0 ? "OFF 关闭" : String.format(Locale.ROOT, "%.1f Hz", num("ctcssTxHz")),
			num("ctcssRxHz") <= 0.0 ? "OFF 关闭" : String.format(Locale.ROOT, "%.1f Hz", num("ctcssRxHz"))
		};
		for (int r = 0; r < 5; r++) {
			int y = 42 + r * 14;
			boolean sel = r == rptSel;
			if (sel) g.fill(left + 21, top + y, left + 359, top + y + 12, C_LCD_SEL);
			text(g, (sel ? "> " : "  ") + names[r], 25, y + 1, sel ? C_MINT_HI : C_MINT);
			if (r > 0) {
				text(g, "<", 250, y + 1, sel ? C_AMBER : C_MINT_DIM);
				String v = vals[r];
				g.text(font, v, left + 297 - font.width(v) / 2, top + y + 1, sel ? C_MINT_HI : C_TEXT, false);
				text(g, ">", 342, y + 1, sel ? C_AMBER : C_MINT_DIM);
			} else {
				String v = vals[r];
				g.text(font, v, left + 297 - font.width(v) / 2, top + y + 1, bool("repeaterSplit") ? C_AMBER : C_MINT_DIM, false);
			}
		}
	}

	private static String formatFreqDigits(long hz) {
		BigDecimal mhz = BigDecimal.valueOf(hz).divide(BigDecimal.valueOf(1_000_000L)).stripTrailingZeros();
		String s = mhz.toPlainString();
		int dot = s.indexOf('.');
		if (dot < 0) return s + ".000";
		String frac = s.substring(dot + 1);
		while (frac.length() < 3) frac += "0";
		return s.substring(0, dot + 1) + frac;
	}

	private static String formatFreqWithUnit(long hz) {
		return formatFreqDigits(hz) + " MHz";
	}

	private void text(GuiGraphicsExtractor g, String s, int dx, int dy, int color) {
		g.text(font, s, left + dx, top + dy, color, false);
	}

	private void disc(GuiGraphicsExtractor g, int cx, int cy, int r, int color) {
		for (int dy = -r; dy <= r; dy++) {
			int dx = (int)Math.floor(Math.sqrt((double) r * r - (double) dy * dy));
			g.fill(cx - dx, cy + dy, cx + dx + 1, cy + dy + 1, color);
		}
	}

	private static int segMask(char c) {
		return switch (c) {
			case '0' -> 0x3F;
			case '1' -> 0x06;
			case '2' -> 0x5B;
			case '3' -> 0x4F;
			case '4' -> 0x66;
			case '5' -> 0x6D;
			case '6' -> 0x7D;
			case '7' -> 0x07;
			case '8' -> 0x7F;
			case '9' -> 0x6F;
			case '-' -> 0x40;
			default -> 0x00;
		};
	}

	private void sevenSegmentText(GuiGraphicsExtractor g, String s, int x, int y, int w, int h, int t,
			int litColor, int ghostColor) {
		int cx = x;
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c == '.') {
				g.fill(cx, y + h - t, cx + t, y + h, litColor);
				cx += t + 5;
				continue;
			}
			drawDigit(g, segMask(c), cx, y, w, h, t, litColor, ghostColor);
			cx += w + 5;
		}
	}

	private int drawSevenSegFit(GuiGraphicsExtractor g, String s, int x, int y, int maxW, int litColor, int ghostColor) {
		int dotCount = 0;
		for (int i = 0; i < s.length(); i++) if (s.charAt(i) == '.') dotCount++;
		int digits = s.length() - dotCount;
		int w = 15, h = 28, t = 3, gap = 4, dotAdv = t + 4;
		int total = digits * (w + gap) - gap + dotCount * dotAdv;
		if (total > maxW) { w = 12; h = 23; t = 2; gap = 3; dotAdv = t + 3; }
		int cx = x;
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c == '.') {
				g.fill(cx, y + h - t, cx + t, y + h, litColor);
				cx += dotAdv;
			} else {
				drawDigit(g, segMask(c), cx, y, w, h, t, litColor, ghostColor);
				cx += w + gap;
			}
		}
		return cx - (s.endsWith(".") ? 0 : gap) + 2;
	}

	private void drawDigit(GuiGraphicsExtractor g, int mask, int x, int y, int w, int h, int t,
			int litColor, int ghostColor) {
		int half = h / 2;
		// litPass=false draws unlit segments in ghostColor, litPass=true draws lit segments in litColor.
		drawSegShapes(g, mask, x, y, w, h, t, half, ghostColor, false);
		drawSegShapes(g, mask, x, y, w, h, t, half, litColor, true);
	}

	private void drawSegShapes(GuiGraphicsExtractor g, int mask, int x, int y, int w, int h, int t, int half,
			int color, boolean litPass) {
		seg(g, litPass, mask, 0, x + t, y, x + w - t, y + t, color);
		seg(g, litPass, mask, 6, x + t, y + half - t / 2, x + w - t, y + half - t / 2 + t, color);
		seg(g, litPass, mask, 3, x + t, y + h - t, x + w - t, y + h, color);
		seg(g, litPass, mask, 5, x, y + t, x + t, y + half - t / 2, color);
		seg(g, litPass, mask, 1, x + w - t, y + t, x + w, y + half - t / 2, color);
		seg(g, litPass, mask, 4, x, y + half - t / 2 + t, x + t, y + h - t, color);
		seg(g, litPass, mask, 2, x + w - t, y + half - t / 2 + t, x + w, y + h - t, color);
	}

	private void seg(GuiGraphicsExtractor g, boolean litPass, int mask, int bit, int x0, int y0, int x1, int y1, int color) {
		boolean on = (mask & (1 << bit)) != 0;
		if (on != litPass) return;
		if (x1 > x0 && y1 > y0) g.fill(x0, y0, x1, y1, color);
	}
}
