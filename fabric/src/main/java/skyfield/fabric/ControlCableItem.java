package skyfield.fabric;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Fixed-length control cable. Connects RC-100 (control port) or BC-7030 beacon
 * (CW key port) to a transceiver. Either end may be clicked first; clicking the
 * same end again or right-clicking air cancels.
 */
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

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (!level.isClientSide() && player instanceof ServerPlayer sp && SELECTED.remove(sp.getUUID()) != null) {
			sp.sendOverlayMessage(Component.literal("已取消控制线选择"));
		}
		return InteractionResult.SUCCESS;
	}

	static InteractionResult useOnBlock(Player player, Level level, BlockPos clicked, ItemStack stack) {
		if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer) || !(level instanceof ServerLevel serverLevel)) {
			return InteractionResult.SUCCESS;
		}
		if (!(stack.getItem() instanceof ControlCableItem wire)) return InteractionResult.PASS;
		BlockEntity clickedEntity = serverLevel.getBlockEntity(clicked);
		Pending pending = SELECTED.get(serverPlayer.getUUID());

		if (pending != null && pending.source.equals(clicked)) {
			SELECTED.remove(serverPlayer.getUUID());
			serverPlayer.sendOverlayMessage(Component.literal("已取消控制线选择"));
			return InteractionResult.SUCCESS;
		}

		if (pending != null) {
			boolean sourceIsUnit = pending.kind != Kind.RADIO;
			boolean clickedIsUnit = clickedEntity instanceof RepeaterControllerBlockEntity || clickedEntity instanceof CwBeaconBlockEntity;
			boolean clickedIsRadio = clickedEntity instanceof TransceiverBlockEntity;
			if ((sourceIsUnit && clickedIsRadio) || (!sourceIsUnit && clickedIsUnit)) {
				return connectPair(serverPlayer, serverLevel, pending, clicked, clickedEntity, stack);
			}
		}

		if (clickedEntity instanceof RepeaterControllerBlockEntity) {
			SELECTED.put(serverPlayer.getUUID(), new Pending(clicked.immutable(), wire.meters, Kind.RC));
			serverPlayer.sendOverlayMessage(Component.literal("已选 RC-100 控制接口（" + wire.meters + " 米线）：右键目标收发信机直接连接，右键空气取消"));
		} else if (clickedEntity instanceof CwBeaconBlockEntity) {
			SELECTED.put(serverPlayer.getUUID(), new Pending(clicked.immutable(), wire.meters, Kind.BEACON));
			serverPlayer.sendOverlayMessage(Component.literal("已选 BC-7030 信标控制接口（" + wire.meters + " 米线）：右键目标收发信机连接，右键空气取消"));
		} else if (clickedEntity instanceof TransceiverBlockEntity) {
			SELECTED.put(serverPlayer.getUUID(), new Pending(clicked.immutable(), wire.meters, Kind.RADIO));
			serverPlayer.sendOverlayMessage(Component.literal("已选收发信机（" + wire.meters + " 米控制线）：右键 RC-100 或 BC-7030 信标控制口连接，右键空气取消"));
		} else if (pending != null) {
			serverPlayer.sendOverlayMessage(Component.literal("请右键对应的收发信机或控制接口完成连接，或右键空气取消选择"));
		}
		return InteractionResult.SUCCESS;
	}

	private enum Kind { RADIO, RC, BEACON }

	private static InteractionResult connectPair(ServerPlayer player, ServerLevel level, Pending pending, BlockPos clicked,
			BlockEntity clickedEntity, ItemStack stack) {
		if (stack.getItem() instanceof ControlCableItem wire && wire.meters != pending.meters) {
			player.sendOverlayMessage(Component.literal("请继续使用刚才那一卷 " + pending.meters + " 米控制线（或右键空气取消）"));
			return InteractionResult.SUCCESS;
		}
		double distance = Math.sqrt(pending.source.distSqr(clicked));
		if (distance > pending.meters + 1.0E-6) {
			player.sendOverlayMessage(Component.literal(String.format(java.util.Locale.ROOT,
				"控制线太短：两端相距 %.1f 米，当前是 %d 米线（右键空气取消）", distance, pending.meters)));
			return InteractionResult.SUCCESS;
		}

		BlockPos radioPos = pending.kind == Kind.RADIO ? pending.source : clicked;
		BlockPos unitPos = pending.kind == Kind.RADIO ? clicked : pending.source;
		if (!(level.getBlockEntity(radioPos) instanceof TransceiverBlockEntity radio)) {
			SELECTED.remove(player.getUUID());
			player.sendOverlayMessage(Component.literal("目标收发信机已不存在，已取消选择"));
			return InteractionResult.SUCCESS;
		}
		BlockEntity unitEntity = level.getBlockEntity(unitPos);

		if (unitEntity instanceof RepeaterControllerBlockEntity) {
			if (radio.controlUnitPos != null) {
				player.sendOverlayMessage(Component.literal("该电台已经连接了 RC-100 控制线（右键空气取消）"));
				return InteractionResult.SUCCESS;
			}
			radio.controlUnitPos = unitPos.immutable();
			radio.controlCableMeters = pending.meters;
			radio.sync();
			finish(player, stack, "已连接 " + pending.meters + " 米 RC-100 控制线到收发信机控制口");
		} else if (unitEntity instanceof CwBeaconBlockEntity beacon) {
			if (beacon.isLinkedTo(radioPos)) {
				SELECTED.remove(player.getUUID());
				player.sendOverlayMessage(Component.literal("该信标已经连接到这台收发信机，无需重复接线"));
				return InteractionResult.SUCCESS;
			}
			String err = beacon.linkTransceiver(level, radioPos, pending.meters, true);
			if (err != null) {
				player.sendOverlayMessage(Component.literal(err + "（右键空气取消）"));
				return InteractionResult.SUCCESS;
			}
			finish(player, stack, "已用 " + pending.meters + " 米控制线连接 BC-7030 信标与收发信机 KEY 接口");
		} else {
			SELECTED.remove(player.getUUID());
			player.sendOverlayMessage(Component.literal("控制端设备已不存在，已取消选择"));
		}
		return InteractionResult.SUCCESS;
	}

	private static void finish(ServerPlayer player, ItemStack stack, String message) {
		SELECTED.remove(player.getUUID());
		stack.shrink(1);
		player.sendOverlayMessage(Component.literal(message));
	}

	private record Pending(BlockPos source, int meters, Kind kind) {
	}
}
