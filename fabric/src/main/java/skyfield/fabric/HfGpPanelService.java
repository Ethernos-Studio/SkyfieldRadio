package skyfield.fabric;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

/**
 * Server state/action bridge for the large HF ground plane A-GP-070 radial droop GUI.
 * Reuses the gp_droop screen payload kind with HF-specific range/preset fields.
 */
final class HfGpPanelService {
	private static final Gson GSON = new Gson();

	private HfGpPanelService() {
	}

	static void sendState(ServerPlayer player, GroundHfAntennaBlockEntity be, String op) {
		double droop = be.gpDroopDeg();
		double minSwr = Double.POSITIVE_INFINITY, maxSwr = 0.0;
		for (double mhz = 7.0; mhz <= 7.3001; mhz += 0.05) {
			double s = be.swrAtCurrentModel((long)Math.round(mhz * 1_000_000L));
			minSwr = Math.min(minSwr, s);
			maxSwr = Math.max(maxSwr, s);
		}
		JsonObject json = new JsonObject();
		json.addProperty("kind", "gp_droop");
		json.addProperty("op", op);
		json.addProperty("pos", be.getBlockPos().asLong());
		json.addProperty("title", "A-GP-070 大型地网天线角度控制");
		json.addProperty("modelName", "A-GP-070 40 m 全尺寸 GP（4×10.5 m 地网）");
		json.addProperty("droopDeg", round2(droop));
		json.addProperty("minDeg", HfGpDroopModel.MIN_DROOP_DEG);
		json.addProperty("maxDeg", HfGpDroopModel.MAX_DROOP_DEG);
		json.addProperty("stepDeg", 5.0);
		json.addProperty("defaultDeg", HfGpDroopModel.DEFAULT_DROOP_DEG);
		json.addProperty("swrFreqLabel", "7.05 MHz");
		JsonArray presets = new JsonArray();
		for (double p : new double[]{0.0, 9.5, 25.0, 45.0}) presets.add(p);
		json.add("presets", presets);
		json.addProperty("hubHeightMeters", round4(HfGpDroopModel.feedHeightMeters(droop)));
		json.addProperty("liftMeters", round4(HfGpDroopModel.hubLiftMeters(droop)));
		json.addProperty("tipHeightMeters", round3(HfGpDroopModel.tipHeightMeters(droop)));
		json.addProperty("defaultTipHeightMeters", round3(HfGpDroopModel.tipHeightMeters(HfGpDroopModel.DEFAULT_DROOP_DEG)));
		json.addProperty("swr1455", round2(be.swrAtCurrentModel(7_050_000L)));
		json.addProperty("swrMin", round2(minSwr));
		json.addProperty("swrMax", round2(maxSwr));
		json.addProperty("maxGain", round2(HfGpDroopModel.maxGainDbi(droop)));
		ServerPlayNetworking.send(player, new SkyfieldPackets.OpenPanel(GSON.toJson(json)));
	}

	static boolean handleAction(ServerPlayer player, GroundHfAntennaBlockEntity be, String op, String arg) {
		switch (op) {
			case "gp_droop_down" -> be.setGpDroopDeg(be.gpDroopDeg() - 5.0);
			case "gp_droop_up" -> be.setGpDroopDeg(be.gpDroopDeg() + 5.0);
			case "gp_droop_set", "gp_preset" -> {
				try {
					be.setGpDroopDeg(Double.parseDouble(arg.trim()));
				} catch (NumberFormatException ignored) {
				}
			}
			case "gp_reset" -> be.setGpDroopDeg(HfGpDroopModel.DEFAULT_DROOP_DEG);
			case "gp_refresh" -> {
			}
			default -> {
				return false;
			}
		}
		sendState(player, be, "update");
		return true;
	}

	private static double round2(double v) { return Math.round(v * 100.0) / 100.0; }
	private static double round3(double v) { return Math.round(v * 1000.0) / 1000.0; }
	private static double round4(double v) { return Math.round(v * 10000.0) / 10000.0; }
}
