package skyfield.fabric;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

final class MountPanelService {
	private static final Gson GSON = new Gson();

	private MountPanelService() {
	}

	static void sendState(ServerPlayer player, AntennaMountBlockEntity mount, String op) {
		JsonObject json = new JsonObject();
		json.addProperty("kind", "antenna_mount");
		json.addProperty("op", op);
		json.addProperty("pos", mount.getBlockPos().asLong());
		json.addProperty("title", "Skyfield™ " + mount.kind().name());
		json.addProperty("antenna", mount.antenna() == null ? "空" : mount.antenna().name());
		json.addProperty("yaw", mount.slewer().yaw());
		json.addProperty("pitch", mount.slewer().pitch());
		json.addProperty("height", mount.slewer().heightMeters());
		json.addProperty("targetYaw", mount.slewer().targetYaw());
		json.addProperty("targetPitch", mount.slewer().targetPitch());
		json.addProperty("maxHeight", mount.kind().maxHeightMeters);
		json.addProperty("remote", mount.kind().remotelyControlled);
		json.addProperty("bluetoothId", mount.bluetoothId());
		json.addProperty("powered", mount.powered());
		json.addProperty("energy", mount.energyStorage.amount);
		json.addProperty("maxEnergy", mount.energyStorage.capacity);
		ServerPlayNetworking.send(player, new SkyfieldPackets.OpenPanel(GSON.toJson(json)));
	}
}
