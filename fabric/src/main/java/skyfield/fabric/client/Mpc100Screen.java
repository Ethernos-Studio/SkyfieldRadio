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
	private int left, top, w = 360, h = 236;
	private EditBox idBox, xBox, yBox, zBox;
	Mpc100Screen(JsonObject data) { super(Component.literal(data.get("title").getAsString())); this.data = data; this.lastJson = data.toString(); }
	@Override protected void init() {
		clearWidgets(); left = (width - w) / 2; top = (height - h) / 2;
		addRenderableWidget(Button.builder(Component.literal("×"), b -> onClose()).bounds(left + w - 26, top + 6, 18, 18).build());
		boolean linked = data.has("linked") && data.get("linked").getAsBoolean();
		if (linked) {
			add("Yaw −",12,74,"mpc_yaw_down"); add("Yaw +",78,74,"mpc_yaw_up"); add("Pitch −",144,74,"mpc_pitch_down"); add("Pitch +",210,74,"mpc_pitch_up");
			add("高度 −",12,100,"mpc_height_down"); add("高度 +",78,100,"mpc_height_up");
			add(data.has("tracking") && data.get("tracking").getAsBoolean() ? "停止追踪" : "追踪我", 144,100,"mpc_track");
		}
		add("刷新", 276,100,"mpc_refresh");
		idBox = new EditBox(this.font, left + 12, top + 137, 120, 18, Component.literal("云台蓝牙 ID"));
		idBox.setMaxLength(16);
		if (data.has("bluetoothId")) idBox.setValue(data.get("bluetoothId").getAsString());
		addRenderableWidget(idBox);
		addRenderableWidget(Button.builder(Component.literal("搜索 / 连接"), b -> send("mpc_connect", idBox.getValue().trim())).bounds(left+138,top+136,80,20).build());
		addRenderableWidget(Button.builder(Component.literal("断开"), b -> send("mpc_disconnect", "")).bounds(left+224,top+136,46,20).build());
		if (linked) {
			xBox = new EditBox(this.font, left+12, top+184, 70, 18, Component.literal("X"));
			yBox = new EditBox(this.font, left+88, top+184, 70, 18, Component.literal("Y"));
			zBox = new EditBox(this.font, left+164, top+184, 70, 18, Component.literal("Z"));
			addRenderableWidget(xBox); addRenderableWidget(yBox); addRenderableWidget(zBox);
			addRenderableWidget(Button.builder(Component.literal("追踪坐标"), b -> send("mpc_track_coord", xBox.getValue()+" "+yBox.getValue()+" "+zBox.getValue())).bounds(left+242,top+183,76,20).build());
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
		g.text(font,getTitle().getString(),left+10,top+10,0xFFE8EEF2,false);
		boolean linked=data.has("linked")&&data.get("linked").getAsBoolean();
		g.text(font,linked?"已连接："+(data.has("mountKind")?data.get("mountKind").getAsString():"—"):"未连接：输入远程云台 ID 后点搜索 / 连接",left+12,top+34,linked?0xFF6FD1A8:0xFFE0A050,false);
		if(linked) g.text(font,String.format(Locale.ROOT,"Yaw %.1f°  Pitch %.1f°  高度 %.2f m  天线 %s",data.get("yaw").getAsDouble(),data.get("pitch").getAsDouble(),data.get("height").getAsDouble(),data.has("antenna")?data.get("antenna").getAsString():"空"),left+12,top+52,0xFF9FB3C8,false);
		if(linked) g.text(font,"云台蓝牙 ID",left+12,top+124,0xFF9FB3C8,false);
		else g.text(font,"云台蓝牙 ID",left+12,top+124,0xFF9FB3C8,false);
		if(linked){g.text(font,"坐标追踪（世界坐标 X / Y / Z）",left+12,top+169,0xFF9FB3C8,false);g.text(font,"远程控制与本地云台使用相同的限位、180° 归一化和平滑转向",left+12,top+214,0xFF7F96A8,false);}
		super.extractRenderState(g,mx,my,d);
	}
}
