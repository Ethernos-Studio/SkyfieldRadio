package skyfield.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.network.chat.Component;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Unit;
import com.mojang.serialization.Codec;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import team.reborn.energy.api.EnergyStorage;

import java.util.Set;

public final class SkyfieldMod implements ModInitializer {
	public static final String MOD_ID = "skyfield";
	public static final Logger LOGGER = LoggerFactory.getLogger("skyfield");
	public static final DataComponentType<Unit> ANTENNA_INSTALLED = Registry.register(
		BuiltInRegistries.DATA_COMPONENT_TYPE,
		Identifier.fromNamespaceAndPath(MOD_ID, "antenna_installed"),
		DataComponentType.<Unit>builder()
			.persistent(Codec.BOOL.xmap(ignored -> Unit.INSTANCE, unit -> true))
			.networkSynchronized(StreamCodec.unit(Unit.INSTANCE))
			.build()
	);
	public static final Identifier TRANSCEIVER_ID = Identifier.fromNamespaceAndPath(MOD_ID, "transceiver");
	public static final TransceiverBlock TRANSCEIVER = Registry.register(
		BuiltInRegistries.BLOCK,
		TRANSCEIVER_ID,
		new TransceiverBlock(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).noOcclusion().setId(ResourceKey.create(Registries.BLOCK, TRANSCEIVER_ID)))
	);
	public static final Identifier F145MO_ID = Identifier.fromNamespaceAndPath(MOD_ID, "f145mo");
	public static final Identifier F3_151_ID = Identifier.fromNamespaceAndPath(MOD_ID, "f3_151");
	public static final TransceiverBlock F3_151 = Registry.register(
		BuiltInRegistries.BLOCK,
		F3_151_ID,
		new TransceiverBlock(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, F3_151_ID)))
	);
	public static final Identifier F3_151_E_ID = Identifier.fromNamespaceAndPath(MOD_ID, "f3_151e");
	public static final TransceiverBlock F3_151_E = Registry.register(
		BuiltInRegistries.BLOCK,
		F3_151_E_ID,
		new TransceiverBlock(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, F3_151_E_ID)))
	);
	public static final Identifier F4_150_ID = Identifier.fromNamespaceAndPath(MOD_ID, "f4_150");
	public static final TransceiverBlock F4_150 = Registry.register(BuiltInRegistries.BLOCK, F4_150_ID,
		new TransceiverBlock(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, F4_150_ID))));
	public static final Identifier F4_112_ID = Identifier.fromNamespaceAndPath(MOD_ID, "f4_112");
	public static final TransceiverBlock F4_112 = Registry.register(BuiltInRegistries.BLOCK, F4_112_ID,
		new TransceiverBlock(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, F4_112_ID))));
	public static final BlockEntityType<TransceiverBlockEntity> TRANSCEIVER_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE,
		TRANSCEIVER_ID,
		new BlockEntityType<>(TransceiverBlockEntity::new, Set.of(TRANSCEIVER, F3_151, F3_151_E, F4_150, F4_112))
	);
	public static final Item TRANSCEIVER_ITEM = Registry.register(
		BuiltInRegistries.ITEM,
		TRANSCEIVER_ID,
		new BlockItem(
			TRANSCEIVER,
			new Item.Properties().setId(ResourceKey.create(Registries.ITEM, TRANSCEIVER_ID)).stacksTo(64).useBlockDescriptionPrefix()
		)
	);
	public static final Item F145MO_ITEM = Registry.register(
		BuiltInRegistries.ITEM,
		F145MO_ID,
		new HandheldRadioItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, F145MO_ID)).stacksTo(1))
	);
	public static final Item F3_151_ITEM = Registry.register(
		BuiltInRegistries.ITEM,
		F3_151_ID,
		new BlockItem(F3_151, new Item.Properties().setId(ResourceKey.create(Registries.ITEM, F3_151_ID)).stacksTo(64).useBlockDescriptionPrefix())
	);
	public static final Item F3_151_E_ITEM = Registry.register(
		BuiltInRegistries.ITEM,
		F3_151_E_ID,
		new BlockItem(F3_151_E, new Item.Properties().setId(ResourceKey.create(Registries.ITEM, F3_151_E_ID)).stacksTo(64).useBlockDescriptionPrefix())
	);
	public static final Item F4_150_ITEM = Registry.register(BuiltInRegistries.ITEM, F4_150_ID,
		new BlockItem(F4_150, new Item.Properties().setId(ResourceKey.create(Registries.ITEM, F4_150_ID)).stacksTo(16).useBlockDescriptionPrefix()));
	public static final Item F4_112_ITEM = Registry.register(BuiltInRegistries.ITEM, F4_112_ID,
		new BlockItem(F4_112, new Item.Properties().setId(ResourceKey.create(Registries.ITEM, F4_112_ID)).stacksTo(16).useBlockDescriptionPrefix()));
	public static final Identifier POWER_ADAPTER_ID = Identifier.fromNamespaceAndPath(MOD_ID, "power_adapter");
	public static final PowerAdapterBlock POWER_ADAPTER = Registry.register(
		BuiltInRegistries.BLOCK,
		POWER_ADAPTER_ID,
		new PowerAdapterBlock(BlockBehaviour.Properties.of().strength(1.5F, 4.0F).setId(ResourceKey.create(Registries.BLOCK, POWER_ADAPTER_ID)))
	);
	public static final BlockEntityType<PowerAdapterBlockEntity> POWER_ADAPTER_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE,
		POWER_ADAPTER_ID,
		new BlockEntityType<>(PowerAdapterBlockEntity::new, Set.of(POWER_ADAPTER))
	);
	public static final Item POWER_ADAPTER_ITEM = Registry.register(
		BuiltInRegistries.ITEM,
		POWER_ADAPTER_ID,
		new BlockItem(
			POWER_ADAPTER,
			new Item.Properties().setId(ResourceKey.create(Registries.ITEM, POWER_ADAPTER_ID)).stacksTo(64).useBlockDescriptionPrefix()
		)
	);
	public static final Identifier ADVANCED_POWER_ADAPTER_ID = Identifier.fromNamespaceAndPath(MOD_ID, "advanced_power_adapter");
	public static final PowerAdapterBlock ADVANCED_POWER_ADAPTER = Registry.register(
		BuiltInRegistries.BLOCK,
		ADVANCED_POWER_ADAPTER_ID,
		new PowerAdapterBlock(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).setId(ResourceKey.create(Registries.BLOCK, ADVANCED_POWER_ADAPTER_ID)))
	);
	public static final BlockEntityType<PowerAdapterBlockEntity> ADVANCED_POWER_ADAPTER_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE,
		ADVANCED_POWER_ADAPTER_ID,
		new BlockEntityType<>(PowerAdapterBlockEntity::new, Set.of(ADVANCED_POWER_ADAPTER))
	);
	public static final Item ADVANCED_POWER_ADAPTER_ITEM = Registry.register(
		BuiltInRegistries.ITEM,
		ADVANCED_POWER_ADAPTER_ID,
		new BlockItem(
			ADVANCED_POWER_ADAPTER,
			new Item.Properties().setId(ResourceKey.create(Registries.ITEM, ADVANCED_POWER_ADAPTER_ID)).stacksTo(64).useBlockDescriptionPrefix()
		)
	);
	public static final Identifier POWER_HUB_ID = Identifier.fromNamespaceAndPath(MOD_ID, "power_hub");
	public static final PowerAdapterBlock POWER_HUB = Registry.register(
		BuiltInRegistries.BLOCK,
		POWER_HUB_ID,
		new PowerAdapterBlock(BlockBehaviour.Properties.of().strength(1.5F, 4.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, POWER_HUB_ID)))
	);
	public static final BlockEntityType<PowerAdapterBlockEntity> POWER_HUB_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE,
		POWER_HUB_ID,
		new BlockEntityType<>(PowerAdapterBlockEntity::new, Set.of(POWER_HUB))
	);
	public static final Item POWER_HUB_ITEM = Registry.register(
		BuiltInRegistries.ITEM,
		POWER_HUB_ID,
		new BlockItem(
			POWER_HUB,
			new Item.Properties().setId(ResourceKey.create(Registries.ITEM, POWER_HUB_ID)).stacksTo(64).useBlockDescriptionPrefix()
		)
	);
	public static final Item POWER_WIRE_2M = registerPowerWire(2);
	public static final Item POWER_WIRE_5M = registerPowerWire(5);
	public static final Item POWER_WIRE_10M = registerPowerWire(10);
	public static final Item POWER_WIRE_20M = registerPowerWire(20);
	public static final Item POWER_WIRE_50M = registerPowerWire(50);
	public static final Item COAX_2M = registerCoaxWire(2);
	public static final Item COAX_5M = registerCoaxWire(5);
	public static final Item COAX_10M = registerCoaxWire(10);
	public static final Item COAX_20M = registerCoaxWire(20);
	public static final Item COAX_50M = registerCoaxWire(50);
	public static final Item CABLE_TOOL_ITEM = Registry.register(
		BuiltInRegistries.ITEM,
		Identifier.fromNamespaceAndPath(MOD_ID, "cable_tool"),
		new CableToolItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(MOD_ID, "cable_tool"))).stacksTo(1))
	);
	public static final Identifier ANTENNA_ID = Identifier.fromNamespaceAndPath(MOD_ID, "antenna");
	public static final AntennaBlock ANTENNA = Registry.register(
		BuiltInRegistries.BLOCK,
		ANTENNA_ID,
		new AntennaBlock(BlockBehaviour.Properties.of().strength(1.5F, 4.0F).noOcclusion().setId(ResourceKey.create(Registries.BLOCK, ANTENNA_ID)))
	);
	public static final Identifier RUBBER_DUCK_ANTENNA_ID = Identifier.fromNamespaceAndPath(MOD_ID, "rubber_duck_antenna");
	public static final Identifier AGP_144_ID = Identifier.fromNamespaceAndPath(MOD_ID, "agp_144");
	public static final AntennaBlock AGP_144 = Registry.register(
		BuiltInRegistries.BLOCK,
		AGP_144_ID,
		new AntennaBlock(BlockBehaviour.Properties.of().strength(1.5F, 4.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, AGP_144_ID)))
	);
	public static final Identifier AGP_185_ID = Identifier.fromNamespaceAndPath(MOD_ID, "agp_185");
	public static final TallAntennaBlock AGP_185 = Registry.register(
		BuiltInRegistries.BLOCK,
		AGP_185_ID,
		new TallAntennaBlock(BlockBehaviour.Properties.of().strength(1.5F, 4.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, AGP_185_ID)))
	);
	public static final Identifier YAGI_U4V7_15_ID = Identifier.fromNamespaceAndPath(MOD_ID, "a_y_u4v7_15");
	public static final YagiAntennaBlock A_Y_U4V7_15 = Registry.register(
		BuiltInRegistries.BLOCK,
		YAGI_U4V7_15_ID,
		new YagiAntennaBlock(BlockBehaviour.Properties.of().strength(1.8F, 4.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, YAGI_U4V7_15_ID)))
	);
	public static final Identifier YAGI_U5V3_15_ID = Identifier.fromNamespaceAndPath(MOD_ID, "a_y_u5v3_15");
	public static final YagiAntennaBlock A_Y_U5V3_15 = Registry.register(
		BuiltInRegistries.BLOCK,
		YAGI_U5V3_15_ID,
		new YagiAntennaBlock(BlockBehaviour.Properties.of().strength(1.8F, 4.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, YAGI_U5V3_15_ID)))
	);
	public static final Identifier YAGI_U7V4_15_ID = Identifier.fromNamespaceAndPath(MOD_ID, "a_y_u7v4_15");
	public static final YagiAntennaBlock A_Y_U7V4_15 = Registry.register(
		BuiltInRegistries.BLOCK,
		YAGI_U7V4_15_ID,
		new YagiAntennaBlock(BlockBehaviour.Properties.of().strength(1.8F, 4.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, YAGI_U7V4_15_ID)))
	);
	public static final BlockEntityType<AntennaBlockEntity> ANTENNA_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE,
		ANTENNA_ID,
		new BlockEntityType<>(AntennaBlockEntity::new, Set.of(ANTENNA, AGP_144, AGP_185, A_Y_U4V7_15, A_Y_U5V3_15, A_Y_U7V4_15))
	);
	public static final Item ANTENNA_ITEM = Registry.register(
		BuiltInRegistries.ITEM,
		ANTENNA_ID,
		new MountedAntennaItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, ANTENNA_ID)).stacksTo(64), AntennaKind.WHIP)
	);
	public static final Item RUBBER_DUCK_ANTENNA_ITEM = Registry.register(
		BuiltInRegistries.ITEM,
		RUBBER_DUCK_ANTENNA_ID,
		new HandheldAntennaItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, RUBBER_DUCK_ANTENNA_ID)).stacksTo(16), 0.487)
	);
	public static final Item AGP_144_ITEM = Registry.register(
		BuiltInRegistries.ITEM, AGP_144_ID,
		new BlockItem(AGP_144, new Item.Properties().setId(ResourceKey.create(Registries.ITEM, AGP_144_ID)).stacksTo(64).useBlockDescriptionPrefix())
	);
	public static final Item AGP_185_ITEM = Registry.register(
		BuiltInRegistries.ITEM, AGP_185_ID,
		new BlockItem(AGP_185, new Item.Properties().setId(ResourceKey.create(Registries.ITEM, AGP_185_ID)).stacksTo(64).useBlockDescriptionPrefix())
	);
	public static final Item A_Y_U4V7_15_ITEM = Registry.register(
		BuiltInRegistries.ITEM, YAGI_U4V7_15_ID,
		new MountedAntennaItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, YAGI_U4V7_15_ID)).stacksTo(16), AntennaKind.YAGI_U4V7_15)
	);
	public static final Item A_Y_U5V3_15_ITEM = Registry.register(
		BuiltInRegistries.ITEM, YAGI_U5V3_15_ID,
		new MountedAntennaItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, YAGI_U5V3_15_ID)).stacksTo(16), AntennaKind.YAGI_U5V3_15)
	);
	public static final Item A_Y_U7V4_15_ITEM = Registry.register(
		BuiltInRegistries.ITEM, YAGI_U7V4_15_ID,
		new MountedAntennaItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, YAGI_U7V4_15_ID)).stacksTo(16), AntennaKind.YAGI_U7V4_15)
	);
	public static final Identifier A_DP_070_ID = Identifier.fromNamespaceAndPath(MOD_ID, "a_dp_070");
	public static final Item A_DP_070_ITEM = Registry.register(BuiltInRegistries.ITEM, A_DP_070_ID,
		new MountedAntennaItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, A_DP_070_ID)).stacksTo(16), AntennaKind.HF_DP_070));
	public static final Identifier A_IV_070_ID = Identifier.fromNamespaceAndPath(MOD_ID, "a_iv_070");
	public static final Item A_IV_070_ITEM = Registry.register(BuiltInRegistries.ITEM, A_IV_070_ID,
		new MountedAntennaItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, A_IV_070_ID)).stacksTo(16), AntennaKind.HF_IV_070));
	public static final Identifier A_FD_3B_ID = Identifier.fromNamespaceAndPath(MOD_ID, "a_fd_3b");
	public static final Item A_FD_3B_ITEM = Registry.register(BuiltInRegistries.ITEM, A_FD_3B_ID,
		new MountedAntennaItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, A_FD_3B_ID)).stacksTo(16), AntennaKind.HF_FD_3B));
	public static final Identifier A_EF_100_ID = Identifier.fromNamespaceAndPath(MOD_ID, "a_ef_100");
	public static final Item A_EF_100_ITEM = Registry.register(BuiltInRegistries.ITEM, A_EF_100_ID,
		new MountedAntennaItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, A_EF_100_ID)).stacksTo(16), AntennaKind.HF_EF_100));
	public static final Identifier A_LV_070_ID = Identifier.fromNamespaceAndPath(MOD_ID, "a_lv_070");
	public static final Item A_LV_070_ITEM = Registry.register(BuiltInRegistries.ITEM, A_LV_070_ID,
		new MountedAntennaItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, A_LV_070_ID)).stacksTo(16), AntennaKind.HF_LV_070));
	public static final Identifier A_GP_070_ID = Identifier.fromNamespaceAndPath(MOD_ID, "a_gp_070");
	public static final Item A_GP_070_ITEM = Registry.register(BuiltInRegistries.ITEM, A_GP_070_ID,
		new MountedAntennaItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, A_GP_070_ID)).stacksTo(16), AntennaKind.HF_GP_070));
	public static final GroundHfAntennaBlock A_GP_070_BLOCK = Registry.register(BuiltInRegistries.BLOCK, A_GP_070_ID,
		new GroundHfAntennaBlock(BlockBehaviour.Properties.of().strength(1.5F, 4.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, A_GP_070_ID)), AntennaKind.HF_GP_070));
	public static final GroundHfAntennaBlock A_IV_070_BLOCK = Registry.register(BuiltInRegistries.BLOCK, A_IV_070_ID,
		new GroundHfAntennaBlock(BlockBehaviour.Properties.of().strength(1.5F, 4.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, A_IV_070_ID)), AntennaKind.HF_IV_070));
	public static final GroundHfAntennaBlock A_LV_070_BLOCK = Registry.register(BuiltInRegistries.BLOCK, A_LV_070_ID,
		new GroundHfAntennaBlock(BlockBehaviour.Properties.of().strength(1.5F, 4.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, A_LV_070_ID)), AntennaKind.HF_LV_070));
	public static final GroundHfAntennaBlock A_EF_100_BLOCK = Registry.register(BuiltInRegistries.BLOCK, A_EF_100_ID,
		new GroundHfAntennaBlock(BlockBehaviour.Properties.of().strength(1.5F, 4.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, A_EF_100_ID)), AntennaKind.HF_EF_100));
	public static final BlockEntityType<GroundHfAntennaBlockEntity> GROUND_HF_ANTENNA_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE,
		Identifier.fromNamespaceAndPath(MOD_ID, "ground_hf_antenna"),
		new BlockEntityType<>(GroundHfAntennaBlockEntity::new, Set.of(A_GP_070_BLOCK, A_LV_070_BLOCK, A_EF_100_BLOCK, A_IV_070_BLOCK))
	);
	public static AntennaKind groundHfKind(net.minecraft.world.level.block.Block block) {
		if (block == A_GP_070_BLOCK) return AntennaKind.HF_GP_070;
		if (block == A_LV_070_BLOCK) return AntennaKind.HF_LV_070;
		if (block == A_EF_100_BLOCK) return AntennaKind.HF_EF_100;
		if (block == A_IV_070_BLOCK) return AntennaKind.HF_IV_070;
		return AntennaKind.HF_LV_070;
	}
	public static GroundHfAntennaBlock groundBlockFor(AntennaKind kind) {
		return switch (kind) {
			case HF_GP_070 -> A_GP_070_BLOCK;
			case HF_LV_070 -> A_LV_070_BLOCK;
			case HF_EF_100 -> A_EF_100_BLOCK;
			case HF_IV_070 -> A_IV_070_BLOCK;
			default -> null;
		};
	}
	public static final java.util.Map<net.minecraft.world.level.block.Block, dev.groundwave.mount.MountKind> MOUNT_KINDS = new java.util.IdentityHashMap<>();
	public static final java.util.List<Item> MOUNT_ITEMS = new java.util.ArrayList<>();
	public static final java.util.Map<net.minecraft.world.level.block.Block, Item> MOUNT_ITEM_MAP = new java.util.IdentityHashMap<>();
	private static AntennaMountBlock registerMount(String id, dev.groundwave.mount.MountKind kind) {
		Identifier identifier = Identifier.fromNamespaceAndPath(MOD_ID, id);
		AntennaMountBlock block = Registry.register(BuiltInRegistries.BLOCK, identifier,
			new AntennaMountBlock(BlockBehaviour.Properties.of().strength(1.5F, 4.0F).noOcclusion()
				.setId(ResourceKey.create(Registries.BLOCK, identifier))));
		MOUNT_KINDS.put(block, kind);
		Item mountItem = Registry.register(BuiltInRegistries.ITEM, identifier,
			new BlockItem(block, new Item.Properties().setId(ResourceKey.create(Registries.ITEM, identifier)).stacksTo(16).useBlockDescriptionPrefix()));
		MOUNT_ITEMS.add(mountItem);
		MOUNT_ITEM_MAP.put(block, mountItem);
		return block;
	}
	public static final AntennaMountBlock TRIPOD_127 = registerMount("tripod_127", dev.groundwave.mount.MountKind.TRIPOD_127);
	public static final AntennaMountBlock TRIPOD_196 = registerMount("tripod_196", dev.groundwave.mount.MountKind.TRIPOD_196);
	public static final AntennaMountBlock ANTENNA_MOUNT_1M = registerMount("antenna_mount_1m", dev.groundwave.mount.MountKind.MOUNT_1M);
	public static final AntennaMountBlock ANTENNA_MOUNT_2M = registerMount("antenna_mount_2m", dev.groundwave.mount.MountKind.MOUNT_2M);
	public static final AntennaMountBlock REMOTE_MOUNT_1M = registerMount("remote_mount_1m", dev.groundwave.mount.MountKind.REMOTE_1M);
	public static final AntennaMountBlock REMOTE_MOUNT_2M = registerMount("remote_mount_2m", dev.groundwave.mount.MountKind.REMOTE_2M);
	public static final AntennaMountBlock SMALL_ANTENNA_BASE = registerMount("small_antenna_base", dev.groundwave.mount.MountKind.SMALL_BASE);
	static dev.groundwave.mount.MountKind mountKind(net.minecraft.world.level.block.Block block) {
		return MOUNT_KINDS.getOrDefault(block, dev.groundwave.mount.MountKind.SMALL_BASE);
	}
	public static Item mountItem(net.minecraft.world.level.block.Block block) {
		return MOUNT_ITEM_MAP.get(block);
	}
	public static final BlockEntityType<AntennaMountBlockEntity> MOUNT_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE,
		Identifier.fromNamespaceAndPath(MOD_ID, "antenna_mount"),
		new BlockEntityType<>(AntennaMountBlockEntity::new, Set.of(TRIPOD_127, TRIPOD_196, ANTENNA_MOUNT_1M, ANTENNA_MOUNT_2M,
			REMOTE_MOUNT_1M, REMOTE_MOUNT_2M, SMALL_ANTENNA_BASE))
	);
	public static final Identifier MPC100_ID = Identifier.fromNamespaceAndPath(MOD_ID, "mpc_100");
	public static final Mpc100Block MPC100 = Registry.register(BuiltInRegistries.BLOCK, MPC100_ID,
		new Mpc100Block(BlockBehaviour.Properties.of().strength(1.5F, 4.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, MPC100_ID))));
	public static final BlockEntityType<Mpc100BlockEntity> MPC100_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE, Identifier.fromNamespaceAndPath(MOD_ID, "mpc_100"),
		new BlockEntityType<>(Mpc100BlockEntity::new, Set.of(MPC100)));
	public static final Item MPC100_ITEM = Registry.register(BuiltInRegistries.ITEM, MPC100_ID,
		new BlockItem(MPC100, new Item.Properties().setId(ResourceKey.create(Registries.ITEM, MPC100_ID)).stacksTo(16).useBlockDescriptionPrefix()));
	public static final Identifier MPC100M_ID = Identifier.fromNamespaceAndPath(MOD_ID, "mpc_100m");
	public static final Item MPC100M_ITEM = Registry.register(BuiltInRegistries.ITEM, MPC100M_ID,
		new Mpc100mItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, MPC100M_ID)).stacksTo(1)));
	public static final Identifier L2A_BATTERY_ID = Identifier.fromNamespaceAndPath(MOD_ID, "l2a_battery");
	public static final Item L2A_BATTERY_ITEM = Registry.register(
		BuiltInRegistries.ITEM,
		L2A_BATTERY_ID,
		new BatteryItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, L2A_BATTERY_ID)).stacksTo(1))
	);
	public static final Identifier BATTERY_CHARGER_ID = Identifier.fromNamespaceAndPath(MOD_ID, "battery_charger");
	public static final BatteryChargerBlock BATTERY_CHARGER = Registry.register(
		BuiltInRegistries.BLOCK,
		BATTERY_CHARGER_ID,
		new BatteryChargerBlock(BlockBehaviour.Properties.of().strength(1.5F, 4.0F).noOcclusion().setId(ResourceKey.create(Registries.BLOCK, BATTERY_CHARGER_ID)))
	);
	public static final BlockEntityType<BatteryChargerBlockEntity> BATTERY_CHARGER_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE,
		BATTERY_CHARGER_ID,
		new BlockEntityType<>(BatteryChargerBlockEntity::new, Set.of(BATTERY_CHARGER))
	);
	public static final Item BATTERY_CHARGER_ITEM = Registry.register(
		BuiltInRegistries.ITEM,
		BATTERY_CHARGER_ID,
		new BlockItem(BATTERY_CHARGER, new Item.Properties().setId(ResourceKey.create(Registries.ITEM, BATTERY_CHARGER_ID)).stacksTo(64).useBlockDescriptionPrefix())
	);
	public static final Identifier AUDIO_CONSOLE_ID = Identifier.fromNamespaceAndPath(MOD_ID, "audio_console");
	public static final AudioConsoleBlock AUDIO_CONSOLE = Registry.register(
		BuiltInRegistries.BLOCK,
		AUDIO_CONSOLE_ID,
		new AudioConsoleBlock(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).noOcclusion().setId(ResourceKey.create(Registries.BLOCK, AUDIO_CONSOLE_ID)))
	);
	public static final BlockEntityType<AudioConsoleBlockEntity> AUDIO_CONSOLE_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE,
		AUDIO_CONSOLE_ID,
		new BlockEntityType<>(AudioConsoleBlockEntity::new, Set.of(AUDIO_CONSOLE))
	);
	public static final Item AUDIO_CONSOLE_ITEM = Registry.register(
		BuiltInRegistries.ITEM,
		AUDIO_CONSOLE_ID,
		new BlockItem(
			AUDIO_CONSOLE,
			new Item.Properties().setId(ResourceKey.create(Registries.ITEM, AUDIO_CONSOLE_ID)).stacksTo(64).useBlockDescriptionPrefix()
		)
	);
	public static final Item AUDIO_CABLE_2M = registerAudioCable(2);
	public static final Item AUDIO_CABLE_5M = registerAudioCable(5);
	public static final Item AUDIO_CABLE_10M = registerAudioCable(10);
	public static final Item AUDIO_CABLE_20M = registerAudioCable(20);
	public static final Item AUDIO_CABLE_50M = registerAudioCable(50);
	public static final Item CONTROL_CABLE_2M = registerControlCable(2);
	public static final Item CONTROL_CABLE_5M = registerControlCable(5);
	public static final Item CONTROL_CABLE_10M = registerControlCable(10);
	public static final Item CONTROL_CABLE_20M = registerControlCable(20);
	public static final Item CONTROL_CABLE_50M = registerControlCable(50);
	public static final Identifier CHUNK_ANCHOR_ID = Identifier.fromNamespaceAndPath(MOD_ID, "chunk_anchor");
	public static final ChunkAnchorBlock CHUNK_ANCHOR = Registry.register(
		BuiltInRegistries.BLOCK,
		CHUNK_ANCHOR_ID,
		new ChunkAnchorBlock(BlockBehaviour.Properties.of().strength(3.0F, 6.0F).noOcclusion().setId(ResourceKey.create(Registries.BLOCK, CHUNK_ANCHOR_ID)))
	);
	public static final BlockEntityType<ChunkAnchorBlockEntity> CHUNK_ANCHOR_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE,
		CHUNK_ANCHOR_ID,
		new BlockEntityType<>(ChunkAnchorBlockEntity::new, Set.of(CHUNK_ANCHOR))
	);
	public static final Item CHUNK_ANCHOR_ITEM = Registry.register(
		BuiltInRegistries.ITEM,
		CHUNK_ANCHOR_ID,
		new BlockItem(
			CHUNK_ANCHOR,
			new Item.Properties().setId(ResourceKey.create(Registries.ITEM, CHUNK_ANCHOR_ID)).stacksTo(64).useBlockDescriptionPrefix()
		)
	);
	public static final Identifier REPEATER_CONTROLLER_ID = Identifier.fromNamespaceAndPath(MOD_ID, "rc_100");
	public static final RepeaterControllerBlock REPEATER_CONTROLLER = Registry.register(
		BuiltInRegistries.BLOCK,
		REPEATER_CONTROLLER_ID,
		new RepeaterControllerBlock(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, REPEATER_CONTROLLER_ID)))
	);
	public static final BlockEntityType<RepeaterControllerBlockEntity> REPEATER_CONTROLLER_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE,
		REPEATER_CONTROLLER_ID,
		new BlockEntityType<>(RepeaterControllerBlockEntity::new, Set.of(REPEATER_CONTROLLER))
	);
	public static final Item REPEATER_CONTROLLER_ITEM = Registry.register(
		BuiltInRegistries.ITEM,
		REPEATER_CONTROLLER_ID,
		new BlockItem(REPEATER_CONTROLLER, new Item.Properties()
			.setId(ResourceKey.create(Registries.ITEM, REPEATER_CONTROLLER_ID)).stacksTo(64).useBlockDescriptionPrefix())
	);
	public static final Identifier BATTERY_STORAGE_ID = Identifier.fromNamespaceAndPath(MOD_ID, "b_lifepo48l");
	public static final BatteryStorageBlock BATTERY_STORAGE = Registry.register(
		BuiltInRegistries.BLOCK,
		BATTERY_STORAGE_ID,
		new BatteryStorageBlock(BlockBehaviour.Properties.of().strength(3.0F, 6.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, BATTERY_STORAGE_ID)))
	);
	public static final BlockEntityType<BatteryStorageBlockEntity> BATTERY_STORAGE_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE,
		BATTERY_STORAGE_ID,
		new BlockEntityType<>(BatteryStorageBlockEntity::new, Set.of(BATTERY_STORAGE))
	);
	public static final Item BATTERY_STORAGE_ITEM = Registry.register(
		BuiltInRegistries.ITEM,
		BATTERY_STORAGE_ID,
		new BlockItem(BATTERY_STORAGE, new Item.Properties()
			.setId(ResourceKey.create(Registries.ITEM, BATTERY_STORAGE_ID)).stacksTo(64).useBlockDescriptionPrefix())
	);
	public static final Identifier DUPLEXER_ID = Identifier.fromNamespaceAndPath(MOD_ID, "dl_1");
	public static final DuplexerBlock DUPLEXER = Registry.register(
		BuiltInRegistries.BLOCK,
		DUPLEXER_ID,
		new DuplexerBlock(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, DUPLEXER_ID)))
	);
	public static final Item DUPLEXER_ITEM = Registry.register(
		BuiltInRegistries.ITEM,
		DUPLEXER_ID,
		new BlockItem(DUPLEXER, new Item.Properties()
			.setId(ResourceKey.create(Registries.ITEM, DUPLEXER_ID)).stacksTo(64).useBlockDescriptionPrefix())
	);
	public static final BlockEntityType<DuplexerBlockEntity> DUPLEXER_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE,
		Identifier.fromNamespaceAndPath(MOD_ID, "dl_1"),
		new BlockEntityType<>(DuplexerBlockEntity::new, Set.of(DUPLEXER))
	);
	public static final Identifier AT_100_ID = Identifier.fromNamespaceAndPath(MOD_ID, "at_100");
	public static final At100Block AT_100 = Registry.register(
		BuiltInRegistries.BLOCK,
		AT_100_ID,
		new At100Block(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, AT_100_ID)))
	);
	public static final Item AT_100_ITEM = Registry.register(
		BuiltInRegistries.ITEM,
		AT_100_ID,
		new DescribedBlockItem(AT_100, new Item.Properties()
			.setId(ResourceKey.create(Registries.ITEM, AT_100_ID)).stacksTo(64).useBlockDescriptionPrefix(),
			java.util.List.of("外置自动天线调谐器：电台 ANT 同轴 → 本机，本机 ANT OUT 同轴 → 实际天线",
				"空手右键打开面板：接好两端后点 TUNE（2 秒），匹配后按当前频率窗口与调谐负载记忆生效",
				"天线方向/负载明显变化后需重新 TUNE；面板可直接断开天线馈线或旋转 90°，潜行空手右键也可旋转"))
	);
	public static final BlockEntityType<At100BlockEntity> AT_100_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE,
		Identifier.fromNamespaceAndPath(MOD_ID, "at_100"),
		new BlockEntityType<>(At100BlockEntity::new, Set.of(AT_100))
	);
	public static final Identifier CW_BEACON_ID = Identifier.fromNamespaceAndPath(MOD_ID, "cw_beacon");
	public static final CwBeaconBlock CW_BEACON = Registry.register(
		BuiltInRegistries.BLOCK, CW_BEACON_ID,
		new CwBeaconBlock(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, CW_BEACON_ID)))
	);
	public static final Item CW_BEACON_ITEM = Registry.register(
		BuiltInRegistries.ITEM, CW_BEACON_ID,
		new DescribedBlockItem(CW_BEACON, new Item.Properties()
			.setId(ResourceKey.create(Registries.ITEM, CW_BEACON_ID)).stacksTo(16).useBlockDescriptionPrefix(),
			java.util.List.of("BC-7030 CW 信标激励器：本身不直接发射，必须供电并连接收发信机与天线",
				"用 PB-1 电源线给信标供电；必须用控制线右键信标再右键电台（物理走线，无隔空绑定）",
				"电台需处于 CW 模式并接好天线；信标按电台频率、功率与天线方向图发报，频率默认从 7.030 MHz 起步",
				"放置时正面朝玩家；潜行空手右键或面板按钮可旋转 90°"))
	);
	public static final BlockEntityType<CwBeaconBlockEntity> CW_BEACON_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE,
		Identifier.fromNamespaceAndPath(MOD_ID, "cw_beacon"),
		new BlockEntityType<>(CwBeaconBlockEntity::new, Set.of(CW_BEACON))
	);
	public static final Identifier NETWORK_SERVER_ID = Identifier.fromNamespaceAndPath(MOD_ID, "network_server");
	public static final NetworkServerBlock NETWORK_SERVER = Registry.register(
		BuiltInRegistries.BLOCK, NETWORK_SERVER_ID,
		new NetworkServerBlock(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, NETWORK_SERVER_ID)))
	);
	public static final BlockEntityType<NetworkServerBlockEntity> NETWORK_SERVER_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE, NETWORK_SERVER_ID,
		new BlockEntityType<>(NetworkServerBlockEntity::new, Set.of(NETWORK_SERVER))
	);
	public static final Item NETWORK_SERVER_ITEM = Registry.register(
		BuiltInRegistries.ITEM, NETWORK_SERVER_ID,
		new DescribedBlockItem(NETWORK_SERVER, new Item.Properties()
			.setId(ResourceKey.create(Registries.ITEM, NETWORK_SERVER_ID)).stacksTo(16).useBlockDescriptionPrefix(),
			java.util.List.of("NS-2832 网络服务器：装入 RTL2832U-R820T SDR模块 后可开启 WebSDR 服务",
				"供电：用 PB-1 电源线连接电源适配器与本机；天线：同轴右键本机 ANT 口，再右键天线（或 DL-1）",
				"空手右键打开面板，点击「开始总服务器」后手动用浏览器打开入口地址（游戏不会自动开网页）"))
	);
	public static final Identifier RTL2832U_SDR_ID = Identifier.fromNamespaceAndPath(MOD_ID, "rtl2832u_sdr");
	public static final Item RTL2832U_SDR_ITEM = Registry.register(
		BuiltInRegistries.ITEM, RTL2832U_SDR_ID,
		new SdrModuleItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, RTL2832U_SDR_ID)).stacksTo(16))
	);
	public static final Identifier TOWER_SECTION_ID = Identifier.fromNamespaceAndPath(MOD_ID, "tower_section");
	public static final TowerSectionBlock TOWER_SECTION = Registry.register(
		BuiltInRegistries.BLOCK, TOWER_SECTION_ID,
		new TowerSectionBlock(BlockBehaviour.Properties.of().strength(3.0F, 8.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, TOWER_SECTION_ID)))
	);
	public static final Identifier TOWER_ANCHOR_ID = Identifier.fromNamespaceAndPath(MOD_ID, "tower_anchor");
	public static final TowerAnchorBlock TOWER_ANCHOR = Registry.register(
		BuiltInRegistries.BLOCK, TOWER_ANCHOR_ID,
		new TowerAnchorBlock(BlockBehaviour.Properties.of().strength(4.0F, 10.0F).noOcclusion()
			.setId(ResourceKey.create(Registries.BLOCK, TOWER_ANCHOR_ID)))
	);
	public static final Identifier TOWER_2M_ID = Identifier.fromNamespaceAndPath(MOD_ID, "tower_section_2m");
	public static final Item TOWER_2M_ITEM = Registry.register(BuiltInRegistries.ITEM, TOWER_2M_ID,
		new TowerItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, TOWER_2M_ID)).stacksTo(16), 2));
	public static final Identifier TOWER_5M_ID = Identifier.fromNamespaceAndPath(MOD_ID, "tower_section_5m");
	public static final Item TOWER_5M_ITEM = Registry.register(BuiltInRegistries.ITEM, TOWER_5M_ID,
		new TowerItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, TOWER_5M_ID)).stacksTo(16), 5));
	public static final Item TOWER_ANCHOR_ITEM = Registry.register(
		BuiltInRegistries.ITEM, TOWER_ANCHOR_ID,
		new DescribedBlockItem(TOWER_ANCHOR, new Item.Properties()
			.setId(ResourceKey.create(Registries.ITEM, TOWER_ANCHOR_ID)).stacksTo(16).useBlockDescriptionPrefix(),
			java.util.List.of("塔基地脚：放地面，顶面叠 2 m/5 m 格构塔节，把 HF 天线架高到 6–12 m",
				"不耗电、不是必需；塔节也可直接放在普通方块顶面。地锚用于标明塔基/接地位置"))
	);

	@Override
	public void onInitialize() {
		registerCreativeTab();
		SkyfieldPackets.init();
		ServerTickEvents.END_SERVER_TICK.register(PowerAdapterBlockEntity::distributeAll);
		ServerTickEvents.END_SERVER_TICK.register(WebSdrService::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> WebSdrHttpServer.stop());
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			HandheldStationService.tickStations(server);
			AudioStreamService.tickHandhelds(server);
			Mpc100mService.tick(server);
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (player.isShiftKeyDown() && player.getItemInHand(hand).getItem() instanceof CableToolItem tool) {
				return tool.tryCut(player, level);
			}
			return InteractionResult.PASS;
		});
		ServerPlayNetworking.registerGlobalReceiver(
			SkyfieldPackets.PanelAction.TYPE,
			(action, context) -> PanelService.handleAction(context.player(), action)
		);
		ServerPlayNetworking.registerGlobalReceiver(
			SkyfieldPackets.MicFrame.TYPE,
			(frame, context) -> AudioStreamService.receiveMic(context.player(), frame)
		);
		ServerPlayNetworking.registerGlobalReceiver(
			SkyfieldPackets.CableEditRequest.TYPE,
			(packet, context) -> CableLabelService.openEditor(context.player())
		);
		ServerPlayNetworking.registerGlobalReceiver(
			SkyfieldPackets.SetCableLabel.TYPE,
			(packet, context) -> CableLabelService.setLabel(context.player(), packet)
		);
		ServerPlayNetworking.registerGlobalReceiver(
			SkyfieldPackets.CableShowRequest.TYPE,
			(packet, context) -> CableLabelService.showLabel(context.player())
		);
		EnergyStorage.SIDED.registerForBlockEntity(
			(blockEntity, direction) -> direction != null && direction == blockEntity.getBlockState().getValue(PowerAdapterBlock.FACING)
				? blockEntity.energyStorage
				: null,
			POWER_ADAPTER_ENTITY
		);
		EnergyStorage.SIDED.registerForBlockEntity(
			(blockEntity, direction) -> direction != null && direction == blockEntity.getBlockState().getValue(PowerAdapterBlock.FACING)
				? blockEntity.energyStorage
				: null,
			ADVANCED_POWER_ADAPTER_ENTITY
		);
		EnergyStorage.SIDED.registerForBlockEntity((blockEntity, direction) -> blockEntity.energyStorage, CHUNK_ANCHOR_ENTITY);
		EnergyStorage.SIDED.registerForBlockEntity((blockEntity, direction) -> blockEntity.energyStorage, AUDIO_CONSOLE_ENTITY);
		EnergyStorage.SIDED.registerForBlockEntity((blockEntity, direction) -> blockEntity.energyStorage, REPEATER_CONTROLLER_ENTITY);
		EnergyStorage.SIDED.registerForBlockEntity((blockEntity, direction) -> blockEntity.energyStorage, CW_BEACON_ENTITY);
		EnergyStorage.SIDED.registerForBlockEntity((blockEntity, direction) -> blockEntity.energyStorage, BATTERY_STORAGE_ENTITY);
		EnergyStorage.SIDED.registerForBlockEntity((blockEntity, direction) -> blockEntity.energyStorage, MOUNT_ENTITY);
		EnergyStorage.SIDED.registerForBlockEntity((blockEntity, direction) -> blockEntity.energyStorage, NETWORK_SERVER_ENTITY);
		LOGGER.info("Skyfield Radio loaded: transceiver + power adapter, hidden wire links, Team Reborn Energy on adapter, panel packets registered");
	}

	private static void registerCreativeTab() {
		Registry.register(
			BuiltInRegistries.CREATIVE_MODE_TAB,
			ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.fromNamespaceAndPath(MOD_ID, "skyfield")),
			FabricCreativeModeTab.builder()
				.title(Component.translatable("itemGroup.skyfield"))
				.icon(() -> new ItemStack(TRANSCEIVER_ITEM))
				.displayItems((parameters, output) -> {
					output.accept(TRANSCEIVER_ITEM);
					output.accept(F3_151_ITEM);
					output.accept(F4_150_ITEM);
					output.accept(F4_112_ITEM);
					output.accept(F3_151_E_ITEM);
					output.accept(F145MO_ITEM);
					output.accept(L2A_BATTERY_ITEM);
					output.accept(BATTERY_CHARGER_ITEM);
					output.accept(RUBBER_DUCK_ANTENNA_ITEM);
					output.accept(POWER_ADAPTER_ITEM);
					output.accept(ADVANCED_POWER_ADAPTER_ITEM);
					output.accept(POWER_HUB_ITEM);
					output.accept(ANTENNA_ITEM);
					output.accept(AGP_144_ITEM);
					output.accept(AGP_185_ITEM);
					output.accept(A_Y_U4V7_15_ITEM);
					output.accept(A_Y_U5V3_15_ITEM);
					output.accept(A_Y_U7V4_15_ITEM);
					output.accept(A_DP_070_ITEM);
					output.accept(A_IV_070_ITEM);
					output.accept(A_FD_3B_ITEM);
					output.accept(A_EF_100_ITEM);
					output.accept(A_LV_070_ITEM);
					output.accept(A_GP_070_ITEM);
					for (Item mountItem : MOUNT_ITEMS) output.accept(mountItem);
					output.accept(MPC100_ITEM);
					output.accept(MPC100M_ITEM);
					output.accept(AUDIO_CONSOLE_ITEM);
					output.accept(POWER_WIRE_2M);
					output.accept(POWER_WIRE_5M);
					output.accept(POWER_WIRE_10M);
					output.accept(POWER_WIRE_20M);
					output.accept(POWER_WIRE_50M);
					output.accept(CABLE_TOOL_ITEM);
					output.accept(COAX_2M);
					output.accept(COAX_5M);
					output.accept(COAX_10M);
					output.accept(COAX_20M);
					output.accept(COAX_50M);
					output.accept(AUDIO_CABLE_2M);
					output.accept(AUDIO_CABLE_5M);
					output.accept(AUDIO_CABLE_10M);
					output.accept(AUDIO_CABLE_20M);
					output.accept(AUDIO_CABLE_50M);
					output.accept(CONTROL_CABLE_2M);
					output.accept(CONTROL_CABLE_5M);
					output.accept(CONTROL_CABLE_10M);
					output.accept(CONTROL_CABLE_20M);
					output.accept(CONTROL_CABLE_50M);
					output.accept(CHUNK_ANCHOR_ITEM);
					output.accept(REPEATER_CONTROLLER_ITEM);
					output.accept(BATTERY_STORAGE_ITEM);
					output.accept(DUPLEXER_ITEM);
					output.accept(AT_100_ITEM);
					output.accept(NETWORK_SERVER_ITEM);
					output.accept(RTL2832U_SDR_ITEM);
					output.accept(CW_BEACON_ITEM);
					output.accept(TOWER_ANCHOR_ITEM);
					output.accept(TOWER_2M_ITEM);
					output.accept(TOWER_5M_ITEM);
				})
				.build()
		);
	}

	private static Item registerPowerWire(int meters) {
		Identifier id = Identifier.fromNamespaceAndPath(MOD_ID, "power_wire_" + meters + "m");
		return Registry.register(
			BuiltInRegistries.ITEM,
			id,
			new PowerWireItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)).stacksTo(16), meters)
		);
	}

	public static Item powerWire(int meters) {
		return switch (meters) {
			case 5 -> POWER_WIRE_5M;
			case 10 -> POWER_WIRE_10M;
			case 20 -> POWER_WIRE_20M;
			case 50 -> POWER_WIRE_50M;
			default -> POWER_WIRE_2M;
		};
	}

	private static Item registerCoaxWire(int meters) {
		Identifier id = Identifier.fromNamespaceAndPath(MOD_ID, "coax_" + meters + "m");
		return Registry.register(
			BuiltInRegistries.ITEM,
			id,
			new CoaxWireItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)).stacksTo(16), meters)
		);
	}

	public static Item coaxWire(int meters) {
		return switch (meters) {
			case 5 -> COAX_5M;
			case 10 -> COAX_10M;
			case 20 -> COAX_20M;
			case 50 -> COAX_50M;
			default -> COAX_2M;
		};
	}

	private static Item registerAudioCable(int meters) {
		Identifier id = Identifier.fromNamespaceAndPath(MOD_ID, "audio_cable_" + meters + "m");
		return Registry.register(
			BuiltInRegistries.ITEM,
			id,
			new AudioCableItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)).stacksTo(16), meters)
		);
	}

	private static Item registerControlCable(int meters) {
		Identifier id = Identifier.fromNamespaceAndPath(MOD_ID, "control_cable_" + meters + "m");
		return Registry.register(
			BuiltInRegistries.ITEM,
			id,
			new ControlCableItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)).stacksTo(16), meters)
		);
	}

	public static Item audioCable(int meters) {
			return switch (meters) {
			case 5 -> AUDIO_CABLE_5M;
			case 10 -> AUDIO_CABLE_10M;
			case 20 -> AUDIO_CABLE_20M;
			case 50 -> AUDIO_CABLE_50M;
			default -> AUDIO_CABLE_2M;
		};
	}

	public static Item controlCable(int meters) {
		return switch (meters) {
			case 5 -> CONTROL_CABLE_5M;
			case 10 -> CONTROL_CABLE_10M;
			case 20 -> CONTROL_CABLE_20M;
			case 50 -> CONTROL_CABLE_50M;
			default -> CONTROL_CABLE_2M;
		};
	}
}
