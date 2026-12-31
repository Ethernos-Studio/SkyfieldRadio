package skyfield.fabric;

import com.google.gson.JsonObject;
import com.google.gson.Gson;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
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
			case "atu_tune" -> {
				String error = atu.startTune(player.level());
				if (error != null) player.sendOverlayMessage(Component.literal(error));
			}
			case "atu_clear" -> atu.clearMemory();
			case "atu_disconnect_ant" -> {
				if (atu.disconnectAntenna(player.level())) player.sendOverlayMessage(Component.literal("已断开 AT-100 ANT OUT 馈线并回收同轴"));
			}
			case "atu_rotate" -> At100Block.rotateFacing(player.level(), atu.blockPos(), atu.getBlockState());
			case "atu_refresh" -> { }
			default -> { return; }
		}
		send(player, atu, "update");
	}

	static void send(ServerPlayer player, At100BlockEntity atu, String op) {
		TransceiverBlockEntity radio = atu.linkedRadio();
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
		j.addProperty("needsRetune", atu.needsRetune());
		j.addProperty("loadSwr", atu.loadSwrAt(atu.observedFrequencyHz));
		j.addProperty("swr", atu.swrAtCurrentModel(atu.observedFrequencyHz));
		j.addProperty("insertionLossDb", atu.insertionLossDb(atu.observedFrequencyHz));
		j.addProperty("antennaConnected", atu.antenna() != null);
		j.addProperty("radioConnected", radio != null);
		j.addProperty("radioLabel", radio != null ? radio.definition().displayName() : "");
		j.addProperty("facing", At100Block.directionName(atu.getBlockState().getValue(At100Block.FACING)));
		ServerPlayNetworking.send(player, new SkyfieldPackets.OpenPanel(GSON.toJson(j)));
	}
}
