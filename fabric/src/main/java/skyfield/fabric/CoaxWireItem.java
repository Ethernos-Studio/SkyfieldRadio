package skyfield.fabric;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/** Fixed-length coaxial feedline: first right-click a transceiver, then an antenna. */
public final class CoaxWireItem extends Item {
	private static final Map<UUID, Pending> SELECTED_TRANSCEIVER = new HashMap<>();
	private final int meters;

	public CoaxWireItem(Properties properties, int meters) {
		super(properties);
		this.meters = meters;
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		if (context.getPlayer() == null) {
			return InteractionResult.PASS;
		}
		return useOnBlock(context.getPlayer(), context.getLevel(), context.getClickedPos(), context.getItemInHand());
	}

	static InteractionResult useOnBlock(Player player, Level level, BlockPos clicked, ItemStack coaxStack) {
		if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer) || !(level instanceof ServerLevel serverLevel)) {
			return InteractionResult.SUCCESS;
		}
		if (!(coaxStack.getItem() instanceof CoaxWireItem wire)) {
			return InteractionResult.PASS;
		}
		if (serverLevel.getBlockEntity(clicked) instanceof TransceiverBlockEntity radio) {
			if (radio.hasAntenna()) {
				serverPlayer.sendOverlayMessage(Component.literal("该收发信机已经连接了同轴馈线"));
			} else {
				SELECTED_TRANSCEIVER.put(serverPlayer.getUUID(), new Pending(clicked.immutable(), wire.meters));
				serverPlayer.sendOverlayMessage(Component.literal("已选择收发信机（" + wire.meters + " 米同轴馈线）；右键天线完成连接"));
			}
			return InteractionResult.SUCCESS;
		}
		if (!(serverLevel.getBlockEntity(clicked) instanceof AntennaBlockEntity)) {
			return InteractionResult.SUCCESS;
		}
		Pending pending = SELECTED_TRANSCEIVER.get(serverPlayer.getUUID());
		if (pending == null) {
			serverPlayer.sendOverlayMessage(Component.literal("先用同轴馈线右键收发信机选择端点"));
			return InteractionResult.SUCCESS;
		}
		if (wire.meters != pending.meters) {
			serverPlayer.sendOverlayMessage(Component.literal("请继续使用刚才那一卷 " + pending.meters + " 米同轴馈线"));
			return InteractionResult.SUCCESS;
		}
		if (!(serverLevel.getBlockEntity(pending.transceiver) instanceof TransceiverBlockEntity radio)) {
			SELECTED_TRANSCEIVER.remove(serverPlayer.getUUID());
			serverPlayer.sendOverlayMessage(Component.literal("所选收发信机已不存在"));
			return InteractionResult.SUCCESS;
		}
		double distance = Math.sqrt(pending.transceiver.distSqr(clicked));
		if (distance > pending.meters + 1.0E-6) {
			serverPlayer.sendOverlayMessage(Component.literal(String.format(java.util.Locale.ROOT,
				"同轴馈线太短：需要 %.1f 米，这是 %d 米线", distance, pending.meters)));
			return InteractionResult.SUCCESS;
		}
		if (radio.connectAntenna(clicked, pending.meters)) {
			SELECTED_TRANSCEIVER.remove(serverPlayer.getUUID());
			coaxStack.shrink(1);
			serverPlayer.sendOverlayMessage(Component.literal("已连接 " + pending.meters + " 米同轴馈线；手持线缆工具可见"));
		}
		return InteractionResult.SUCCESS;
	}

	private record Pending(BlockPos transceiver, int meters) {
	}
}
