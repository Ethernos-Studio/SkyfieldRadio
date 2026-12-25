package skyfield.fabric;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

final class MpcPanelService {
	private static final Gson GSON = new Gson();
	private MpcPanelService() { }
	static void sendState(ServerPlayer player, Mpc100BlockEntity be) {
		JsonObject json = new JsonObject();
		json.addProperty("kind", "mpc_100");
		json.addProperty("op", "open");
		json.addProperty("pos", be.getBlockPos().asLong());
		json.addProperty("title", "Skyfield™ MPC-100 支架远控器");
		AntennaMountBlockEntity m = be.remoteMount(player.level());
		json.addProperty("linked", m != null);
		json.addProperty("tracking", be.tracking());
		json.addProperty("coordinateTracking", be.coordinateTracking());
		if (m != null) {
			json.addProperty("mountKind", m.kind().name());
			json.addProperty("antenna", m.antenna() == null ? "空" : m.antenna().name());
			json.addProperty("yaw", m.slewer().yaw());
			json.addProperty("pitch", m.slewer().pitch());
			json.addProperty("height", m.slewer().heightMeters());
			json.addProperty("targetYaw", m.slewer().targetYaw());
			json.addProperty("targetPitch", m.slewer().targetPitch());
			json.addProperty("bluetoothId", m.bluetoothId());
			json.addProperty("powered", m.powered());
			json.addProperty("remote", true);
		}
		ServerPlayNetworking.send(player, new SkyfieldPackets.OpenPanel(GSON.toJson(json)));
	}
}
