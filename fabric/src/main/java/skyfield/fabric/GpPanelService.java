package skyfield.fabric;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Server state/action bridge for the A-GP-144 / A-GP-185 radial droop-angle panel. */
final class GpPanelService {
	private static final Gson GSON = new Gson();
	private GpPanelService() { }

	static void open(ServerPlayer player, AntennaBlockEntity be) {
		AntennaBlockEntity canonical = canonical(be);
		if (canonical != null) sendState(player, canonical, "open");
	}

	private static AntennaBlockEntity canonical(AntennaBlockEntity be) {
		if (be.getLevel() == null) return be;
		var state = be.getBlockState();
		if (state.is(SkyfieldMod.AGP_185) && state.hasProperty(TallAntennaBlock.PART)) {
			var bottomPos = be.getBlockPos().below(state.getValue(TallAntennaBlock.PART).ordinal());
			if (be.getLevel().getBlockEntity(bottomPos) instanceof AntennaBlockEntity b) return b;
		}
		return be;
	}

	static boolean handleAction(ServerPlayer player, AntennaBlockEntity be, String op, String arg) {
		AntennaBlockEntity target = canonical(be);
		if (target == null) return false;
		switch (op) {
			case "gp_droop_down" -> target.setGpDroopDeg(target.gpDroopDeg() - 5.0);
			case "gp_droop_up" -> target.setGpDroopDeg(target.gpDroopDeg() + 5.0);
			case "gp_droop_set", "gp_preset" -> {
				try { target.setGpDroopDeg(Double.parseDouble(arg.trim())); }
				catch (NumberFormatException ignored) { }
			}
			case "gp_reset" -> target.setGpDroopDeg(GpDroopModel.DEFAULT_DROOP_DEG);
			case "gp_refresh" -> { }
			default -> { return false; }
		}
		sendState(player, target, "update");
		return true;
	}

	static void sendState(ServerPlayer player, AntennaBlockEntity be, String op) {
		boolean is144 = be.getBlockState().is(SkyfieldMod.AGP_144);
		double droop = be.gpDroopDeg();
		double l = is144 ? 0.5625 : 0.6375;
		double pivot0 = is144 ? 1.240625 : 2.0375;
		double feed0 = is144 ? 1.25625 : 2.0375;
		double elementLen = is144 ? 0.5152 : 1.2879;
		double lift = GpDroopModel.hubLiftMeters(l, droop);
		double tipHeight = (feed0 + lift) - l * Math.sin(Math.toRadians(droop));
		double defaultTipHeight = feed0 - l * Math.sin(Math.toRadians(GpDroopModel.DEFAULT_DROOP_DEG));
		double swr1455 = GpDroopModel.swr50(is144, droop, 145_500_000L);
		double minSwr = Double.POSITIVE_INFINITY, maxSwr = 0.0;
		for (double mhz = 144.0; mhz <= 148.0001; mhz += 0.5) {
			double s = GpDroopModel.swr50(is144, droop, (long)Math.round(mhz * 1_000_000L));
			minSwr = Math.min(minSwr, s);
			maxSwr = Math.max(maxSwr, s);
		}
		JsonObject json = new JsonObject();
		json.addProperty("kind", "gp_droop");
		json.addProperty("op", op);
		json.addProperty("pos", be.getBlockPos().asLong());
		json.addProperty("title", (is144 ? "A-GP-144" : "A-GP-185") + " 地网下垂角控制");
		json.addProperty("modelName", is144 ? "A-GP-144（4 根地网，λ/4）" : "A-GP-185（5 根地网，5/8λ）");
		json.addProperty("droopDeg", round1(droop));
		json.addProperty("liftMeters", round3(lift));
		json.addProperty("hubHeightMeters", round3(pivot0 + lift));
		json.addProperty("tipHeightMeters", round3(tipHeight));
		json.addProperty("defaultTipHeightMeters", round3(defaultTipHeight));
		json.addProperty("whipTopMeters", round3(feed0 + lift + elementLen));
		json.addProperty("radialLengthMeters", l);
		json.addProperty("radialCount", is144 ? 4 : 5);
		json.addProperty("swr1455", round2(swr1455));
		json.addProperty("swrMin", round2(minSwr));
		json.addProperty("swrMax", round2(maxSwr));
		json.addProperty("maxGain", round2(GpDroopModel.maxGainDbi(is144, droop)));
		ServerPlayNetworking.send(player, new SkyfieldPackets.OpenPanel(GSON.toJson(json)));
	}

	private static double round1(double v) { return Math.round(v * 10.0) / 10.0; }
	private static double round2(double v) { return Math.round(v * 100.0) / 100.0; }
	private static double round3(double v) { return Math.round(v * 1000.0) / 1000.0; }
}
