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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/**
 * Power wire reel: the first right-click on a PowerAdapter selects it, the
 * second right-click on a Transceiver creates an invisible link. A wire is
 * only drawn while the player is holding the Line Tracer item.
 */
public final class PowerWireItem extends Item {
	private static final Map<UUID, Pending> SELECTED_ADAPTER = new HashMap<>();
	private final int meters;

	public PowerWireItem(Properties properties, int meters) {
		super(properties);
		this.meters = meters;
	}

	public int meters() {
		return this.meters;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (!level.isClientSide() && player instanceof ServerPlayer sp && SELECTED_ADAPTER.remove(sp.getUUID()) != null) {
			sp.sendOverlayMessage(Component.literal("已取消电源线选择"));
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		if (context.getPlayer() == null) {
			return InteractionResult.PASS;
		}
		return useOnBlock(context.getPlayer(), context.getLevel(), context.getClickedPos(), context.getItemInHand());
	}

	static InteractionResult useOnBlock(Player player, Level level, BlockPos clicked, ItemStack wireStack) {
		if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer) || !(level instanceof ServerLevel serverLevel)) {
			return InteractionResult.SUCCESS;
		}
		if (!(wireStack.getItem() instanceof PowerWireItem wire)) {
			return InteractionResult.PASS;
		}
		Pending pending = SELECTED_ADAPTER.get(serverPlayer.getUUID());
		if (serverLevel.getBlockEntity(clicked) instanceof PowerAdapterBlockEntity targetNode && pending != null
			&& !targetNode.isHub()) {
			// a second adapter click means selecting that adapter instead
		} else if (serverLevel.getBlockEntity(clicked) instanceof PowerAdapterBlockEntity targetNode && pending != null) {
			if (serverLevel.getBlockEntity(pending.adapter()) instanceof PowerAdapterBlockEntity source && !source.isHub()) {
				return connect(serverPlayer, wireStack, source, clicked, pending.meters());
			}
		}
		if (serverLevel.getBlockEntity(clicked) instanceof PowerAdapterBlockEntity node) {
			SELECTED_ADAPTER.put(serverPlayer.getUUID(), new Pending(clicked.immutable(), wire.meters()));
		String kind = node.isHub() ? "电源集线器" : node.isAdvanced() ? "PB-1 电源适配器 Pro" : "PB-1 电源适配器";
			serverPlayer.sendOverlayMessage(Component.literal("已选择" + kind + "（" + wire.meters() + " 米线）；右键收发信机、信标或充电设备连接（右键空气取消）"));
			return InteractionResult.SUCCESS;
		}
		if (pending == null) {
			serverPlayer.sendOverlayMessage(Component.literal("先用电源线右键 PB-1 电源适配器或集线器选择供电端"));
			return InteractionResult.SUCCESS;
		}
		if (wire.meters() != pending.meters()) {
			serverPlayer.sendOverlayMessage(Component.literal("请继续使用刚才那一卷 " + pending.meters() + " 米电源线"));
			return InteractionResult.SUCCESS;
		}
		BlockPos selected = pending.adapter();
		if (!(serverLevel.getBlockEntity(selected) instanceof PowerAdapterBlockEntity adapter)) {
			SELECTED_ADAPTER.remove(serverPlayer.getUUID());
			serverPlayer.sendOverlayMessage(Component.literal("所选 PB-1 电源适配器已不存在"));
			return InteractionResult.SUCCESS;
		}
		if (!(serverLevel.getBlockEntity(clicked) instanceof TransceiverBlockEntity)
			&& !(serverLevel.getBlockEntity(clicked) instanceof BatteryChargerBlockEntity)
			&& !(serverLevel.getBlockEntity(clicked) instanceof RepeaterControllerBlockEntity)
			&& PowerAdapterBlockEntity.externalEnergy(serverLevel, clicked) == null) {
			serverPlayer.sendOverlayMessage(Component.literal("电源线的第二端必须是 Skyfield™ 收发信机或可输入能量的设备"));
			return InteractionResult.SUCCESS;
		}
		return connect(serverPlayer, wireStack, adapter, clicked, pending.meters());
	}

	private static InteractionResult connect(ServerPlayer serverPlayer, ItemStack wireStack, PowerAdapterBlockEntity source,
			BlockPos target, int meters) {
		BlockPos selected = source.getBlockPos();
		double distance = Math.sqrt(selected.distSqr(target));
		if (distance > meters + 1.0E-6) {
			serverPlayer.sendOverlayMessage(Component.literal(String.format(java.util.Locale.ROOT,
				"线太短：需要 %.1f 米，这是 %d 米线", distance, meters)));
			return InteractionResult.SUCCESS;
		}
		if (source.addLink(target, meters)) {
			SELECTED_ADAPTER.remove(serverPlayer.getUUID());
			wireStack.shrink(1);
			serverPlayer.sendOverlayMessage(Component.literal("已连接 " + meters + " 米电源线（默认隐藏，手持线缆工具可见）"));
		} else {
			serverPlayer.sendOverlayMessage(Component.literal("该链接已存在或供电端链接已满"));
		}
		return InteractionResult.SUCCESS;
	}

	private record Pending(BlockPos adapter, int meters) {
	}
}
