package skyfield.fabric;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Locale;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import dev.groundwave.core.rf.RfMath;
import net.minecraft.world.phys.Vec3;
import dev.groundwave.core.rf.Coax;
import skyfield.rig.PanelSpec;
import skyfield.rig.RadioDefinition;
import skyfield.rig.TxEvaluation;
import skyfield.rig.TxRequest;
import skyfield.rig.TxRules;
import team.reborn.energy.api.base.SimpleEnergyItem;

final class PanelService {
	static String mhzGroups(long hz) {
		return String.format(java.util.Locale.ROOT, "%03d.%03d.%03d MHz",
			hz / 1_000_000L, (hz / 1_000L) % 1_000L, hz % 1_000L);
	}
	private static final Gson GSON = new Gson();

	private PanelService() {
	}

	static void sendState(ServerPlayer player, TransceiverBlockEntity station, String op) {
		RadioDefinition definition = station.definition();
		PanelSpec panel = definition.panel();
		JsonObject json = new JsonObject();
		json.addProperty("op", op);
		json.addProperty("pos", station.getBlockPos().asLong());
		json.addProperty("model", definition.displayName());
		json.addProperty("archetype", panel.archetype().name());
		json.addProperty("rows", panel.displayRows());
		json.addProperty("cols", panel.displayColumns());
		JsonArray controls = new JsonArray();
		panel.controls().forEach(controls::add);
		json.add("controls", controls);
		json.addProperty("frequencyHz", station.frequencyHz);
		json.addProperty("frequencyText", mhzGroups(station.frequencyHz));
		json.addProperty("duplex", station.isDuplex());
		json.addProperty("rxFrequencyHz", station.receiveFrequencyHz());
		json.addProperty("txFrequencyHz", station.frequencyHz);
		json.addProperty("repeaterSplit", station.repeaterSplit);
		json.addProperty("ctcssTxHz", station.ctcssTxHz);
		json.addProperty("ctcssRxHz", station.ctcssRxHz);
		json.addProperty("rxFrequencyText", "RX " + mhzGroups(station.receiveFrequencyHz()));
		json.addProperty("mode", station.mode.name());
		json.addProperty("power", station.powerWatts());
		json.addProperty("maxPower", definition.maxPowerWatts());
		json.addProperty("energy", station.energyStorage.amount);
		json.addProperty("capacity", station.energyStorage.capacity);

		AntennaEndpoint antenna = station.txAntenna();
		boolean antennaConnected = antenna != null;
		double swr = antennaConnected ? antenna.swrAtCurrentModel(station.frequencyHz) : 1.0;
		// energyStorage.amount is the tiny per-tick E buffer, not a continuous
		// input-power rating. While a PTT is already active the PA has just paid
		// (20 E/t at 10 W / 0.5 efficiency) and may show 10 E until the end-of-
		// tick adapter refill; treating that as "供电不足" is a false alarm.
		double requiredInputForStatus = station.powerWatts() / 0.5;
		double availableInputForStatus = station.transmitting
			? Math.max(station.energyStorage.amount, requiredInputForStatus)
			: station.energyStorage.amount;
		TxEvaluation evaluation = TxRules.evaluate(new TxRequest(
			definition,
			station.frequencyHz,
			station.mode,
			station.powerWatts(),
			antennaConnected,
			swr,
			false,
			availableInputForStatus,
			0.5
		));
		json.addProperty("allowed", evaluation.allowed());
		json.addProperty("reasonCode", evaluation.code().name());
		json.addProperty("status", evaluation.message());
		double feedlineLossDb = antennaConnected ? Coax.matchedLossDb(station.txCoaxMeters(), station.frequencyHz) : 0.0;
		double inputSwr = Coax.inputSwr(swr, feedlineLossDb);
		double foldbackFactor = RfMath.swrFoldbackFactor(inputSwr);
		double foldedPowerWatts = station.powerWatts() * foldbackFactor;
		double mismatchLossDb = RfMath.mismatchLossDb(swr);
		json.addProperty("antennaConnected", antennaConnected);
		json.addProperty("feedlineLossDb", feedlineLossDb);
		json.addProperty("foldbackFactor", foldbackFactor);
		json.addProperty("foldedPowerWatts", foldedPowerWatts);
		json.addProperty("swrMismatchLossDb", mismatchLossDb);
		json.addProperty("inputSwr", inputSwr);
		json.addProperty("antennaSwr", swr);
		json.addProperty("tuneStepHz", station.tuneStepHz());
		json.addProperty("coaxMeters", station.txCoaxMeters());
		if (!definition.bands().isEmpty()) {
			json.addProperty("bandLowHz", definition.bands().get(0).lowHz());
			json.addProperty("bandHighHz", definition.bands().get(definition.bands().size() - 1).highHz());
		}
		json.addProperty("effectivePowerWatts", foldedPowerWatts * Math.pow(10.0, -(feedlineLossDb + mismatchLossDb) / 10.0));
		json.addProperty("transmitting", station.transmitting);
		json.addProperty("beaconKeying", station.beaconKeyingActive());
		json.addProperty("microphoneEnabled", station.microphoneEnabled);
		json.addProperty("cwKeyed", station.cwKeyed);
		ReceptionService.Result reception = ReceptionService.receive(player.level(), station);
		if (station.getBlockState().is(SkyfieldMod.TRANSCEIVER)) {
			json.addProperty("ui", "f111_lcd");
			JsonArray mf = new JsonArray(), mm = new JsonArray();
			for (int i = 0; i < 6; i++) {
				mf.add(station.memoryFreqHz(i));
				mm.add(station.memoryMode(i).name());
			}
			json.add("memFreq", mf);
			json.add("memMode", mm);
		}
		json.addProperty("hasSignal", reception != null);
		if (reception != null) {
			json.addProperty("signalDbm", reception.signalDbm());
			json.addProperty("snrDb", reception.snrDb());
			json.addProperty("sUnits", reception.sUnits());
			json.addProperty("sMeterText", reception.sMeterText());
			json.addProperty("squelched", reception.squelched());
		}
		ServerPlayNetworking.send(player, new SkyfieldPackets.OpenPanel(GSON.toJson(json)));
		if ("open".equals(op)) {
			AudioStreamService.register(player, station.getBlockPos());
		}
	}

	static void handleAction(ServerPlayer player, SkyfieldPackets.PanelAction action) {
		if ("ui_closed".equals(action.op())) {
			AudioStreamService.stop(player.getUUID());
			if (player.level().hasChunkAt(BlockPos.of(action.pos()))
				&& player.level().getBlockEntity(BlockPos.of(action.pos())) instanceof TransceiverBlockEntity closed) {
				closed.setCwKeyed(false);
			}
			// Closing the screen must stop the client capture/audio stream, but
			// a latched transceiver PTT is an operator state and must survive
			// ESC. Only the explicit stop/PTT controls change transmitting.
			return;
		}
		if (action.pos() == HandheldStationService.KEY) {
			HandheldStationService.handleAction(player, action.op());
			return;
		}
		if (action.op().startsWith("hm_")) {
			Mpc100mService.handle(player, action.op(), action.arg());
			return;
		}
		ServerLevel level = player.level();
		BlockPos pos = BlockPos.of(action.pos());
		if (!level.hasChunkAt(pos)) {
			return;
		}
		if (player.distanceToSqr(Vec3.atCenterOf(pos)) > Math.pow(player.blockInteractionRange() + 1.5, 2.0)) {
			return;
		}
		if (level.getBlockEntity(pos) instanceof GroundHfAntennaBlockEntity ghbe) {
			if (ghbe.kind() == AntennaKind.HF_IV_070) {
				IvPanelService.handleAction(player, ghbe, action.op(), action.arg());
				return;
			}
			if (ghbe.kind() == AntennaKind.HF_GP_070) {
				HfGpPanelService.handleAction(player, ghbe, action.op(), action.arg());
				return;
			}
		}
		if (level.getBlockEntity(pos) instanceof AntennaBlockEntity abe
			&& (abe.getBlockState().is(SkyfieldMod.AGP_144) || abe.getBlockState().is(SkyfieldMod.AGP_185))) {
			GpPanelService.handleAction(player, abe, action.op(), action.arg());
			return;
		}
		if (level.getBlockEntity(pos) instanceof AudioConsoleBlockEntity console) {
			switch (action.op()) {
				case "console_toggle" -> console.toggleBroadcasting();
				case "console_program" -> console.nextProgram();
				case "console_refresh" -> {
					ProgramLibrary.refresh();
					console.ensureProgramValid();
				}
				default -> {
					return;
				}
			}
			ConsolePanelService.sendState(player, console, "update");
			return;
		}
		if (level.getBlockEntity(pos) instanceof BatteryChargerBlockEntity charger) {
			switch (action.op()) {
				case "charger_insert" -> insertBatteryFromInventory(player, charger);
				case "charger_take" -> {
					if (charger.hasBattery()) {
						ItemStack out = charger.takeBattery();
						if (!player.addItem(out)) {
							net.minecraft.world.level.block.Block.popResource(level, pos, out);
						}
					}
				}
				case "charger_refresh" -> {
				}
				default -> {
					return;
				}
			}
			ChargerPanelService.sendState(player, charger, "update");
			return;
		}
		if (level.getBlockEntity(pos) instanceof PowerAdapterBlockEntity adapter) {
			if ("refresh_adapter".equals(action.op())) {
				AdapterPanelService.sendState(player, adapter, "update");
			} else if ("reclaim_wires".equals(action.op())) {
				if (adapter.reclaimAll(level)) {
					player.sendOverlayMessage(net.minecraft.network.chat.Component.literal("已回收全部电源线"));
				}
				AdapterPanelService.sendState(player, adapter, "update");
			}
			return;
		}
		if (level.getBlockEntity(pos) instanceof BatteryStorageBlockEntity storage) {
			if ("storage_refresh".equals(action.op())) {
				BatteryStoragePanelService.sendState(player, storage, "update");
			}
			return;
		}
		if (level.getBlockEntity(pos) instanceof RepeaterControllerBlockEntity rc) {
			switch (action.op()) {
				case "rc_toggle" -> rc.toggleEnabled();
				case "rc_ident" -> rc.requestIdent();
				case "rc_callsign" -> rc.setCallsign(action.arg());
				case "rc_ctcss_rx" -> rc.setRxCtcssHz(parseCtcssHzArg(action.arg()));
				case "rc_ctcss_tx" -> rc.setTxCtcssHz(parseCtcssHzArg(action.arg()));
				case "rc_ctcss_rx_step" -> rc.setRxCtcssHz(Ctcss.stepStandardHz(rc.rxCtcssHz(), parseDirection(action.arg())));
				case "rc_ctcss_tx_step" -> rc.setTxCtcssHz(Ctcss.stepStandardHz(rc.txCtcssHz(), parseDirection(action.arg())));
				case "rc_refresh" -> {
				}
				default -> {
					return;
				}
			}
			RepeaterPanelService.sendState(player, rc, "update");
			return;
		}
		if (level.getBlockEntity(pos) instanceof AntennaMountBlockEntity mount) {
			switch (action.op()) {
				case "mount_yaw_down" -> mount.adjustYaw(-5);
				case "mount_yaw_up" -> mount.adjustYaw(5);
				case "mount_pitch_down" -> mount.adjustPitch(-5);
				case "mount_pitch_up" -> mount.adjustPitch(5);
				case "mount_height_down" -> mount.adjustHeight(-0.05f);
				case "mount_height_up" -> mount.adjustHeight(0.05f);
				case "mount_zero" -> mount.zeroPose();
				case "mount_remove" -> mount.removeAntenna(player);
				case "mount_set_id" -> mount.setBluetoothId(action.arg());
				case "mount_set_angle" -> {
					String[] p = action.arg().trim().split("[ ,]+");
					if (p.length == 2) try { mount.setAngles(Float.parseFloat(p[0]), Float.parseFloat(p[1])); } catch (NumberFormatException ignored) { }
				}
				case "mount_refresh" -> {
				}
				default -> {
					return;
				}
			}
			MountPanelService.sendState(player, mount, "update");
			return;
		}
		if (level.getBlockEntity(pos) instanceof Mpc100BlockEntity mpc) {
			if ("mpc_connect".equals(action.op())) mpc.connectBluetooth(action.arg());
			else if ("mpc_disconnect".equals(action.op())) mpc.disconnectBluetooth();
			else if ("mpc_track_coord".equals(action.op())) {
				String[] p = action.arg().trim().split("[ ,]+");
				if (p.length == 3) try { mpc.trackCoordinates(Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2])); } catch (NumberFormatException ignored) { }
			} else if ("mpc_stop_tracking".equals(action.op())) mpc.stopTracking();
			else if ("mpc_set_angle".equals(action.op())) {
				String[] p = action.arg().trim().split("[ ,]+");
				if (p.length == 2) try { mpc.setAngles(Float.parseFloat(p[0]), Float.parseFloat(p[1])); } catch (NumberFormatException ignored) { }
			}
			else if ("mpc_refresh".equals(action.op())) {
			}
			else if ("mpc_track".equals(action.op())) mpc.toggleTracking(player);
			else mpc.adjust(action.op());
			MpcPanelService.sendState(player, mpc);
			return;
		}
		if (level.getBlockEntity(pos) instanceof At100BlockEntity atu) {
			AtuPanelService.handle(player, atu, action);
			return;
		}
		if (level.getBlockEntity(pos) instanceof CwBeaconBlockEntity beacon) {
			BeaconPanelService.handle(player, beacon, action);
			return;
		}
		if (level.getBlockEntity(pos) instanceof NetworkServerBlockEntity ns) {
			NetworkServerPanelService.handle(player, ns, action);
			return;
		}
		if (!(level.getBlockEntity(pos) instanceof TransceiverBlockEntity station)) {
			return;
		}
		switch (action.op()) {
				case "vfo_down" -> station.tune(-station.tuneStepHz());
				case "vfo_up" -> station.tune(station.tuneStepHz());
				case "set_frequency" -> {
					try {
						long hz = Math.round(Double.parseDouble(action.arg().trim()) * 1_000_000.0);
						if (!station.setFrequencyHz(hz) && player instanceof ServerPlayer sp) {
							sp.sendOverlayMessage(net.minecraft.network.chat.Component.literal("频率不在该机型的允许波段内"));
						}
					} catch (NumberFormatException ignored) { }
				}
				case "rx_down" -> station.tuneRx(-station.tuneStepHz());
				case "rx_up" -> station.tuneRx(station.tuneStepHz());
			case "mode" -> station.cycleMode();
			case "power" -> station.cyclePower();
			case "mode_set" -> {
				try {
					station.setMode(skyfield.rig.Mode.valueOf(action.arg().trim().toUpperCase(java.util.Locale.ROOT)));
				} catch (IllegalArgumentException ignored) { }
			}
			case "power_set" -> {
				try { station.setPowerWatts(Double.parseDouble(action.arg().trim())); }
				catch (NumberFormatException ignored) { }
			}
			case "mem_store" -> station.storeMemory(parseSlot(action.arg()));
			case "mem_recall" -> station.recallMemory(parseSlot(action.arg()));
			case "mem_clear" -> station.clearMemory(parseSlot(action.arg()));
			case "repeater_split" -> station.setRepeaterSplit(!station.repeaterSplit);
			case "repeater_offset" -> {
				try {
					double offMhz = Double.parseDouble(action.arg().trim());
					long rxHz = station.receiveFrequencyHz();
					long txHz = Math.round(rxHz + offMhz * 1_000_000.0);
					if (!station.setSplitFrequencies(txHz, rxHz)) {
						player.sendOverlayMessage(net.minecraft.network.chat.Component.literal("中继上下行频率超出波段范围"));
					}
				} catch (NumberFormatException ignored) { }
			}
			case "tx_freq_set" -> {
				try {
					long hz = Math.round(Double.parseDouble(action.arg().trim()) * 1_000_000.0);
					if (!station.setFrequencyHz(hz)) {
						player.sendOverlayMessage(net.minecraft.network.chat.Component.literal("发射频率超出波段范围"));
					}
				} catch (NumberFormatException ignored) { }
			}
			case "rx_freq_set" -> {
				try {
					long hz = Math.round(Double.parseDouble(action.arg().trim()) * 1_000_000.0);
					if (!station.setReceiveFrequencyHz(hz)) {
						player.sendOverlayMessage(net.minecraft.network.chat.Component.literal("接收频率超出波段范围"));
					}
				} catch (NumberFormatException ignored) { }
			}
			case "ctcss_tx_step" -> station.setCtcssTxHz(Ctcss.stepStandardHz(station.ctcssTxHz, parseDirection(action.arg())));
			case "ctcss_rx_step" -> station.setCtcssRxHz(Ctcss.stepStandardHz(station.ctcssRxHz, parseDirection(action.arg())));
			case "ctcss_tx_set" -> station.setCtcssTxHz(parseCtcssHzArg(action.arg()));
			case "ctcss_rx_set" -> station.setCtcssRxHz(parseCtcssHzArg(action.arg()));
			case "ptt" -> station.toggleTransmitting();
			case "ptt_on" -> station.setTransmitting(true);
			case "ptt_off" -> station.setTransmitting(false);
			case "mic_on" -> station.setMicrophoneEnabled(true);
			case "mic_off" -> station.setMicrophoneEnabled(false);
			case "mic_toggle" -> station.toggleMicrophone();
			case "cw_key" -> station.setCwKeyed(!station.cwKeyed);
			case "cw_down" -> station.setCwKeyed(true);
			case "cw_up" -> station.setCwKeyed(false);
			case "refresh" -> {
			}
			default -> {
				return;
			}
		}
		sendState(player, station, "update");
	}

	private static int parseSlot(String arg) {
		try { return Math.clamp(Integer.parseInt(arg.trim()), 0, 5); }
		catch (NumberFormatException e) { return 0; }
	}

	private static int parseDirection(String arg) {
		try { return Integer.parseInt(arg.trim()) >= 0 ? 1 : -1; }
		catch (NumberFormatException e) { return 1; }
	}

	private static double parseCtcssHzArg(String arg) {
		String t = arg == null ? "" : arg.trim().toLowerCase(java.util.Locale.ROOT);
		if (t.isEmpty() || t.equals("0") || t.equals("off") || t.equals("关")) return 0.0;
		try { return Double.parseDouble(t); }
		catch (NumberFormatException e) { return -1.0; }
	}

	private static void insertBatteryFromInventory(ServerPlayer player, BatteryChargerBlockEntity charger) {
		if (charger.hasBattery()) {
			return;
		}
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (stack.getItem() instanceof SimpleEnergyItem && charger.acceptBattery(stack)) {
				inventory.removeItem(i, 1);
				return;
			}
		}
		player.sendOverlayMessage(net.minecraft.network.chat.Component.literal("背包里没有可充电的电池"));
	}
}
