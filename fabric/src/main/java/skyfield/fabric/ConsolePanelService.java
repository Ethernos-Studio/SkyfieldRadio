package skyfield.fabric;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

final class ConsolePanelService {
	private static final Gson GSON = new Gson();

	private ConsolePanelService() {
	}

	static void sendState(ServerPlayer player, AudioConsoleBlockEntity console, String op) {
		JsonObject json = new JsonObject();
		json.addProperty("op", op);
		json.addProperty("kind", "console");
		json.addProperty("pos", console.getBlockPos().asLong());
		json.addProperty("broadcasting", console.isBroadcasting());
		json.addProperty("program", console.programName());
		json.addProperty("programCount", console.programCount());
		ServerPlayNetworking.send(player, new SkyfieldPackets.OpenPanel(GSON.toJson(json)));
	}
}
