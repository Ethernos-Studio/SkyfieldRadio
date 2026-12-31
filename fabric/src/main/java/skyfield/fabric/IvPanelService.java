package skyfield.fabric;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

/** Server state/action bridge for the A-IV-070 angle control GUI. */
final class IvPanelService {
	private static final Gson GSON = new Gson();

	private IvPanelService() {
	}

	static void sendState(ServerPlayer player, GroundHfAntennaBlockEntity be, String op) {
		double angle = be.armAngleDeg();
		double swr705 = be.swrAtCurrentModel(7_050_000L);
		double minSwr = Double.POSITIVE_INFINITY, maxSwr = 0.0;
		for (double mhz = 7.0; mhz <= 7.3001; mhz += 0.05) {
			double s = be.swrAtCurrentModel((long)Math.round(mhz * 1_000_000L));
			minSwr = Math.min(minSwr, s);
			maxSwr = Math.max(maxSwr, s);
		}
		JsonObject json = new JsonObject();
		json.addProperty("kind", "iv_angle");
		json.addProperty("op", op);
		json.addProperty("pos", be.getBlockPos().asLong());
		json.addProperty("title", "A-IV-070 倒 V 角度与方位控制");
		json.addProperty("angleDeg", round1(angle));
		json.addProperty("yawDeg", round1(be.yawDeg()));
		json.addProperty("apexHeight", 6.5);
		json.addProperty("armLength", 10.0);
		json.addProperty("endHeight", round2(be.ivEndHeightMeters()));
		json.addProperty("swr705", round2(swr705));
		json.addProperty("swrMin", round2(minSwr));
		json.addProperty("swrMax", round2(maxSwr));
		json.addProperty("maxGain", round2(be.kind().hfGeometry().maxGainDbiForIvAngle(angle)));
		ServerPlayNetworking.send(player, new SkyfieldPackets.OpenPanel(GSON.toJson(json)));
	}

	static boolean handleAction(ServerPlayer player, GroundHfAntennaBlockEntity be, String op, String arg) {
		switch (op) {
			case "iv_angle_down" -> be.setIvAngleDeg(be.armAngleDeg() - 2.0);
			case "iv_angle_up" -> be.setIvAngleDeg(be.armAngleDeg() + 2.0);
			case "iv_angle_set", "iv_preset" -> {
				try {
					be.setIvAngleDeg(Double.parseDouble(arg.trim()));
				} catch (NumberFormatException ignored) {
				}
			}
			case "iv_yaw_down" -> be.setIvYawDeg(be.yawDeg() - 15.0);
			case "iv_yaw_up" -> be.setIvYawDeg(be.yawDeg() + 15.0);
			case "iv_yaw_north" -> be.setIvYawDeg(0.0);
			case "iv_yaw_set" -> {
				try {
					be.setIvYawDeg(Double.parseDouble(arg.trim()));
				} catch (NumberFormatException ignored) {
				}
			}
			case "iv_reset" -> {
				be.setIvAngleDeg(GroundHfAntennaBlockEntity.DEFAULT_IV_ANGLE_DEG);
				be.setIvYawDeg(0.0);
			}
			case "iv_refresh" -> {
			}
			default -> {
				return false;
			}
		}
		sendState(player, be, "update");
		return true;
	}

	private static double round1(double v) { return Math.round(v * 10.0) / 10.0; }
	private static double round2(double v) { return Math.round(v * 100.0) / 100.0; }
}
