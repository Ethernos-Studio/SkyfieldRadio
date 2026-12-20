package skyfield.fabric;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.util.Unit;
import skyfield.rig.Mode;
import skyfield.rig.PanelSpec;
import skyfield.rig.RadioDefinition;
import skyfield.rig.TxEvaluation;
import skyfield.rig.TxRequest;
import skyfield.rig.TxRules;
import dev.groundwave.core.rf.RfMath;
import team.reborn.energy.api.base.SimpleEnergyItem;

/** Item-backed F-145Mo station state, UI payload, microphone runtime and per-tick battery drain. */
final class HandheldStationService {
	static final long KEY = Long.MIN_VALUE;
	private static final Gson GSON = new Gson();
	private static final int MIC_BUFFER_SAMPLES = 4_800;
	private static final Map<UUID, MicBuffer> MICROPHONES = new HashMap<>();
	private static final Map<UUID, Double> PENDING_RX_E = new HashMap<>();
	private static final long RX_FLUSH_E = 20L;

	private HandheldStationService() {
	}

	private static CompoundTag tag(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? new CompoundTag() : data.copyTag();
	}

	private static void edit(ItemStack stack, Consumer<CompoundTag> edit) {
		CustomData.update(DataComponents.CUSTOM_DATA, stack, edit);
	}

	static boolean isHandheld(ItemStack stack) {
		return stack.getItem() == SkyfieldMod.F145MO_ITEM;
	}

	static long frequency(ItemStack stack) {
		return Math.clamp(tag(stack).getLongOr("frequency_hz", 145_500_000L), 144_000_000L, 148_000_000L);
	}

	static Mode mode(ItemStack stack) {
		try {
			return Mode.valueOf(tag(stack).getStringOr("mode", Mode.FM.name()));
		} catch (IllegalArgumentException ex) {
			return Mode.FM;
		}
	}

	static int powerIndex(ItemStack stack) {
		return Math.clamp(tag(stack).getIntOr("power_index", 0), 0, SkyfieldRadios.POWERS.length - 1);
	}

	static double powerWatts(ItemStack stack) {
		return SkyfieldRadios.POWERS[powerIndex(stack)];
	}

	static double foldedPowerWatts(ItemStack stack) {
		double swr = hasAntenna(stack) ? AntennaBlockEntity.swrAt(frequency(stack)) : 1.0;
		return powerWatts(stack) * RfMath.swrFoldbackFactor(swr);
	}

	static boolean transmitting(ItemStack stack) {
		return tag(stack).getBooleanOr("transmitting", false);
	}

	static boolean microphoneEnabled(ItemStack stack) {
		return tag(stack).getBooleanOr("microphone_enabled", false);
	}

	static boolean monitoring(ItemStack stack) {
		return tag(stack).getBooleanOr("monitor", false);
	}

	static boolean hasBattery(ItemStack stack) {
		return !tag(stack).getStringOr("battery_item", "").isEmpty();
	}

	static long batteryEnergy(ItemStack stack) {
		return Math.clamp(tag(stack).getLongOr("battery_energy", 0L), 0L, BatteryItem.CAPACITY_E);
	}

	static boolean hasAntenna(ItemStack stack) {
		var data = tag(stack);
		return data.getIntOr("antenna_item_id", -1) >= 0 || data.getBooleanOr("antenna", false);
	}

	static void setFrequency(ItemStack stack, long value) {
		edit(stack, tag -> tag.putLong("frequency_hz", Math.clamp(value, 144_000_000L, 148_000_000L)));
	}

	static void setTransmitting(ItemStack stack, boolean value) {
		edit(stack, tag -> tag.putBoolean("transmitting", value));
	}

	static void setMicrophoneEnabled(ItemStack stack, boolean value) {
		edit(stack, tag -> tag.putBoolean("microphone_enabled", value));
	}

	static void insertBattery(ItemStack handheld, ItemStack battery) {
		long energy = 0L;
		if (battery.getItem() instanceof SimpleEnergyItem item) {
			energy = item.getStoredEnergy(battery);
		}
		long stored = Math.clamp(energy, 0L, BatteryItem.CAPACITY_E);
		edit(handheld, tag -> {
			tag.putString("battery_item", "skyfield:l2a_battery");
			tag.putLong("battery_energy", stored);
		});
	}

	static ItemStack removeBattery(ServerPlayer player, ItemStack handheld) {
		if (!hasBattery(handheld)) {
			return ItemStack.EMPTY;
		}
		long energy = batteryEnergy(handheld);
		ItemStack battery = new ItemStack(SkyfieldMod.L2A_BATTERY_ITEM);
		if (battery.getItem() instanceof SimpleEnergyItem item) {
			item.setStoredEnergy(battery, energy);
		}
		edit(handheld, tag -> {
			tag.remove("battery_item");
			tag.remove("battery_energy");
		});
		return battery;
	}

	static boolean installAntenna(ItemStack handheld, ItemStack antennaStack) {
		if (hasAntenna(handheld) || !(antennaStack.getItem() instanceof HandheldAntennaItem)) {
			return false;
		}
		int id = BuiltInRegistries.ITEM.getId(antennaStack.getItem());
		edit(handheld, tag -> tag.putInt("antenna_item_id", id));
		handheld.set(SkyfieldMod.ANTENNA_INSTALLED, Unit.INSTANCE);
		return true;
	}

	static ItemStack removeAntenna(ItemStack handheld) {
		if (!hasAntenna(handheld)) {
			return ItemStack.EMPTY;
		}
		int id = tag(handheld).getIntOr("antenna_item_id", -1);
		edit(handheld, tag -> {
			tag.remove("antenna_item_id");
			tag.remove("antenna");
		});
		handheld.remove(SkyfieldMod.ANTENNA_INSTALLED);
		if (id < 0) {
			// Older item state stored only a boolean for the rubber-duck antenna.
			return new ItemStack(SkyfieldMod.RUBBER_DUCK_ANTENNA_ITEM);
		}
		return new ItemStack(BuiltInRegistries.ITEM.byId(id));
	}

	static void acceptMicrophone(ServerPlayer player, byte[] pcm) {
		MicBuffer buffer = MICROPHONES.computeIfAbsent(player.getUUID(), id -> new MicBuffer());
		int count = Math.min(pcm.length / 2, MIC_BUFFER_SAMPLES);
		if (count <= 0) {
			return;
		}
		int shift = count;
		System.arraycopy(buffer.samples, shift, buffer.samples, 0, MIC_BUFFER_SAMPLES - shift);
		for (int i = 0; i < count; i++) {
			int lo = pcm[i * 2] & 0xFF;
			int hi = pcm[i * 2 + 1];
			buffer.samples[MIC_BUFFER_SAMPLES - count + i] = (short)(lo | (hi << 8)) / 32768.0;
		}
		buffer.lastTick = player.level().getGameTime();
	}

	static double[] transmitAudio(ServerPlayer player, int samples) {
		MicBuffer buffer = MICROPHONES.get(player.getUUID());
		if (buffer == null || samples > MIC_BUFFER_SAMPLES
			|| player.level().getGameTime() - buffer.lastTick > 10L) {
			return null;
		}
		double[] result = new double[samples];
		System.arraycopy(buffer.samples, MIC_BUFFER_SAMPLES - samples, result, 0, samples);
		return result;
	}

	/** Called at END_SERVER_TICK for every player holding a F-145Mo in the main hand. */
	static void tickStations(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ItemStack stack = player.getMainHandItem();
			if (isHandheld(stack) && transmitting(stack)) {
				long required = (long)Math.ceil(foldedPowerWatts(stack) / 0.5);
				if (!hasAntenna(stack) || batteryEnergy(stack) < required) {
					setTransmitting(stack, false);
				} else {
					long newEnergy = batteryEnergy(stack) - required;
					edit(stack, tag -> tag.putLong("battery_energy", newEnergy));
				}
				continue;
			}
			ItemStack offhand = player.getOffhandItem();
			ItemStack active = isHandheld(stack) ? stack : isHandheld(offhand) ? offhand : ItemStack.EMPTY;
			boolean listening = monitoring(active) || AudioStreamService.isHandheldSession(player.getUUID());
			if (active.isEmpty() || !hasBattery(active) || !listening) {
				settlePendingRx(player, active);
				continue;
			}
			double rxWatts = SkyfieldRadios.VHF_HANDHELD_MO.receivePowerWatts();
			double pending = PENDING_RX_E.getOrDefault(player.getUUID(), 0.0) + rxWatts;
			if (pending >= RX_FLUSH_E) {
				long draw = (long)Math.floor(pending);
				pending -= draw;
				long newEnergy = Math.max(0L, batteryEnergy(active) - draw);
				edit(active, tag -> tag.putLong("battery_energy", newEnergy));
			}
			if (pending <= 1.0E-9) {
				PENDING_RX_E.remove(player.getUUID());
			} else {
				PENDING_RX_E.put(player.getUUID(), pending);
			}
		}
	}

	private static void settlePendingRx(ServerPlayer player, ItemStack active) {
		Double pending = PENDING_RX_E.remove(player.getUUID());
		if (pending == null || !isHandheld(active) || !hasBattery(active)) {
			return;
		}
		long draw = (long)Math.floor(pending);
		if (draw <= 0L) {
			return;
		}
		long newEnergy = Math.max(0L, batteryEnergy(active) - draw);
		edit(active, tag -> tag.putLong("battery_energy", newEnergy));
	}

	static void handleAction(ServerPlayer player, String op) {
		ItemStack stack = player.getMainHandItem();
		if (!isHandheld(stack)) {
			return;
		}
		if ("open_install".equals(op)) {
			sendInstallState(player, stack);
			return;
		}
		if ("install_battery".equals(op)) {
			if (!hasBattery(stack)) {
				ItemStack found = removeFirst(player, s -> s.getItem() == SkyfieldMod.L2A_BATTERY_ITEM);
				if (!found.isEmpty()) {
					insertBattery(stack, found);
				}
			}
			sendState(player, stack, "open");
			return;
		}
		if ("install_antenna".equals(op)) {
			if (!hasAntenna(stack)) {
				ItemStack found = removeFirst(player, s -> s.getItem() instanceof HandheldAntennaItem);
				if (!found.isEmpty()) {
					installAntenna(stack, found);
				}
			}
			sendState(player, stack, "open");
			return;
		}
		if ("remove_battery".equals(op)) {
			ItemStack removed = removeBattery(player, stack);
			if (!removed.isEmpty()) {
				player.addItem(removed);
			}
			sendState(player, stack, "open");
			return;
		}
		if ("remove_antenna".equals(op)) {
			ItemStack removed = removeAntenna(stack);
			if (!removed.isEmpty()) {
				player.addItem(removed);
			}
			sendState(player, stack, "open");
			return;
		}
		if ("ui_closed".equals(op)) {
			AudioStreamService.stop(player.getUUID());
			return;
		}
		if ("ptt".equals(op)) {
			setTransmitting(stack, !transmitting(stack));
		} else if ("ptt_on".equals(op) || "ptt_off".equals(op)) {
			setTransmitting(stack, "ptt_on".equals(op));
		} else if ("mic_toggle".equals(op)) {
			setMicrophoneEnabled(stack, !microphoneEnabled(stack));
		} else if ("mic_on".equals(op) || "mic_off".equals(op)) {
			setMicrophoneEnabled(stack, "mic_on".equals(op));
		} else if ("monitor_toggle".equals(op)) {
			boolean next = !monitoring(stack);
			edit(stack, tag -> tag.putBoolean("monitor", next));
		} else if ("vfo_down".equals(op)) {
			setFrequency(stack, frequency(stack) - SkyfieldRadios.TUNE_STEP_HZ);
		} else if ("vfo_up".equals(op)) {
			setFrequency(stack, frequency(stack) + SkyfieldRadios.TUNE_STEP_HZ);
		} else if ("mode".equals(op)) {
			Mode next = mode(stack) == Mode.FM ? Mode.NFM : Mode.FM;
			edit(stack, tag -> tag.putString("mode", next.name()));
		} else if ("power".equals(op)) {
			int next = (powerIndex(stack) + 1) % SkyfieldRadios.POWERS.length;
			edit(stack, tag -> tag.putInt("power_index", next));
		} else if ("refresh".equals(op)) {
			// no-op
		} else {
			return;
		}
		sendState(player, stack, "update");
	}

	static void sendState(ServerPlayer player, ItemStack stack, String op) {
		if (!isHandheld(stack)) {
			return;
		}
		RadioDefinition definition = SkyfieldRadios.VHF_HANDHELD_MO;
		PanelSpec panel = definition.panel();
		long freq = frequency(stack);
		Mode mode = mode(stack);
		double power = powerWatts(stack);
		boolean antenna = hasAntenna(stack);
		double swr = antenna ? AntennaBlockEntity.swrAt(freq) : 1.0;
		double foldedPower = power * RfMath.swrFoldbackFactor(swr);
		double mismatchLoss = RfMath.mismatchLossDb(swr);
		boolean battery = hasBattery(stack);
		long energy = batteryEnergy(stack);
		JsonObject json = new JsonObject();
		json.addProperty("op", op);
		json.addProperty("pos", KEY);
		json.addProperty("handheld", true);
		json.addProperty("model", definition.displayName());
		json.addProperty("archetype", panel.archetype().name());
		json.addProperty("rows", panel.displayRows());
		json.addProperty("cols", panel.displayColumns());
		JsonArray controls = new JsonArray();
		panel.controls().forEach(controls::add);
		json.add("controls", controls);
		json.addProperty("frequencyHz", freq);
		json.addProperty("frequencyText", String.format(java.util.Locale.ROOT, "%.4f MHz", freq / 1_000_000.0));
		json.addProperty("mode", mode.name());
		json.addProperty("power", power);
		json.addProperty("maxPower", definition.maxPowerWatts());
		json.addProperty("energy", battery ? energy : 0L);
		json.addProperty("capacity", BatteryItem.CAPACITY_E);
		TxEvaluation evaluation = TxRules.evaluate(new TxRequest(definition, freq, mode, power, antenna, swr, false,
			(double)(battery ? energy : 0L), 0.5));
		json.addProperty("allowed", evaluation.allowed());
		json.addProperty("reasonCode", evaluation.code().name());
		json.addProperty("status", evaluation.message());
		json.addProperty("antennaConnected", antenna);
		json.addProperty("feedlineLossDb", 0.0);
		json.addProperty("foldedPowerWatts", foldedPower);
		json.addProperty("swrMismatchLossDb", mismatchLoss);
		json.addProperty("effectivePowerWatts", foldedPower * Math.pow(10.0, -mismatchLoss / 10.0));
		json.addProperty("transmitting", transmitting(stack));
		json.addProperty("microphoneEnabled", microphoneEnabled(stack));
		json.addProperty("monitoring", monitoring(stack));
		json.addProperty("batteryInstalled", battery);
		ReceptionService.Result reception = ReceptionService.receiveHandheld(player, stack, 4800);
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
			AudioStreamService.register(player, KEY);
		}
	}

	private static void sendInstallState(ServerPlayer player, ItemStack stack) {
		JsonObject json = new JsonObject();
		json.addProperty("op", "open");
		json.addProperty("kind", "handheld_install");
		json.addProperty("pos", KEY);
		json.addProperty("hasBattery", hasBattery(stack));
		json.addProperty("hasAntenna", hasAntenna(stack));
		json.addProperty("batteryEnergy", batteryEnergy(stack));
		json.addProperty("batteryCapacity", BatteryItem.CAPACITY_E);
		ServerPlayNetworking.send(player, new SkyfieldPackets.OpenPanel(GSON.toJson(json)));
	}

	private static ItemStack removeFirst(ServerPlayer player,
			java.util.function.Predicate<ItemStack> filter) {
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack candidate = inventory.getItem(i);
			if (filter.test(candidate)) {
				ItemStack result = candidate.copyWithCount(1);
				inventory.removeItem(i, 1);
				return result;
			}
		}
		return ItemStack.EMPTY;
	}

	private static final class MicBuffer {
		final double[] samples = new double[MIC_BUFFER_SAMPLES];
		long lastTick = Long.MIN_VALUE;
	}
}
