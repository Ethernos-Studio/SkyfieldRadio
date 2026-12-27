package skyfield.fabric.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import skyfield.fabric.SkyfieldMod;
import skyfield.fabric.SkyfieldPackets;

/**
 * Hold-to-talk shortcut. It is a normal vanilla KeyMapping, so the key can be
 * changed in Options -> Controls -> Key Binds. It is armed only while a
 * Skyfield transceiver screen is open; closing/replacing that screen disarms
 * it, so stale packets cannot keep transmitting after the UI is gone.
 */
final class QuickPtt {
	private static KeyMapping key;
	private static KeyMapping cwKey;
	private static long activePos;
	private static boolean held;
	private static boolean heldCw;
	private static boolean bindingLogged;

	private QuickPtt() {
	}

	static void register() {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.skyfield.quick_ptt",
			InputConstants.Type.KEYSYM,
			GLFW.GLFW_KEY_J,
			KeyMapping.Category.GAMEPLAY
		));
		cwKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.skyfield.cw_key",
			InputConstants.Type.KEYSYM,
			GLFW.GLFW_KEY_K,
			KeyMapping.Category.GAMEPLAY
		));
		ClientTickEvents.END_CLIENT_TICK.register(QuickPtt::tick);
	}

	static void setActivePos(long pos) {
		if (pos != 0L) {
			activePos = pos;
			SkyfieldMod.LOGGER.info("QuickPtt: armed activePos={} binding={}", pos,
				KeyMappingHelper.getBoundKeyOf(key));
		}
	}

	static void clearActivePos(long pos) {
		if (pos == 0L || activePos == pos) {
			if (activePos != 0L) SkyfieldMod.LOGGER.info("QuickPtt: disarmed activePos={}", activePos);
			activePos = 0L;
		}
	}

	private static void tick(Minecraft client) {
		if (client.player == null) {
			held = false;
			clearActivePos(activePos);
			return;
		}
		if (!bindingLogged) {
			bindingLogged = true;
			SkyfieldMod.LOGGER.info("QuickPtt: binding={} (change in Options > Controls > Key Binds)",
				KeyMappingHelper.getBoundKeyOf(key));
		}
		// The shortcut is armed only by an open Skyfield radio screen.
		if (activePos != 0L && !(client.gui.screen() instanceof TransceiverScreen)) {
			if (heldCw) {
				ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(activePos, "cw_up", ""));
				heldCw = false;
			}
			clearActivePos(activePos);
		}
		boolean cwDown = isRawKeyDown(client, cwKey);
		if (cwDown != heldCw) {
			heldCw = cwDown;
			if (activePos == 0L) {
				if (cwDown) client.player.sendOverlayMessage(Component.literal(
					"先打开一台 Skyfield 收发信机并切到 CW，再按住电键键（默认 K）"));
			} else {
				ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(activePos, cwDown ? "cw_down" : "cw_up", ""));
				SkyfieldMod.LOGGER.info("QuickCw: key {} activePos={}", cwDown ? "DOWN" : "UP", activePos);
			}
		}
		// key.isDown() is not updated while a Screen is open, so use the raw
		// state of the currently bound key.
		boolean down = isRawKeyDown(client, key);
		if (down == held) {
			return;
		}
		held = down;
		SkyfieldMod.LOGGER.info("QuickPtt: key {} activePos={}", down ? "DOWN" : "UP", activePos);
		if (activePos == 0L) {
			if (down) {
				client.player.sendOverlayMessage(Component.literal(
					"先打开一台 Skyfield 收发信机的界面再按住按键发射"));
			}
			return;
		}
		if (down) {
			RadioMic.update(activePos, true);
			ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(activePos, "ptt_on", ""));
			ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(activePos, "mic_on", ""));
			SkyfieldMod.LOGGER.info("QuickPtt: sent ptt_on/mic_on pos={}", activePos);
		} else {
			ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(activePos, "ptt_off", ""));
			ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(activePos, "mic_off", ""));
			RadioMic.update(activePos, false);
			SkyfieldMod.LOGGER.info("QuickPtt: sent ptt_off/mic_off pos={}", activePos);
		}
	}

	private static boolean isRawKeyDown(Minecraft client, KeyMapping mapping) {
		InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(mapping);
		if (bound.getValue() < 0) return false;
		if (bound.getType() == InputConstants.Type.KEYSYM) {
			return InputConstants.isKeyDown(client.getWindow(), bound.getValue());
		}
		return mapping.isDown();
	}
}
