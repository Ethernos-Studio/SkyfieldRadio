package skyfield.fabric.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;
import net.minecraft.world.InteractionResult;
import skyfield.fabric.CableToolItem;
import skyfield.fabric.HandheldMonitor;
import skyfield.fabric.SkyfieldMod;
import skyfield.fabric.SkyfieldPackets;

public final class SkyfieldClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		QuickPtt.register();
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (client.player == null) {
				return;
			}
			if (HandheldMonitor.isMonitoring(client.player.getMainHandItem())
				|| HandheldMonitor.isMonitoring(client.player.getOffhandItem())) {
				RadioAudio.start();
			}
		});
		BlockEntityRendererRegistry.register(SkyfieldMod.TRANSCEIVER_ENTITY, TransceiverRenderer::new);
		BlockEntityRendererRegistry.register(SkyfieldMod.MOUNT_ENTITY, AntennaMountRenderer::new);
		BlockEntityRendererRegistry.register(SkyfieldMod.GROUND_HF_ANTENNA_ENTITY, GroundHfAntennaRenderer::new);
		BlockEntityRendererRegistry.register(SkyfieldMod.ANTENNA_ENTITY, GpAntennaRenderer::new);
		BlockEntityRendererRegistry.register(SkyfieldMod.POWER_ADAPTER_ENTITY, PowerLinkRenderer::new);
		BlockEntityRendererRegistry.register(SkyfieldMod.ADVANCED_POWER_ADAPTER_ENTITY, PowerLinkRenderer::new);
		BlockEntityRendererRegistry.register(SkyfieldMod.POWER_HUB_ENTITY, PowerLinkRenderer::new);
		BlockEntityRendererRegistry.register(SkyfieldMod.NETWORK_SERVER_ENTITY, NetworkServerRenderer::new);
		ClientPlayNetworking.registerGlobalReceiver(SkyfieldPackets.OpenPanel.TYPE, (payload, context) -> {
			JsonObject data;
			try {
				data = JsonParser.parseString(payload.json()).getAsJsonObject();
			} catch (RuntimeException ex) {
				return;
			}
			Minecraft client = context.client();
			String op = data.has("op") ? data.get("op").getAsString() : "";
			boolean adapter = data.has("kind") && "adapter".equals(data.get("kind").getAsString());
			boolean console = data.has("kind") && "console".equals(data.get("kind").getAsString());
			boolean cableLabel = data.has("kind") && "cable_label".equals(data.get("kind").getAsString());
			boolean batteryCharger = data.has("kind") && "battery_charger".equals(data.get("kind").getAsString());
			boolean handheldInstall = data.has("kind") && "handheld_install".equals(data.get("kind").getAsString());
			boolean batteryStorage = data.has("kind") && "battery_storage".equals(data.get("kind").getAsString());
			boolean repeaterController = data.has("kind") && "repeater_controller".equals(data.get("kind").getAsString());
			boolean antennaMount = data.has("kind") && "antenna_mount".equals(data.get("kind").getAsString());
			boolean mpc100 = data.has("kind") && "mpc_100".equals(data.get("kind").getAsString());
			boolean mpc100m = data.has("kind") && "mpc_100m".equals(data.get("kind").getAsString());
			boolean atu = data.has("kind") && "atu".equals(data.get("kind").getAsString());
			boolean cwBeacon = data.has("kind") && "cw_beacon".equals(data.get("kind").getAsString());
			boolean ivAngle = data.has("kind") && "iv_angle".equals(data.get("kind").getAsString());
			boolean gpDroop = data.has("kind") && "gp_droop".equals(data.get("kind").getAsString());
			boolean networkServer = data.has("kind") && "network_server".equals(data.get("kind").getAsString());
			boolean f111Lcd = data.has("ui") && "f111_lcd".equals(data.get("ui").getAsString());
			if ("open".equals(op)) {
				if (adapter) {
					RadioAudio.stop();
					client.gui.setScreen(new PowerAdapterScreen(data));
				} else if (console) {
					RadioAudio.stop();
					client.gui.setScreen(new AudioConsoleScreen(data));
				} else if (cableLabel) {
					client.gui.setScreen(new CableLabelScreen(data));
				} else if (batteryCharger) {
					RadioAudio.stop();
					client.gui.setScreen(new BatteryChargerScreen(data));
				} else if (handheldInstall) {
					client.gui.setScreen(new HandheldInstallScreen(data));
				} else if (batteryStorage) {
					RadioAudio.stop();
					client.gui.setScreen(new BatteryStorageScreen(data));
				} else if (repeaterController) {
					RadioAudio.stop();
					client.gui.setScreen(new RepeaterControllerScreen(data));
				} else if (antennaMount) {
					RadioAudio.stop();
					client.gui.setScreen(new MountScreen(data));
				} else if (mpc100) {
					RadioAudio.stop();
					client.gui.setScreen(new Mpc100Screen(data));
				} else if (mpc100m) {
					RadioAudio.stop();
					client.gui.setScreen(new Mpc100Screen(data));
				} else if (atu) {
					RadioAudio.stop();
					client.gui.setScreen(new AtuScreen(data));
				} else if (cwBeacon) {
					RadioAudio.stop();
					client.gui.setScreen(new BeaconScreen(data));
				} else if (ivAngle) {
					RadioAudio.stop();
					client.gui.setScreen(new IvAngleScreen(data));
				} else if (gpDroop) {
					RadioAudio.stop();
					client.gui.setScreen(new GpAngleScreen(data));
				} else if (networkServer) {
					RadioAudio.stop();
					client.gui.setScreen(new NetworkServerScreen(data));
				} else {
					QuickPtt.setActivePos(data.has("pos") ? data.get("pos").getAsLong() : 0L);
					RadioAudio.start();
					client.gui.setScreen(f111Lcd ? new F111Screen(data) : new TransceiverScreen(data));
				}
			} else if ("update".equals(op) && adapter && client.gui.screen() instanceof PowerAdapterScreen screen) {
				screen.update(data);
			} else if ("update".equals(op) && console && client.gui.screen() instanceof AudioConsoleScreen screen) {
				screen.update(data);
			} else if ("update".equals(op) && batteryCharger && client.gui.screen() instanceof BatteryChargerScreen screen) {
				screen.update(data);
			} else if ("update".equals(op) && batteryStorage && client.gui.screen() instanceof BatteryStorageScreen screen) {
				screen.update(data);
			} else if ("update".equals(op) && repeaterController && client.gui.screen() instanceof RepeaterControllerScreen screen) {
				screen.update(data);
			} else if ("update".equals(op) && antennaMount && client.gui.screen() instanceof MountScreen screen) {
				screen.update(data);
			} else if ((mpc100 || mpc100m) && client.gui.screen() instanceof Mpc100Screen screen) {
				screen.update(data);
			} else if (atu && client.gui.screen() instanceof AtuScreen screen) {
				screen.update(data);
			} else if (cwBeacon && client.gui.screen() instanceof BeaconScreen screen) {
				screen.update(data);
			} else if ("update".equals(op) && ivAngle && client.gui.screen() instanceof IvAngleScreen screen) {
				screen.update(data);
			} else if ("update".equals(op) && gpDroop && client.gui.screen() instanceof GpAngleScreen screen) {
				screen.update(data);
			} else if ("update".equals(op) && networkServer && client.gui.screen() instanceof NetworkServerScreen screen) {
				screen.update(data);
			} else if ("update".equals(op) && f111Lcd && client.gui.screen() instanceof F111Screen screen) {
				screen.update(data);
			} else if ("update".equals(op) && client.gui.screen() instanceof TransceiverScreen screen) {
				screen.update(data);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(SkyfieldPackets.AudioFrame.TYPE, (payload, context) -> RadioAudio.play(payload.pcm()));
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide() && player.getItemInHand(hand).getItem() instanceof CableToolItem) {
				if (altDown()) {
					ClientPlayNetworking.send(new SkyfieldPackets.CableEditRequest());
				} else if (!player.isShiftKeyDown()) {
					ClientPlayNetworking.send(new SkyfieldPackets.CableShowRequest());
				}
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (level.isClientSide() && player.getItemInHand(hand).getItem() instanceof CableToolItem) {
				if (altDown()) {
					ClientPlayNetworking.send(new SkyfieldPackets.CableEditRequest());
				} else if (!player.isShiftKeyDown()) {
					ClientPlayNetworking.send(new SkyfieldPackets.CableShowRequest());
				}
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
	}

	private static boolean altDown() {
		var window = Minecraft.getInstance().getWindow();
		return InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_ALT)
			|| InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_ALT);
	}
}
