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

/** Fixed-length RC-100 PTT/control cable: select RC-100, then the transmitter control port. */
public final class ControlCableItem extends Item {
	private static final Map<UUID, Pending> SELECTED = new HashMap<>();
	private final int meters;

	public ControlCableItem(Properties properties, int meters) {
		super(properties);
		this.meters = meters;
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		if (context.getPlayer() == null) return InteractionResult.PASS;
		return useOnBlock(context.getPlayer(), context.getLevel(), context.getClickedPos(), context.getItemInHand());
	}

	static InteractionResult useOnBlock(Player player, Level level, BlockPos clicked, ItemStack stack) {
		if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer) || !(level instanceof ServerLevel serverLevel)) {
			return InteractionResult.SUCCESS;
		}
		if (!(stack.getItem() instanceof ControlCableItem wire)) return InteractionResult.PASS;
		Pending pending = SELECTED.get(serverPlayer.getUUID());
		if (serverLevel.getBlockEntity(clicked) instanceof RepeaterControllerBlockEntity && pending == null) {
			SELECTED.put(serverPlayer.getUUID(), new Pending(clicked.immutable(), wire.meters));
			serverPlayer.sendOverlayMessage(Component.literal("已选择 RC-100 控制接口（" + wire.meters + " 米控制线）；右键 F3-151E 控制接口完成连接"));
			return InteractionResult.SUCCESS;
		}
		if (!(serverLevel.getBlockEntity(clicked) instanceof TransceiverBlockEntity radio)) {
			if (pending == null) serverPlayer.sendOverlayMessage(Component.literal("先用控制线右键 RC-100 选择控制端"));
			return InteractionResult.SUCCESS;
		}
		if (pending == null) {
			serverPlayer.sendOverlayMessage(Component.literal("先用控制线右键 RC-100 选择控制端"));
			return InteractionResult.SUCCESS;
		}
		if (wire.meters != pending.meters) {
			serverPlayer.sendOverlayMessage(Component.literal("请继续使用刚才那一卷 " + pending.meters + " 米控制线"));
			return InteractionResult.SUCCESS;
		}
		if (!(serverLevel.getBlockEntity(pending.source) instanceof RepeaterControllerBlockEntity)) {
			SELECTED.remove(serverPlayer.getUUID());
			serverPlayer.sendOverlayMessage(Component.literal("所选 RC-100 已不存在"));
			return InteractionResult.SUCCESS;
		}
		double distance = Math.sqrt(pending.source.distSqr(clicked));
		if (distance > pending.meters + 1.0E-6) {
			serverPlayer.sendOverlayMessage(Component.literal(String.format(java.util.Locale.ROOT,
				"控制线太短：需要 %.1f 米，这是 %d 米线", distance, pending.meters)));
			return InteractionResult.SUCCESS;
		}
		if (radio.controlUnitPos != null) {
			serverPlayer.sendOverlayMessage(Component.literal("该电台已经连接了 RC-100 控制线"));
			return InteractionResult.SUCCESS;
		}
		radio.controlUnitPos = pending.source;
		radio.controlCableMeters = pending.meters;
		radio.sync();
		SELECTED.remove(serverPlayer.getUUID());
		stack.shrink(1);
		serverPlayer.sendOverlayMessage(Component.literal("已连接 " + pending.meters + " 米 RC-100 控制线"));
		return InteractionResult.SUCCESS;
	}

	private record Pending(BlockPos source, int meters) {
	}
}
