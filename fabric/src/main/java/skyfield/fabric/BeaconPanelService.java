package skyfield.fabric;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

/** Server panel state/actions for the BC-7030 CW beacon. */
final class BeaconPanelService {
	private static final Gson GSON = new Gson();
	private BeaconPanelService() { }
	static void open(ServerPlayer p, CwBeaconBlockEntity beacon) { send(p, beacon, "open"); }
	static void handle(ServerPlayer p, CwBeaconBlockEntity beacon, SkyfieldPackets.PanelAction action) {
		switch (action.op()) {
			case "beacon_toggle" -> beacon.toggleEnabled();
			case "beacon_callsign" -> beacon.setCallsign(action.arg());
			case "beacon_wpm" -> {
				try { beacon.setWpm(Integer.parseInt(action.arg().trim())); } catch (NumberFormatException ignored) { }
			}
			case "beacon_refresh" -> { }
			default -> { return; }
		}
		send(p, beacon, "update");
	}
	static void send(ServerPlayer p, CwBeaconBlockEntity beacon, String op) {
		JsonObject j = new JsonObject();
		j.addProperty("kind", "cw_beacon");
		j.addProperty("op", op);
		j.addProperty("pos", beacon.getBlockPos().asLong());
		j.addProperty("callsign", beacon.callsign);
		j.addProperty("wpm", beacon.wpm);
		j.addProperty("enabled", beacon.enabled);
		j.addProperty("keyingNow", beacon.keyingNow(p.level().getGameTime()));
		j.addProperty("message", beacon.message());
		j.addProperty("frequencyText", PanelService.mhzGroups(CwBeaconBlockEntity.FREQUENCY_HZ));
		ServerPlayNetworking.send(p, new SkyfieldPackets.OpenPanel(GSON.toJson(j)));
	}
}
