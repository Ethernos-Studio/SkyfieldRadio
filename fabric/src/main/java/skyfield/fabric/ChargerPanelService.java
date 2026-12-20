package skyfield.fabric;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import team.reborn.energy.api.base.SimpleEnergyItem;

/** Server panel payload for the battery charger GUI. */
final class ChargerPanelService {
	private static final Gson GSON = new Gson();

	private ChargerPanelService() {
	}

	static void sendState(ServerPlayer player, BatteryChargerBlockEntity charger, String op) {
		JsonObject json = new JsonObject();
		json.addProperty("op", op);
		json.addProperty("kind", "battery_charger");
		json.addProperty("pos", charger.getBlockPos().asLong());
		json.addProperty("energy", charger.energyStorage.amount);
		json.addProperty("capacity", charger.energyStorage.capacity);
		json.addProperty("chargePerTick", BatteryChargerBlockEntity.CHARGE_PER_TICK);
		boolean has = charger.hasBattery();
		json.addProperty("hasBattery", has);
		json.addProperty("batteryName", has ? charger.battery().getHoverName().getString() : "");
		long stored = 0L;
		long cap = 0L;
		ItemStack battery = charger.battery();
		if (has && battery.getItem() instanceof SimpleEnergyItem item) {
			stored = item.getStoredEnergy(battery);
			cap = item.getEnergyCapacity(battery);
		}
		json.addProperty("batteryEnergy", stored);
		json.addProperty("batteryCapacity", cap);
		json.addProperty("batteryPercent", cap > 0 ? 100.0 * stored / cap : 0.0);
		ServerPlayNetworking.send(player, new SkyfieldPackets.OpenPanel(GSON.toJson(json)));
	}
}
