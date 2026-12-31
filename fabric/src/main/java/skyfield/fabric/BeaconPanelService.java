package skyfield.fabric;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import skyfield.rig.Mode;

/** Server panel state/actions for the BC-7030 CW beacon keyer exciter. */
final class BeaconPanelService {
	private static final Gson GSON = new Gson();
	private BeaconPanelService() { }
	static void open(ServerPlayer p, CwBeaconBlockEntity beacon) { send(p, beacon, "open"); }

	static void handle(ServerPlayer p, CwBeaconBlockEntity beacon, SkyfieldPackets.PanelAction action) {
		switch (action.op()) {
			case "beacon_toggle" -> {
				if (beacon.enabled) {
					beacon.toggleEnabled();
				} else {
					TransceiverBlockEntity st = beacon.linkedStation();
					if (st != null && st.mode != Mode.CW && st.definition().modes().contains(Mode.CW)) {
						st.setMode(Mode.CW);
					}
					String blocker = beacon.chainBlocker(p.level());
					if (blocker != null) {
						p.sendOverlayMessage(Component.literal("无法开始发报：" + blocker));
					} else {
						beacon.toggleEnabled();
						p.sendOverlayMessage(Component.literal("BC-7030 已开始发报，经收发信机天线发射"));
					}
				}
			}
			case "beacon_callsign" -> {
				String err = beacon.setCallsign(action.arg());
				if (err != null) p.sendOverlayMessage(Component.literal(err));
			}
			case "beacon_wpm" -> {
				try {
					beacon.setWpm(Integer.parseInt(action.arg().trim()));
				} catch (NumberFormatException ex) {
					p.sendOverlayMessage(Component.literal("速度请输入 5–40 之间的整数（WPM）"));
				}
			}
			case "beacon_unlink" -> {
				beacon.unlinkTransceiver(p.level(), true);
				p.sendOverlayMessage(Component.literal("已断开信标与收发信机的控制线连接，线缆已退还"));
			}
			case "beacon_radio_cw" -> {
				TransceiverBlockEntity st = beacon.linkedStation();
				if (st == null) p.sendOverlayMessage(Component.literal("尚未用控制线连接收发信机"));
				else if (st.setMode(Mode.CW)) p.sendOverlayMessage(Component.literal("收发信机已设为 CW 模式"));
				else p.sendOverlayMessage(Component.literal("该机型不支持 CW 模式"));
			}
			case "beacon_wiring_help" -> {
				p.sendSystemMessage(Component.literal("§e[BC-7030 接线步骤] §f物理接线，不支持隔空绑定："));
				p.sendSystemMessage(Component.literal("§7 1. 电源：§f用 PB-1 电源线连接电源适配器与信标（或外接能源电缆给信标充电）。"));
				p.sendSystemMessage(Component.literal("§7 2. 控制线：§f手持控制线普通右键信标，再普通右键目标电台（无需潜行，长度须够）。"));
				p.sendSystemMessage(Component.literal("§7 3. 射频：§f用同轴馈线把电台 ANT 接到天线（可经 AT-100），电台模式切到 CW，再点开始发报。"));
			}
			case "beacon_rotate" -> CwBeaconBlock.rotateFacing(p.level(), beacon.getBlockPos(), beacon.getBlockState());
			case "beacon_refresh" -> { }
			default -> { return; }
		}
		send(p, beacon, "update");
	}

	static void send(ServerPlayer p, CwBeaconBlockEntity beacon, String op) {
		TransceiverBlockEntity st = beacon.linkedStation();
		String blocker = beacon.chainBlocker(p.level());
		JsonObject j = new JsonObject();
		j.addProperty("kind", "cw_beacon");
		j.addProperty("op", op);
		j.addProperty("pos", beacon.getBlockPos().asLong());
		j.addProperty("callsign", beacon.callsign);
		j.addProperty("wpm", beacon.wpm);
		j.addProperty("enabled", beacon.enabled);
		j.addProperty("operating", beacon.operatingNow(p.level()));
		j.addProperty("keyingNow", beacon.keyingNow(p.level().getGameTime()));
		j.addProperty("linked", st != null);
		j.addProperty("stationLabel", st != null ? st.definition().displayName() : "");
		j.addProperty("stationMode", st != null ? st.mode.name() : "");
		j.addProperty("stationEnergy", st != null ? st.energyStorage.amount : 0L);
		j.addProperty("antennaConnected", st != null && st.txAntenna() != null);
		j.addProperty("powerWatts", st != null ? st.foldedPowerWatts() : 0.0);
		j.addProperty("energy", beacon.energyStorage.amount);
		j.addProperty("capacity", beacon.energyStorage.capacity);
		j.addProperty("blocker", blocker == null ? "" : blocker);
		j.addProperty("message", beacon.message());
		j.addProperty("frequencyHz", beacon.operatingFrequencyHz());
		j.addProperty("frequencyText", PanelService.mhzGroups(beacon.operatingFrequencyHz()));
		j.addProperty("facing", At100Block.directionName(beacon.getBlockState().getValue(CwBeaconBlock.FACING)));
		ServerPlayNetworking.send(p, new SkyfieldPackets.OpenPanel(GSON.toJson(j)));
	}
}
