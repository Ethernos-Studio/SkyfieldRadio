package skyfield.fabric;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.util.Locale;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

final class RepeaterPanelService {
	private static final Gson GSON = new Gson();

	private RepeaterPanelService() {
	}

	static void sendState(ServerPlayer player, RepeaterControllerBlockEntity rc, String op) {
		JsonObject json = new JsonObject();
		json.addProperty("kind", "repeater_controller");
		json.addProperty("op", op);
		json.addProperty("pos", rc.getBlockPos().asLong());
		json.addProperty("title", "Skyfield™ RC-100 中继控制台");
		json.addProperty("state", rc.stateText());
		json.addProperty("modeText", rc.modeText());
		json.addProperty("enabled", rc.repeaterEnabled());
		json.addProperty("energy", rc.energyStorage.amount);
		json.addProperty("capacity", rc.energyStorage.capacity);
		json.addProperty("energyPerTick", RepeaterControllerBlockEntity.ENERGY_PER_TICK);
		json.addProperty("callsign", rc.callsign());
		json.addProperty("rxCtcssHz", rc.rxCtcssHz());
		json.addProperty("txCtcssHz", rc.txCtcssHz());
		json.addProperty("rxToneOk", rc.rxToneOk());
		json.addProperty("txFrequencyText", "--");
		json.addProperty("rxFrequencyText", "--");
		for (var radioPos : CoaxLinkIndex.radios(player.level())) {
			if (player.level().hasChunkAt(radioPos)
				&& player.level().getBlockEntity(radioPos) instanceof TransceiverBlockEntity station
				&& rc.getBlockPos().equals(station.audioSourcePos)) {
				json.addProperty("txFrequencyText", String.format(Locale.ROOT, "%.4f MHz",
					station.frequencyHz / 1_000_000.0));
				json.addProperty("rxFrequencyText", String.format(Locale.ROOT, "%.4f MHz",
					station.receiveFrequencyHz() / 1_000_000.0));
				break;
			}
		}
		ServerPlayNetworking.send(player, new SkyfieldPackets.OpenPanel(GSON.toJson(json)));
	}
}
