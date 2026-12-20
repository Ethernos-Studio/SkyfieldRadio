package skyfield.fabric;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/**
 * Power wire reel: the first right-click on a PowerAdapter selects it, the
 * second right-click on a Transceiver creates an invisible link. A wire is
 * only drawn while the player is holding the Line Tracer item.
 */
public final class PowerWireItem extends Item {
	private static final Map<UUID, BlockPos> SELECTED_ADAPTER = new HashMap<>();

	public PowerWireItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		if (context.getPlayer() == null) {
			return InteractionResult.PASS;
		}
		return useOnBlock(context.getPlayer(), context.getLevel(), context.getClickedPos());
	}

	static InteractionResult useOnBlock(Player player, Level level, BlockPos clicked) {
		if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer) || !(level instanceof ServerLevel serverLevel)) {
			return InteractionResult.SUCCESS;
		}
		if (serverLevel.getBlockEntity(clicked) instanceof PowerAdapterBlockEntity adapter) {
			SELECTED_ADAPTER.put(serverPlayer.getUUID(), clicked.immutable());
			serverPlayer.sendOverlayMessage(Component.literal("已选择电源适配器；右键收发信机完成连接"));
			return InteractionResult.SUCCESS;
		}
		BlockPos selected = SELECTED_ADAPTER.get(serverPlayer.getUUID());
		if (selected == null) {
			serverPlayer.sendOverlayMessage(Component.literal("先右键电源适配器选择供电端"));
			return InteractionResult.SUCCESS;
		}
		if (!(serverLevel.getBlockEntity(selected) instanceof PowerAdapterBlockEntity adapter)) {
			SELECTED_ADAPTER.remove(serverPlayer.getUUID());
			serverPlayer.sendOverlayMessage(Component.literal("所选电源适配器已不存在"));
			return InteractionResult.SUCCESS;
		}
		if (!(serverLevel.getBlockEntity(clicked) instanceof TransceiverBlockEntity)) {
			serverPlayer.sendOverlayMessage(Component.literal("第二端必须是 Skyfield 收发信机"));
			return InteractionResult.SUCCESS;
		}
		if (selected.distSqr(clicked) > 96.0 * 96.0) {
			serverPlayer.sendOverlayMessage(Component.literal("连接距离超过 96 格"));
			return InteractionResult.SUCCESS;
		}
		if (adapter.addLink(clicked)) {
			SELECTED_ADAPTER.remove(serverPlayer.getUUID());
			serverPlayer.sendOverlayMessage(Component.literal("已连接电源线（默认隐藏，手持查线仪可见）"));
		} else {
			serverPlayer.sendOverlayMessage(Component.literal("该链接已存在或适配器链接已满"));
		}
		return InteractionResult.SUCCESS;
	}
}
