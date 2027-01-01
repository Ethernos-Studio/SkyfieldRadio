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
 * Fixed-length coaxial feedline.
 * Right-click a source (radio, DL-1 or AT-100 ANT OUT) to select it, then right-click
 * the target to connect (no sneak required). Click the same multi-port source to
 * cycle ports, click it again when it has one port (or right-click air) to cancel.
 */
public final class CoaxWireItem extends Item {
	private static final Map<UUID, Pending> SELECTED = new HashMap<>();
	private final int meters;

	public CoaxWireItem(Properties properties, int meters) {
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
		if (!level.isClientSide() && player instanceof ServerPlayer sp) {
			if (SELECTED.remove(sp.getUUID()) != null) {
				sp.sendOverlayMessage(Component.literal("已取消同轴馈线选择"));
			}
		}
		return InteractionResult.SUCCESS;
	}

	static InteractionResult useOnBlock(Player player, Level level, BlockPos clicked, ItemStack coaxStack) {
		if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer) || !(level instanceof ServerLevel serverLevel)) {
			return InteractionResult.SUCCESS;
		}
		if (!(coaxStack.getItem() instanceof CoaxWireItem wire)) return InteractionResult.PASS;
		BlockEntity clickedEntity = serverLevel.getBlockEntity(clicked);
		Pending pending = SELECTED.get(serverPlayer.getUUID());

		if (pending != null && pending.source.equals(clicked)) {
			if (portCount(clickedEntity) > 1) {
				int next = (pending.portIndex() + 1) % portCount(clickedEntity);
				SELECTED.put(serverPlayer.getUUID(), new Pending(pending.source(), pending.meters(),
					pending.duplexer(), portName(clickedEntity, next), next));
				serverPlayer.sendOverlayMessage(Component.literal("端口切换为 " + portChoices(clickedEntity, next)
					+ "；请右键目标设备连接，或右键空气取消"));
			} else {
				SELECTED.remove(serverPlayer.getUUID());
				serverPlayer.sendOverlayMessage(Component.literal("已取消同轴馈线选择"));
			}
			return InteractionResult.SUCCESS;
		}

		if (pending != null) {
			ConnectResult result = tryConnect(serverPlayer, serverLevel, pending, clicked, clickedEntity, coaxStack);
			if (result != ConnectResult.NOT_TARGET) return InteractionResult.SUCCESS;
		}

		// No pending selection (or clicked is a new source rather than a target): select clicked as source.
		if (clickedEntity instanceof TransceiverBlockEntity radio) {
			int index = 0;
			String port = portName(radio, index);
			SELECTED.put(serverPlayer.getUUID(), new Pending(clicked.immutable(), wire.meters, radio.isDuplex(), port, index));
			String hint = portBusy(radio, port) ? "（该口已有馈线，点同源可切端口）" : "";
			serverPlayer.sendOverlayMessage(Component.literal("已选收发信机 " + portChoices(radio, index) + "（" + wire.meters
				+ " 米同轴）" + hint + "：点目标直接连接，右键空气取消"));
		} else if (clickedEntity instanceof At100BlockEntity atu) {
			if (atu.antennaPos != null) {
				serverPlayer.sendOverlayMessage(Component.literal("AT-100 的 ANT OUT 已连接天线（如需换接，可在天调面板点「断开天线馈线」）"));
			} else {
				SELECTED.put(serverPlayer.getUUID(), new Pending(clicked.immutable(), wire.meters, false, "OUT", 0));
				serverPlayer.sendOverlayMessage(Component.literal("已选 AT-100 ANT OUT（" + wire.meters
					+ " 米同轴）：右键目标天线完成连接，右键空气取消"));
			}
		} else if (clickedEntity instanceof DuplexerBlockEntity dl) {
			int index = 0;
			SELECTED.put(serverPlayer.getUUID(), new Pending(clicked.immutable(), wire.meters, true, portName(dl, index), index));
			serverPlayer.sendOverlayMessage(Component.literal("已选 DL-1 双工器 " + portChoices(dl, index) + "（" + wire.meters
				+ " 米同轴）：点同源切换端口，点目标连接，右键空气取消"));
		} else if (clickedEntity instanceof NetworkServerBlockEntity ns) {
			SELECTED.put(serverPlayer.getUUID(), new Pending(clicked.immutable(), wire.meters, false, "ANT", 0));
			String hint = ns.antennaPos != null ? "（ANT 口已有馈线，可在服务器面板断开旧馈线）" : "";
			serverPlayer.sendOverlayMessage(Component.literal("已选网络服务器 ANT 口（" + wire.meters
				+ " 米同轴）" + hint + "：右键目标天线或 DL-1 完成连接，右键空气取消"));
		} else if (pending != null) {
			serverPlayer.sendOverlayMessage(Component.literal("此处不是当前端口的连接目标；右键电台、网络服务器、AT-100 或 DL-1 可改选起点，右键空气取消"));
		} else {
			serverPlayer.sendOverlayMessage(Component.literal("先用同轴右键电台、网络服务器、DL-1 或 AT-100（作为起点），再右键目标设备连接；右键空气取消选择"));
		}
		return InteractionResult.SUCCESS;
	}

	private enum ConnectResult { OK, KEEP_PENDING, NOT_TARGET }

	private static ConnectResult tryConnect(ServerPlayer player, ServerLevel level, Pending pending, BlockPos clicked,
			BlockEntity targetEntity, ItemStack stack) {
		BlockEntity sourceEntity = level.getBlockEntity(pending.source());
		if (sourceEntity == null) {
			SELECTED.remove(player.getUUID());
			player.sendOverlayMessage(Component.literal("起点设备已不存在，已清除选择"));
			return ConnectResult.NOT_TARGET;
		}
		if (!level.hasChunkAt(pending.source())) return ConnectResult.KEEP_PENDING;
		if (stack.getItem() instanceof CoaxWireItem wire && wire.meters != pending.meters()) {
			player.sendOverlayMessage(Component.literal("请继续使用刚才那一卷 " + pending.meters() + " 米同轴馈线（或右键空气取消）"));
			return ConnectResult.KEEP_PENDING;
		}
		double distance = Math.sqrt(pending.source().distSqr(clicked));
		if (distance > pending.meters() + 1.0E-6) {
			player.sendOverlayMessage(Component.literal(String.format(java.util.Locale.ROOT,
				"同轴馈线太短：两端相距 %.1f 米，当前是 %d 米线（右键空气取消）", distance, pending.meters())));
			return ConnectResult.KEEP_PENDING;
		}

		boolean connected = false;
		String targetLabel = pending.port();
		if (sourceEntity instanceof At100BlockEntity atu) {
			if ("OUT".equals(pending.port())) {
				if (!(targetEntity instanceof AntennaEndpoint) || targetEntity instanceof At100BlockEntity) {
					return ConnectResult.NOT_TARGET;
				}
				connected = atu.connectAntenna(clicked, pending.meters());
				targetLabel = "AT-100 ANT OUT → 天线";
			}
		} else if (sourceEntity instanceof DuplexerBlockEntity dl) {
			if ("ANT".equals(pending.port()) && targetEntity instanceof AntennaEndpoint && !(targetEntity instanceof At100BlockEntity)) {
				if (dl.antennaPos != null) {
					player.sendOverlayMessage(Component.literal("DL-1 的 ANT 口已连接天线（右键空气可取消选择）"));
					return ConnectResult.KEEP_PENDING;
				}
				connected = dl.connectAntenna(clicked, pending.meters());
				targetLabel = "DL-1 ANT → 天线";
			} else if (("TX".equals(pending.port()) || "RX".equals(pending.port())) && targetEntity instanceof TransceiverBlockEntity radio) {
				boolean rxSide = "RX".equals(pending.port());
				if ((rxSide ? radio.rxAntennaPos : radio.antennaPos) != null) {
					player.sendOverlayMessage(Component.literal("该电台对应同轴接口已被占用，请先断开（右键空气取消）"));
					return ConnectResult.KEEP_PENDING;
				}
				connected = rxSide ? radio.connectRxAntenna(dl.getBlockPos(), pending.meters())
					: radio.connectAntenna(dl.getBlockPos(), pending.meters());
				targetLabel = "DL-1 " + pending.port() + " → 电台";
			} else {
				return ConnectResult.NOT_TARGET;
			}
		} else if (sourceEntity instanceof TransceiverBlockEntity radio) {
			String port = pending.port();
			if (portBusy(radio, port)) {
				player.sendOverlayMessage(Component.literal("所选 " + port + " 接口已连接馈线，可点击同源切换端口或右键空气取消"));
				return ConnectResult.KEEP_PENDING;
			}
			if (targetEntity instanceof AntennaEndpoint) {
				if (!"ANT".equals(port) && !"TX".equals(port) && !"RX".equals(port)) {
					player.sendOverlayMessage(Component.literal("未知同轴接口"));
					return ConnectResult.KEEP_PENDING;
				}
				connected = "RX".equals(port) ? radio.connectRxAntenna(clicked, pending.meters())
					: radio.connectAntenna(clicked, pending.meters());
				if (targetEntity instanceof At100BlockEntity) targetLabel = port + " → AT-100 ANT IN";
				else targetLabel = port + " → 天线";
			} else if (targetEntity instanceof DuplexerBlockEntity) {
				connected = "RX".equals(port) ? radio.connectRxAntenna(clicked, pending.meters())
					: radio.connectAntenna(clicked, pending.meters());
				targetLabel = port + " → DL-1";
			} else {
				return ConnectResult.NOT_TARGET;
			}
		} else if (sourceEntity instanceof NetworkServerBlockEntity ns) {
			if (ns.antennaPos != null) {
				player.sendOverlayMessage(Component.literal("网络服务器 ANT 口已连接馈线，请先在网络服务器面板断开旧馈线"));
				return ConnectResult.KEEP_PENDING;
			}
			if (targetEntity instanceof DuplexerBlockEntity) {
				connected = ns.connectAntenna(clicked, pending.meters());
				targetLabel = "网络服务器 ANT → DL-1";
			} else if (targetEntity instanceof AntennaEndpoint && !(targetEntity instanceof At100BlockEntity)) {
				connected = ns.connectAntenna(clicked, pending.meters());
				targetLabel = "网络服务器 ANT → 天线";
			} else {
				return ConnectResult.NOT_TARGET;
			}
		} else {
			return ConnectResult.NOT_TARGET;
		}

		if (connected) {
			SELECTED.remove(player.getUUID());
			stack.shrink(1);
			player.sendOverlayMessage(Component.literal("已连接 " + pending.meters() + " 米同轴馈线（" + targetLabel
				+ "）；如需改接可手持线缆工具对准线缆潜行右键剪断"));
			return ConnectResult.OK;
		}
		player.sendOverlayMessage(Component.literal("该接口已连接馈线，未能重复连接（右键空气取消）"));
		return ConnectResult.KEEP_PENDING;
	}

	private static boolean portBusy(TransceiverBlockEntity radio, String port) {
		if ("RX".equals(port)) return radio.rxAntennaPos != null;
		return radio.antennaPos != null;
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

	private record Pending(BlockPos source, int meters, boolean duplexer, String port, int portIndex) {
	}
}
