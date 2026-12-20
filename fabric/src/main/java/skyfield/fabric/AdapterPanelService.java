package skyfield.fabric;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

final class AdapterPanelService {
	private static final Gson GSON = new Gson();

	private AdapterPanelService() {
	}

	static void sendState(ServerPlayer player, PowerAdapterBlockEntity adapter, String op) {
		JsonObject json = new JsonObject();
		json.addProperty("op", op);
		json.addProperty("kind", "adapter");
		json.addProperty("pos", adapter.getBlockPos().asLong());
		json.addProperty("energy", adapter.energyStorage.amount);
		json.addProperty("capacity", adapter.energyStorage.capacity);
		json.addProperty("links", adapter.links().size());
		json.addProperty("maxLinks", PowerAdapterBlockEntity.MAX_LINKS);
		json.addProperty("transferPerTick", PowerAdapterBlockEntity.TRANSFER_PER_TICK);
		ServerPlayNetworking.send(player, new SkyfieldPackets.OpenPanel(GSON.toJson(json)));
	}
}
