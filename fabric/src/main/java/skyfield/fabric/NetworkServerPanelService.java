package skyfield.fabric;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Panel JSON and ops for the NS-2832 network server GUI. */
final class NetworkServerPanelService {
	private static final Gson GSON = new Gson();

	private NetworkServerPanelService() {
	}

	static void sendState(ServerPlayer player, NetworkServerBlockEntity server, String op) {
		JsonObject json = new JsonObject();
		json.addProperty("kind", "network_server");
		json.addProperty("op", op);
		json.addProperty("pos", server.getBlockPos().asLong());
		String ip = server.assignedIp();
		boolean running = WebSdrHttpServer.isRunning();
		int effectivePort = running ? WebSdrHttpServer.boundPort() : server.webPort();
		json.addProperty("ip", ip);
		json.addProperty("port", server.webPort());
		json.addProperty("effectivePort", effectivePort);
		json.addProperty("webRunning", running);
		json.addProperty("browserUrl", "http://127.0.0.1:" + effectivePort + "/");
		json.addProperty("nodeUrl", "http://127.0.0.1:" + effectivePort + "/sdr/" + ip);
		json.addProperty("hasModule", server.hasModule());
		json.addProperty("energy", server.energyStorage.amount);
		json.addProperty("capacity", server.energyStorage.capacity);
		json.addProperty("energyPerTick", NetworkServerBlockEntity.ENERGY_PER_TICK);
		json.addProperty("powered", server.isPoweredNow());
		json.addProperty("antennaLink", server.antennaPos != null);
		json.addProperty("antennaConnected", server.isAntennaConnected());
		json.addProperty("coaxMeters", server.totalCoaxMeters());
		AntennaEndpoint ant = server.rxAntenna();
		long refFreq = WebSdrService.nodeCenterHz(server);
		json.addProperty("swr", ant != null ? ant.swrAtCurrentModel(refFreq) : 1.0);
		json.addProperty("refFreqText", PanelService.mhzGroups(refFreq));
		json.addProperty("freqRangeText", "0.5 MHz – 1766 MHz（含 HF 直采）");
		json.addProperty("onlineNodes", WebSdrService.portalNodeCount());
		json.addProperty("webClients", WebSdrHttpServer.activeSessionCount());
		json.addProperty("directionName", At100Block.directionName(
			server.getBlockState().getValue(NetworkServerBlock.FACING)));
		ServerPlayNetworking.send(player, new SkyfieldPackets.OpenPanel(GSON.toJson(json)));
	}

	static void handle(ServerPlayer player, NetworkServerBlockEntity server, SkyfieldPackets.PanelAction action) {
		switch (action.op()) {
			case "ns_insert" -> {
				if (!server.insertModuleFromInventory(player)) {
					player.sendOverlayMessage(Component.literal(server.hasModule()
						? "槽位已有 SDR 模块" : "背包里没有 RTL2832U-R820T SDR模块"));
				}
			}
			case "ns_take" -> {
				if (server.hasModule()) {
					ItemStack out = server.takeModule();
					if (!player.addItem(out)) {
						net.minecraft.world.level.block.Block.popResource(player.level(), server.getBlockPos(), out);
					}
				}
			}
			case "ns_disconnect_coax" -> {
				if (server.removeAntenna(player.level(), Vec3.atCenterOf(server.getBlockPos()))) {
					player.sendOverlayMessage(Component.literal("已断开网络服务器同轴馈线并回收线盘"));
				}
			}
			case "ns_port_set" -> {
				if (WebSdrHttpServer.isRunning()) {
					player.sendOverlayMessage(Component.literal("总服务器运行中，请先停止再修改端口"));
				} else {
					try {
						int port = Integer.parseInt(action.arg().trim());
						if (port < 1024 || port > 65535) throw new NumberFormatException();
						server.setWebPort(port);
					} catch (NumberFormatException e) {
						player.sendOverlayMessage(Component.literal("端口需在 1024–65535 之间"));
					}
				}
			}
			case "ns_web_start" -> {
				// Explicit manual start only; never opens a browser or starts on its own.
				String error = WebSdrHttpServer.start(server.webPort());
				if (error != null) {
					player.sendOverlayMessage(Component.literal("启动失败：" + error));
				} else {
					int p = WebSdrHttpServer.boundPort();
					player.sendOverlayMessage(Component.literal(
						"总服务器已启动，浏览器打开 http://127.0.0.1:" + p + "/ 后点击 " + server.assignedIp()));
				}
			}
			case "ns_web_stop" -> {
				WebSdrHttpServer.stop();
				player.sendOverlayMessage(Component.literal("总服务器已停止，WebSDR 端口已释放"));
			}
			case "ns_rotate" -> NetworkServerBlock.rotateFacing(player.level(), server.getBlockPos(), server.getBlockState());
			case "ns_refresh" -> { }
			default -> {
			}
		}
		sendState(player, server, "update");
	}
}
