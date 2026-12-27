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
import net.minecraft.world.level.block.entity.BlockEntity;

/** Fixed-length coaxial feedline: first right-click a transceiver, then an antenna. */
public final class CoaxWireItem extends Item {
	private static final Map<UUID, Pending> SELECTED_TRANSCEIVER = new HashMap<>();
	private static final Map<UUID, Map<Long, Integer>> PORT_SELECTION = new HashMap<>();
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
		BlockEntity clickedEntity = serverLevel.getBlockEntity(clicked);
		boolean multiPort = clickedEntity instanceof DuplexerBlockEntity
			|| (clickedEntity instanceof TransceiverBlockEntity tr && tr.isDuplex());
		Pending pending = SELECTED_TRANSCEIVER.get(serverPlayer.getUUID());
		if (multiPort && pending != null && pending.source.equals(clicked)) {
			if (!player.isShiftKeyDown()) {
				int index = cyclePort(serverPlayer, clicked, clickedEntity);
				SELECTED_TRANSCEIVER.put(serverPlayer.getUUID(), new Pending(pending.source, pending.meters,
					pending.duplexer, portName(clickedEntity, index)));
			} else {
				int index = currentPort(serverPlayer, clicked);
				serverPlayer.sendOverlayMessage(Component.literal("端口：" + portChoices(clickedEntity, index)
					+ " 已选定，请右键目标设备完成连接"));
			}
			return InteractionResult.SUCCESS;
		}
		if (multiPort && pending == null && !player.isShiftKeyDown()) {
			cyclePort(serverPlayer, clicked, clickedEntity);
			return InteractionResult.SUCCESS;
		}
		if (clickedEntity instanceof TransceiverBlockEntity radio) {
			String port = portName(clickedEntity, currentPort(serverPlayer, clicked));
			if ("TX".equals(port) && radio.antennaPos != null || "RX".equals(port) && radio.rxAntennaPos != null
				|| "ANT".equals(port) && radio.antennaPos != null) {
				serverPlayer.sendOverlayMessage(Component.literal("该接口已经连接了同轴馈线：" + port));
			} else {
				SELECTED_TRANSCEIVER.put(serverPlayer.getUUID(), new Pending(clicked.immutable(), wire.meters, false, port));
				serverPlayer.sendOverlayMessage(Component.literal("已选择 " + (multiPort ? "F3-151E " + port + " 接口" : "收发信机 ANT 接口")
					+ "；端口：" + portChoices(clickedEntity, currentPort(serverPlayer, clicked))
					+ " 右键切换，潜行+右键连接"));
			}
			return InteractionResult.SUCCESS;
		}
		if (clickedEntity instanceof DuplexerBlockEntity dl && pending == null) {
			String port = portName(clickedEntity, currentPort(serverPlayer, clicked));
			SELECTED_TRANSCEIVER.put(serverPlayer.getUUID(), new Pending(clicked.immutable(), wire.meters, true, port));
			serverPlayer.sendOverlayMessage(Component.literal("已选择 DL-1；端口：" + portChoices(clickedEntity, currentPort(serverPlayer, clicked))
				+ " 右键切换，潜行+右键连接"));
			return InteractionResult.SUCCESS;
		}
		if (clickedEntity instanceof At100BlockEntity atu && pending == null) {
			SELECTED_TRANSCEIVER.put(serverPlayer.getUUID(), new Pending(clicked.immutable(), wire.meters, false, "OUT"));
			serverPlayer.sendOverlayMessage(Component.literal("已选择 AT-100 天调 ANT OUT；请用同长度同轴馈线潜行+右键连接天线"));
			return InteractionResult.SUCCESS;
		}
		if (pending == null) {
			serverPlayer.sendOverlayMessage(Component.literal("先用同轴馈线右键收发信机或 DL-1 选择端口；再潜行+右键连接"));
			return InteractionResult.SUCCESS;
		}
		if (wire.meters != pending.meters) {
			serverPlayer.sendOverlayMessage(Component.literal("请继续使用刚才那一卷 " + pending.meters + " 米同轴馈线"));
			return InteractionResult.SUCCESS;
		}
		double distance = Math.sqrt(pending.source.distSqr(clicked));
		if (distance > pending.meters + 1.0E-6) {
			serverPlayer.sendOverlayMessage(Component.literal(String.format(java.util.Locale.ROOT,
				"同轴馈线太短：需要 %.1f 米，这是 %d 米线", distance, pending.meters)));
			return InteractionResult.SUCCESS;
		}
		boolean connected = false;
		String targetPort = "";
		if (serverLevel.getBlockEntity(pending.source) instanceof At100BlockEntity atu) {
			if (!"OUT".equals(pending.port) || !(clickedEntity instanceof AntennaEndpoint)
				|| clickedEntity instanceof At100BlockEntity) {
				serverPlayer.sendOverlayMessage(Component.literal("AT-100 只有 ANT OUT 可以连接实际天线（需要 HT/GP/偶极等天线端点）"));
				return InteractionResult.SUCCESS;
			}
			connected = atu.connectAntenna(clicked, pending.meters);
			if (connected) {
				SELECTED_TRANSCEIVER.remove(serverPlayer.getUUID());
				coaxStack.shrink(1);
				serverPlayer.sendOverlayMessage(Component.literal("已连接 " + pending.meters + " 米同轴馈线 → AT-100 ANT OUT；请把电台 ANT 接到 AT-100 ANT IN"));
			} else {
				serverPlayer.sendOverlayMessage(Component.literal("AT-100 的 ANT OUT 已经连接了天线"));
			}
			return InteractionResult.SUCCESS;
		}
		if (pending.duplexer) {
			BlockEntity src = serverLevel.getBlockEntity(pending.source);
			if (!(src instanceof DuplexerBlockEntity dl)) {
				SELECTED_TRANSCEIVER.remove(serverPlayer.getUUID());
				serverPlayer.sendOverlayMessage(Component.literal("所选 DL-1 已不存在"));
				return InteractionResult.SUCCESS;
			}
			if (!(clickedEntity instanceof AntennaEndpoint) || !"ANT".equals(pending.port)) {
				serverPlayer.sendOverlayMessage(Component.literal("DL-1 只有 ANT 接口可以连接天线；当前接口：" + pending.port));
				return InteractionResult.SUCCESS;
			}
			connected = dl.connectAntenna(clicked, pending.meters);
			targetPort = "ANT";
		} else {
			BlockEntity src = serverLevel.getBlockEntity(pending.source);
			if (!(src instanceof TransceiverBlockEntity radio)) {
				SELECTED_TRANSCEIVER.remove(serverPlayer.getUUID());
				serverPlayer.sendOverlayMessage(Component.literal("所选收发信机已不存在"));
				return InteractionResult.SUCCESS;
			}
			if (clickedEntity instanceof AntennaEndpoint) {
				if (!pending.port.equals("ANT") && !pending.port.equals("TX") && !pending.port.equals("RX")) {
					serverPlayer.sendOverlayMessage(Component.literal("未知同轴接口"));
					return InteractionResult.SUCCESS;
				}
				connected = pending.port.equals("RX") ? radio.connectRxAntenna(clicked, pending.meters)
					: radio.connectAntenna(clicked, pending.meters);
				targetPort = clickedEntity instanceof AntennaEndpoint ? "ANT" : pending.port;
			} else if (clickedEntity instanceof DuplexerBlockEntity) {
				connected = pending.port.equals("RX") ? radio.connectRxAntenna(clicked, pending.meters)
					: radio.connectAntenna(clicked, pending.meters);
				targetPort = pending.port.equals("RX") ? "RX" : "TX";
			} else {
				serverPlayer.sendOverlayMessage(Component.literal("同轴线的另一端必须是天线或 DL-1 双工器"));
				return InteractionResult.SUCCESS;
			}
		}
		if (connected) {
			SELECTED_TRANSCEIVER.remove(serverPlayer.getUUID());
			coaxStack.shrink(1);
			serverPlayer.sendOverlayMessage(Component.literal("已连接 " + pending.meters + " 米同轴馈线 → " + targetPort + " 接口；手持线缆工具可见"));
		} else {
			serverPlayer.sendOverlayMessage(Component.literal("该接口已经连接同轴线"));
		}
		return InteractionResult.SUCCESS;
	}

	private static int currentPort(ServerPlayer player, BlockPos pos) {
		Map<Long, Integer> map = PORT_SELECTION.computeIfAbsent(player.getUUID(), ignored -> new java.util.HashMap<>());
		return map.getOrDefault(pos.asLong(), 0);
	}

	private static int cyclePort(ServerPlayer player, BlockPos pos, BlockEntity entity) {
		int count = portCount(entity);
		Map<Long, Integer> map = PORT_SELECTION.computeIfAbsent(player.getUUID(), ignored -> new java.util.HashMap<>());
		int next = (map.getOrDefault(pos.asLong(), 0) + 1) % count;
		map.put(pos.asLong(), next);
		player.sendOverlayMessage(Component.literal("端口：" + portChoices(entity, next) + " 右键切换，潜行+右键连接"));
		return next;
	}

	private static String portChoices(BlockEntity entity, int selected) {
		if (entity instanceof DuplexerBlockEntity) {
			String[] ports = {"TX", "RX", "ANT"};
			StringBuilder out = new StringBuilder();
			for (int i = 0; i < ports.length; i++) {
				if (i > 0) out.append(' ');
				out.append(i == selected ? "[" + ports[i] + "]" : ports[i]);
			}
			return out.toString();
		}
		if (entity instanceof TransceiverBlockEntity tr && tr.isDuplex()) {
			return selected % 2 == 0 ? "[TX] RX" : "TX [RX]";
		}
		return "[ANT]";
	}

	private static int portCount(BlockEntity entity) {
		if (entity instanceof DuplexerBlockEntity) return 3;
		if (entity instanceof TransceiverBlockEntity tr && tr.isDuplex()) return 2;
		return 1;
	}

	private static String portName(BlockEntity entity, int index) {
		if (entity instanceof DuplexerBlockEntity) return switch (index % 3) { case 1 -> "RX"; case 2 -> "ANT"; default -> "TX"; };
		if (entity instanceof TransceiverBlockEntity tr && tr.isDuplex()) return index % 2 == 1 ? "RX" : "TX";
		return "ANT";
	}

	private record Pending(BlockPos source, int meters, boolean duplexer, String port) {
	}
}
