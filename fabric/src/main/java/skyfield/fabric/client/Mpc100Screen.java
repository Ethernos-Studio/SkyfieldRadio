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

final class Mpc100Screen extends Screen {
	private JsonObject data;
	private String lastJson;
	private int left, top, w = 360, h = 252;
	private double ky = 1.0;
	private int btnH = 20;
	private EditBox idBox, xBox, yBox, zBox, yawBox, pitchBox;

	Mpc100Screen(JsonObject data) { super(Component.literal(data.get("title").getAsString())); this.data = data; this.lastJson = data.toString(); }

	@Override protected void init() {
		clearWidgets();
		this.w = Math.min(360, Math.max(260, width - 12));
		this.h = Math.min(252, Math.max(212, height - 8));
		this.ky = this.h / 252.0;
		this.btnH = Math.max(14, (int)Math.round(20 * ky));
		left = (width - w) / 2; top = Math.max(2, (height - h) / 2);
		addRenderableWidget(Button.builder(Component.literal("×"), b -> onClose()).bounds(left + w - 26, y(5), 18, btnH).build());
		boolean linked = data.has("linked") && data.get("linked").getAsBoolean();
		if (linked) {
			add("Yaw −",12,66,"mpc_yaw_down"); add("Yaw +",78,66,"mpc_yaw_up"); add("Pitch −",144,66,"mpc_pitch_down"); add("Pitch +",210,66,"mpc_pitch_up");
			add("高度 −",12,92,"mpc_height_down"); add("高度 +",78,92,"mpc_height_up");
			add(data.has("tracking") && data.get("tracking").getAsBoolean() ? "停止追踪" : "追踪我", 144,92,"mpc_track");
		}
		add("刷新", 276,92,"mpc_refresh");
		if (linked) {
			yawBox = new EditBox(this.font, left+12, y(130), 66, btnH, Component.literal("Yaw"));
			pitchBox = new EditBox(this.font, left+84, y(130), 66, btnH, Component.literal("Pitch"));
			yawBox.setValue(String.format(Locale.ROOT, "%.1f", data.has("targetYaw") ? data.get("targetYaw").getAsDouble() : data.get("yaw").getAsDouble()));
			pitchBox.setValue(String.format(Locale.ROOT, "%.1f", data.has("targetPitch") ? data.get("targetPitch").getAsDouble() : data.get("pitch").getAsDouble()));
			addRenderableWidget(yawBox); addRenderableWidget(pitchBox);
			addRenderableWidget(Button.builder(Component.literal("设定角度"), b -> send("mpc_set_angle", yawBox.getValue()+" "+pitchBox.getValue())).bounds(left+156,y(129),76,btnH).build());
		}
		idBox = new EditBox(this.font, left + 12, y(180), 120, btnH, Component.literal("云台蓝牙 ID"));
		idBox.setMaxLength(16);
		if (data.has("bluetoothId")) idBox.setValue(data.get("bluetoothId").getAsString());
		addRenderableWidget(idBox);
		addRenderableWidget(Button.builder(Component.literal("搜索 / 连接"), b -> send("mpc_connect", idBox.getValue().trim())).bounds(left+138,y(179),80,btnH).build());
		addRenderableWidget(Button.builder(Component.literal("断开"), b -> send("mpc_disconnect", "")).bounds(left+224,y(179),46,btnH).build());
		if (linked) {
			xBox = new EditBox(this.font, left+12, y(224), 60, btnH, Component.literal("X"));
			yBox = new EditBox(this.font, left+78, y(224), 60, btnH, Component.literal("Y"));
			zBox = new EditBox(this.font, left+144, y(224), 60, btnH, Component.literal("Z"));
			addRenderableWidget(xBox); addRenderableWidget(yBox); addRenderableWidget(zBox);
			addRenderableWidget(Button.builder(Component.literal("追踪坐标"), b -> send("mpc_track_coord", xBox.getValue()+" "+yBox.getValue()+" "+zBox.getValue())).bounds(left+210,y(223),86,btnH).build());
		}
	}

	private int y(int designY) { return top + (int)Math.round(designY * ky); }
	private void send(String op, String arg){ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(data.get("pos").getAsLong(), prefix()+op, arg));}
	private void send(String op) { send(op, ""); }
	private String prefix(){return data.has("handheld")&&data.get("handheld").getAsBoolean()?"hm_":"";}
	private void add(String text,int x,int y,String op){ addRenderableWidget(Button.builder(Component.literal(text),b->send(op, "")).bounds(left+x,this.y(y),58,btnH).build()); }
	void update(JsonObject next){
		if(next.toString().equals(lastJson)) return;
		String prevLinked = data.has("linked") ? data.get("linked").toString() : "";
		data=next; lastJson=next.toString();
		String nextLinked = data.has("linked") ? data.get("linked").toString() : "";
		if (!prevLinked.equals(nextLinked)) PanelEdits.reinitPreservingEdits(this, this::init);
	}

	@Override public boolean keyPressed(KeyEvent event) {
		if (event.key() == 257 || event.key() == 335) {
			if (yawBox != null && yawBox.isFocused()) { send("mpc_set_angle", yawBox.getValue()+" "+pitchBox.getValue()); yawBox.setFocused(false); return true; }
			if (pitchBox != null && pitchBox.isFocused()) { send("mpc_set_angle", yawBox.getValue()+" "+pitchBox.getValue()); pitchBox.setFocused(false); return true; }
			if (idBox != null && idBox.isFocused()) { send("mpc_connect", idBox.getValue().trim()); idBox.setFocused(false); return true; }
			if (xBox != null && xBox.isFocused()) { send("mpc_track_coord", xBox.getValue()+" "+yBox.getValue()+" "+zBox.getValue()); xBox.setFocused(false); return true; }
		}
		return super.keyPressed(event);
	}

	@Override public boolean isPauseScreen(){return false;}
	@Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float d){g.fill(0,0,width,height,0xC0000000);}
	@Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float d){
		g.fill(left,top,left+w,top+h,0xFF0A0F14); g.fill(left+4,top+4,left+w-4,top+h-4,0xFF14232B);
		g.text(font,font.plainSubstrByWidth(getTitle().getString(), w - 44),left+10,y(9),0xFFE8EEF2,false);
		boolean linked=data.has("linked")&&data.get("linked").getAsBoolean();
		int maxW = w - 24;
		g.text(font,font.plainSubstrByWidth(linked?"已连接："+(data.has("mountKind")?data.get("mountKind").getAsString():"—"):"未连接：输入远程云台 ID 后点搜索 / 连接",maxW),left+12,y(30),linked?0xFF6FD1A8:0xFFE0A050,false);
		if(linked) {
			g.text(font,font.plainSubstrByWidth(String.format(Locale.ROOT,"当前 Yaw %.1f°  Pitch %.1f°  高度 %.2f m",data.get("yaw").getAsDouble(),data.get("pitch").getAsDouble(),data.get("height").getAsDouble()),maxW),left+12,y(47),0xFF9FB3C8,false);
			g.text(font,"目标角度（绝对，°）",left+12,y(118),0xFF9FB3C8,false);
		}
		g.text(font,"云台蓝牙 ID",left+12,y(168),0xFF9FB3C8,false);
		if(linked) g.text(font,"坐标追踪（世界坐标 X / Y / Z）",left+12,y(212),0xFF9FB3C8,false);
		super.extractRenderState(g,mx,my,d);
	}
}
