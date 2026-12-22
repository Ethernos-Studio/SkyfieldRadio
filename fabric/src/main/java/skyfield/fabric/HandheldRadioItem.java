package skyfield.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.fabricmc.fabric.api.item.v1.FabricItem;
import team.reborn.energy.api.base.SimpleEnergyItem;

/** F-145Mo handheld item. Right-click opens the radio; sneak-right-click ejects battery/antenna. */
public final class HandheldRadioItem extends Item implements FabricItem {
	public HandheldRadioItem(Item.Properties properties) {
		super(properties);
	}

	@Override
	public boolean allowComponentsUpdateAnimation(Player player, InteractionHand hand,
			ItemStack oldStack, ItemStack newStack) {
		// Battery energy, frequency and maintenance tags change continuously while
		// a radio is held. Do not run the vanilla equip-bob animation for those
		// component-only updates; the actual model (including antenna condition)
		// still updates from the new stack.
		return oldStack.getItem() != newStack.getItem();
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
			return InteractionResult.SUCCESS;
		}
		if (player.isShiftKeyDown()) {
			if (HandheldStationService.hasBattery(stack)) {
				give(serverPlayer, HandheldStationService.removeBattery(serverPlayer, stack));
			} else {
				ItemStack antenna = HandheldStationService.removeAntenna(stack);
				if (!antenna.isEmpty()) {
					give(serverPlayer, antenna);
				}
			}
			return InteractionResult.SUCCESS;
		}
		ItemStack offhand = player.getOffhandItem();
		if (offhand.getItem() == SkyfieldMod.L2A_BATTERY_ITEM && !HandheldStationService.hasBattery(stack)) {
			HandheldStationService.insertBattery(stack, offhand);
			offhand.shrink(1);
			serverPlayer.sendOverlayMessage(net.minecraft.network.chat.Component.literal("已装入 Skyfield™ B-L2A 电池"));
			return InteractionResult.SUCCESS;
		}
		if (offhand.getItem() instanceof HandheldAntennaItem && !HandheldStationService.hasAntenna(stack)) {
			if (HandheldStationService.installAntenna(stack, offhand)) {
				offhand.shrink(1);
				serverPlayer.sendOverlayMessage(net.minecraft.network.chat.Component.literal("已装上 Skyfield™ A-B-0487 胶棒天线"));
			}
			return InteractionResult.SUCCESS;
		}
		HandheldStationService.sendState(serverPlayer, stack, "open");
		return InteractionResult.SUCCESS;
	}

	private static void give(ServerPlayer player, ItemStack stack) {
		if (stack.isEmpty()) {
			return;
		}
		if (!player.addItem(stack)) {
			BlockPos pos = player.blockPosition();
			BlockPos above = pos.above();
			net.minecraft.world.level.block.Block.popResource(player.level(), above, stack);
		}
	}
}
