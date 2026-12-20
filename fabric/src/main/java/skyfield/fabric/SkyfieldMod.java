package skyfield.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import team.reborn.energy.api.EnergyStorage;

import java.util.Set;

public final class SkyfieldMod implements ModInitializer {
	public static final String MOD_ID = "skyfield";
	public static final Logger LOGGER = LoggerFactory.getLogger("skyfield");
	public static final Identifier TRANSCEIVER_ID = Identifier.fromNamespaceAndPath(MOD_ID, "transceiver");
	public static final TransceiverBlock TRANSCEIVER = Registry.register(
		BuiltInRegistries.BLOCK,
		TRANSCEIVER_ID,
		new TransceiverBlock(BlockBehaviour.Properties.of().strength(2.0F, 6.0F).noOcclusion().setId(ResourceKey.create(Registries.BLOCK, TRANSCEIVER_ID)))
	);
	public static final BlockEntityType<TransceiverBlockEntity> TRANSCEIVER_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE,
		TRANSCEIVER_ID,
		new BlockEntityType<>(TransceiverBlockEntity::new, Set.of(TRANSCEIVER))
	);
	public static final Item TRANSCEIVER_ITEM = Registry.register(
		BuiltInRegistries.ITEM,
		TRANSCEIVER_ID,
		new BlockItem(
			TRANSCEIVER,
			new Item.Properties().setId(ResourceKey.create(Registries.ITEM, TRANSCEIVER_ID)).stacksTo(64).useBlockDescriptionPrefix()
		)
	);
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
	public static final Identifier POWER_WIRE_ID = Identifier.fromNamespaceAndPath(MOD_ID, "power_wire");
	public static final Item POWER_WIRE_ITEM = Registry.register(
		BuiltInRegistries.ITEM,
		POWER_WIRE_ID,
		new PowerWireItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, POWER_WIRE_ID)).stacksTo(1))
	);
	public static final Item LINE_TRACER_ITEM = Registry.register(
		BuiltInRegistries.ITEM,
		Identifier.fromNamespaceAndPath(MOD_ID, "line_tracer"),
		new Item(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(MOD_ID, "line_tracer"))).stacksTo(1))
	);

	@Override
	public void onInitialize() {
		SkyfieldPackets.init();
		ServerPlayNetworking.registerGlobalReceiver(
			SkyfieldPackets.PanelAction.TYPE,
			(action, context) -> PanelService.handleAction(context.player(), action)
		);
		EnergyStorage.SIDED.registerForBlockEntity(
			(blockEntity, direction) -> direction != null && direction == blockEntity.getBlockState().getValue(PowerAdapterBlock.FACING)
				? blockEntity.energyStorage
				: null,
			POWER_ADAPTER_ENTITY
		);
		LOGGER.info("Skyfield Radio loaded: transceiver + power adapter, hidden wire links, Team Reborn Energy on adapter, panel packets registered");
	}
}
