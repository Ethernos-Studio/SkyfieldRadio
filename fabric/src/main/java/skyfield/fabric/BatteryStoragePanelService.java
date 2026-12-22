package skyfield.fabric;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

final class BatteryStoragePanelService {
	private static final Gson GSON = new Gson();

	private BatteryStoragePanelService() {
	}

	static void sendState(ServerPlayer player, BatteryStorageBlockEntity storage, String op) {
		JsonObject json = new JsonObject();
		json.addProperty("kind", "battery_storage");
		json.addProperty("op", op);
		json.addProperty("pos", storage.getBlockPos().asLong());
		json.addProperty("title", "Skyfield™ B-LiFePO48L 储能电池");
		json.addProperty("energy", storage.energyStorage.amount);
		json.addProperty("capacity", storage.energyStorage.capacity);
		json.addProperty("exporting", storage.exporting());
		ServerPlayNetworking.send(player, new SkyfieldPackets.OpenPanel(GSON.toJson(json)));
	}
}
