package skyfield.fabric;

import com.google.gson.JsonObject;
import com.google.gson.Gson;
import java.util.Locale;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

/** Server state payload and TUNE/clear actions for the external AT-100. */
final class AtuPanelService {
	private static final Gson GSON = new Gson();
	private AtuPanelService() { }

	static void open(ServerPlayer player, At100BlockEntity atu) {
		send(player, atu, "open");
	}

	static void handle(ServerPlayer player, At100BlockEntity atu, SkyfieldPackets.PanelAction action) {
		switch (action.op()) {
			case "atu_tune" -> atu.startTune(player.level());
			case "atu_clear" -> atu.clearMemory();
			case "atu_refresh" -> { }
			default -> { return; }
		}
		send(player, atu, "update");
	}

	static void send(ServerPlayer player, At100BlockEntity atu, String op) {
		JsonObject j = new JsonObject();
		j.addProperty("kind", "atu");
		j.addProperty("op", op);
		j.addProperty("pos", atu.blockPos().asLong());
		j.addProperty("frequencyHz", atu.observedFrequencyHz);
		j.addProperty("frequencyText", PanelService.mhzGroups(atu.observedFrequencyHz));
		j.addProperty("savedFrequencyHz", atu.savedFrequencyHz());
		j.addProperty("savedText", atu.savedFrequencyHz() < 0 ? "无" : PanelService.mhzGroups(atu.savedFrequencyHz()));
		j.addProperty("tuning", atu.tuning());
		j.addProperty("matched", atu.matched());
		j.addProperty("loadSwr", atu.naturalSwr());
		j.addProperty("swr", atu.swrAtCurrentModel(atu.observedFrequencyHz));
		j.addProperty("insertionLossDb", atu.insertionLossDb());
		j.addProperty("antennaConnected", atu.antenna() != null);
		ServerPlayNetworking.send(player, new SkyfieldPackets.OpenPanel(GSON.toJson(j)));
	}
}
