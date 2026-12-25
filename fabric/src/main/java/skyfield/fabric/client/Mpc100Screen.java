package skyfield.fabric.client;

import com.google.gson.JsonObject;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import skyfield.fabric.SkyfieldPackets;

final class Mpc100Screen extends Screen {
	private JsonObject data;
	private String lastJson;
	private int left, top, w = 360, h = 252;
	private EditBox idBox, xBox, yBox, zBox, yawBox, pitchBox;
	Mpc100Screen(JsonObject data) { super(Component.literal(data.get("title").getAsString())); this.data = data; this.lastJson = data.toString(); }
	@Override protected void init() {
		clearWidgets(); left = (width - w) / 2; top = (height - h) / 2;
		addRenderableWidget(Button.builder(Component.literal("×"), b -> onClose()).bounds(left + w - 26, top + 6, 18, 18).build());
		boolean linked = data.has("linked") && data.get("linked").getAsBoolean();
		if (linked) {
			add("Yaw −",12,68,"mpc_yaw_down"); add("Yaw +",78,68,"mpc_yaw_up"); add("Pitch −",144,68,"mpc_pitch_down"); add("Pitch +",210,68,"mpc_pitch_up");
			add("高度 −",12,95,"mpc_height_down"); add("高度 +",78,95,"mpc_height_up");
			add(data.has("tracking") && data.get("tracking").getAsBoolean() ? "停止追踪" : "追踪我", 144,95,"mpc_track");
		}
		add("刷新", 276,95,"mpc_refresh");
		if (linked) {
			yawBox = new EditBox(this.font, left+12, top+130, 66, 18, Component.literal("Yaw"));
			pitchBox = new EditBox(this.font, left+84, top+130, 66, 18, Component.literal("Pitch"));
			yawBox.setValue(String.format(Locale.ROOT, "%.1f", data.has("targetYaw") ? data.get("targetYaw").getAsDouble() : data.get("yaw").getAsDouble()));
			pitchBox.setValue(String.format(Locale.ROOT, "%.1f", data.has("targetPitch") ? data.get("targetPitch").getAsDouble() : data.get("pitch").getAsDouble()));
			addRenderableWidget(yawBox); addRenderableWidget(pitchBox);
			addRenderableWidget(Button.builder(Component.literal("设定角度"), b -> send("mpc_set_angle", yawBox.getValue()+" "+pitchBox.getValue())).bounds(left+156,top+129,76,20).build());
		}
		idBox = new EditBox(this.font, left + 12, top + 180, 120, 18, Component.literal("云台蓝牙 ID"));
		idBox.setMaxLength(16);
		if (data.has("bluetoothId")) idBox.setValue(data.get("bluetoothId").getAsString());
		addRenderableWidget(idBox);
		addRenderableWidget(Button.builder(Component.literal("搜索 / 连接"), b -> send("mpc_connect", idBox.getValue().trim())).bounds(left+138,top+179,80,20).build());
		addRenderableWidget(Button.builder(Component.literal("断开"), b -> send("mpc_disconnect", "")).bounds(left+224,top+179,46,20).build());
		if (linked) {
			xBox = new EditBox(this.font, left+12, top+224, 60, 18, Component.literal("X"));
			yBox = new EditBox(this.font, left+78, top+224, 60, 18, Component.literal("Y"));
			zBox = new EditBox(this.font, left+144, top+224, 60, 18, Component.literal("Z"));
			addRenderableWidget(xBox); addRenderableWidget(yBox); addRenderableWidget(zBox);
			addRenderableWidget(Button.builder(Component.literal("追踪坐标"), b -> send("mpc_track_coord", xBox.getValue()+" "+yBox.getValue()+" "+zBox.getValue())).bounds(left+210,top+223,86,20).build());
		}
	}
	private String prefix(){return data.has("handheld")&&data.get("handheld").getAsBoolean()?"hm_":"";}
	private void send(String op, String arg){ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(data.get("pos").getAsLong(), prefix()+op, arg));}
	private void add(String text,int x,int y,String op){ addRenderableWidget(Button.builder(Component.literal(text),b->send(op, "")).bounds(left+x,top+y,58,20).build()); }
	void update(JsonObject next){ if(next.toString().equals(lastJson))return; data=next; lastJson=next.toString(); init(); }
	@Override public boolean isPauseScreen(){return false;}
	@Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float d){g.fill(0,0,width,height,0xC0000000);}
	@Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float d){
		g.fill(left,top,left+w,top+h,0xFF0A0F14); g.fill(left+4,top+4,left+w-4,top+h-4,0xFF14232B);
		g.text(font,getTitle().getString(),left+10,top+9,0xFFE8EEF2,false);
		boolean linked=data.has("linked")&&data.get("linked").getAsBoolean();
		g.text(font,linked?"已连接："+(data.has("mountKind")?data.get("mountKind").getAsString():"—"):"未连接：输入远程云台 ID 后点搜索 / 连接",left+12,top+30,linked?0xFF6FD1A8:0xFFE0A050,false);
		if(linked) {
			g.text(font,String.format(Locale.ROOT,"当前 Yaw %.1f°  Pitch %.1f°  高度 %.2f m",data.get("yaw").getAsDouble(),data.get("pitch").getAsDouble(),data.get("height").getAsDouble()),left+12,top+47,0xFF9FB3C8,false);
			g.text(font,"目标角度（绝对，°）",left+12,top+118,0xFF9FB3C8,false);
		}
		g.text(font,"云台蓝牙 ID",left+12,top+168,0xFF9FB3C8,false);
		if(linked) g.text(font,"坐标追踪（世界坐标 X / Y / Z）",left+12,top+212,0xFF9FB3C8,false);
		super.extractRenderState(g,mx,my,d);
	}
}
