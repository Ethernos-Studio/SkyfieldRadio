package skyfield.fabric.compat;

import java.util.Locale;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.entity.BlockEntity;
import skyfield.fabric.PowerAdapterBlock;
import skyfield.fabric.PowerAdapterBlockEntity;
import skyfield.fabric.AntennaBlock;
import skyfield.fabric.AntennaBlockEntity;
import skyfield.fabric.ChunkAnchorBlock;
import skyfield.fabric.ChunkAnchorBlockEntity;
import skyfield.fabric.BatteryChargerBlock;
import skyfield.fabric.BatteryChargerBlockEntity;
import skyfield.fabric.TransceiverBlock;
import skyfield.fabric.TransceiverBlockEntity;
import dev.groundwave.core.rf.Coax;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.config.IPluginConfig;

/**
 * Optional Jade tooltip adapter. Jade loads the "jade" entrypoint only when
 * Jade is installed, so Skyfield still works without Jade.
 */
public final class SkyfieldJadePlugin implements IWailaPlugin {
	private static final Identifier ENERGY_UID = Identifier.fromNamespaceAndPath("skyfield", "energy");

	@Override
	public void register(IWailaCommonRegistration registration) {
		EnergyDataProvider provider = new EnergyDataProvider();
		registration.registerBlockDataProvider(provider, TransceiverBlockEntity.class);
		registration.registerBlockDataProvider(provider, PowerAdapterBlockEntity.class);
		registration.registerBlockDataProvider(provider, AntennaBlockEntity.class);
		registration.registerBlockDataProvider(provider, ChunkAnchorBlockEntity.class);
		registration.registerBlockDataProvider(provider, BatteryChargerBlockEntity.class);
	}

	@Override
	public void registerClient(IWailaClientRegistration registration) {
		EnergyComponentProvider provider = new EnergyComponentProvider();
		registration.registerBlockComponent(provider, TransceiverBlock.class);
		registration.registerBlockComponent(provider, PowerAdapterBlock.class);
		registration.registerBlockComponent(provider, AntennaBlock.class);
		registration.registerBlockComponent(provider, ChunkAnchorBlock.class);
		registration.registerBlockComponent(provider, BatteryChargerBlock.class);
	}

	private static final class EnergyDataProvider implements IServerDataProvider<BlockAccessor> {
		@Override
		public Identifier getUid() {
			return ENERGY_UID;
		}

		@Override
		public void appendServerData(CompoundTag tag, BlockAccessor accessor) {
			BlockEntity blockEntity = accessor.getBlockEntity();
			if (blockEntity instanceof TransceiverBlockEntity radio) {
				tag.putLong("energy", radio.energyStorage.amount);
				tag.putLong("capacity", radio.energyStorage.capacity);
				tag.putLong("frequency_hz", radio.frequencyHz);
				tag.putString("mode", radio.mode.name());
				tag.putDouble("power_watts", radio.powerWatts());
				tag.putBoolean("has_antenna", radio.antennaPos != null);
				tag.putInt("coax_meters", radio.coaxMeters);
				if (radio.antennaPos != null) {
					double lossDb = Coax.matchedLossDb(radio.coaxMeters, radio.frequencyHz);
					tag.putDouble("feedline_loss_db", lossDb);
					tag.putDouble("antenna_watts", Coax.deliveredPowerWatts(radio.powerWatts(), radio.coaxMeters, radio.frequencyHz));
				}
			} else if (blockEntity instanceof PowerAdapterBlockEntity adapter) {
				tag.putLong("energy", adapter.energyStorage.amount);
				tag.putLong("capacity", adapter.energyStorage.capacity);
				tag.putInt("links", adapter.links().size());
			} else if (blockEntity instanceof AntennaBlockEntity) {
				tag.putDouble("antenna_swr", AntennaBlockEntity.DEFAULT_SWR);
			} else if (blockEntity instanceof ChunkAnchorBlockEntity anchor) {
				tag.putLong("chunk_anchor_energy", anchor.energyStorage.amount);
				tag.putBoolean("chunk_anchor_running", anchor.isRunning());
			} else if (blockEntity instanceof BatteryChargerBlockEntity charger) {
				tag.putLong("charger_energy", charger.energyStorage.amount);
				tag.putLong("charger_capacity", charger.energyStorage.capacity);
				tag.putBoolean("charger_has_battery", charger.hasBattery());
				if (charger.hasBattery()) {
					tag.putString("charger_battery", charger.battery().getHoverName().getString());
				}
			}
		}
	}

	private static final class EnergyComponentProvider implements IBlockComponentProvider {
		@Override
		public Identifier getUid() {
			return ENERGY_UID;
		}

		@Override
		public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
			CompoundTag tag = accessor.getServerData();
			if (tag.contains("chunk_anchor_energy")) {
				tooltip.add(Component.literal(tag.getBooleanOr("chunk_anchor_running", false)
					? "区块加载：运行中" : "区块加载：已停止"));
				tooltip.add(Component.literal(String.format(Locale.ROOT, "Energy: %d / %d E",
					tag.getLongOr("chunk_anchor_energy", 0L), ChunkAnchorBlockEntity.CAPACITY)));
				return;
			}
			if (tag.contains("charger_energy")) {
				tooltip.add(Component.literal(String.format(Locale.ROOT, "能量：%d / %d E",
					tag.getLongOr("charger_energy", 0L), tag.getLongOr("charger_capacity", BatteryChargerBlockEntity.CAPACITY))));
				tooltip.add(Component.literal(tag.getBooleanOr("charger_has_battery", false)
					? "电池：" + tag.getStringOr("charger_battery", "") : "电池槽：空"));
				return;
			}
			if (tag.contains("antenna_swr")) {
				tooltip.add(Component.literal(String.format(Locale.ROOT, "Skyfield™ A-I-0487 鞭状天线 · SWR %.2f",
					tag.getDoubleOr("antenna_swr", AntennaBlockEntity.DEFAULT_SWR))));
				return;
			}
			if (!tag.contains("energy")) {
				return;
			}
			tooltip.add(Component.literal(String.format(Locale.ROOT, "Energy: %d / %d E",
				tag.getLongOr("energy", 0L), tag.getLongOr("capacity", 0L))));
			if (tag.contains("frequency_hz")) {
				tooltip.add(Component.literal(String.format(Locale.ROOT, "%.4f MHz · %s · %.0f W",
					tag.getLongOr("frequency_hz", 0L) / 1_000_000.0,
					tag.getStringOr("mode", "FM"), tag.getDoubleOr("power_watts", 0.0))));
				tooltip.add(Component.literal(tag.getBooleanOr("has_antenna", false)
					? "天线：已连接 · " + tag.getIntOr("coax_meters", 0) + " 米同轴馈线"
					: "天线：未连接"));
				if (tag.contains("feedline_loss_db")) {
					tooltip.add(Component.literal(String.format(Locale.ROOT, "馈线损耗 %.2f dB · 天线端 %.2f W",
						tag.getDoubleOr("feedline_loss_db", 0.0), tag.getDoubleOr("antenna_watts", 0.0))));
				}
			} else if (tag.contains("links")) {
				tooltip.add(Component.literal("Power links: " + tag.getIntOr("links", 0)));
			}
		}
	}

}
