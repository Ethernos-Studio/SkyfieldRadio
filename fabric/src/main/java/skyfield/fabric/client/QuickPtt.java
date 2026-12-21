package skyfield.fabric.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import skyfield.fabric.SkyfieldPackets;

/** Hold-to-talk shortcut (default B). It works even when the transceiver screen is closed. */
final class QuickPtt {
	private static KeyMapping key;
	private static long activePos;
	private static boolean held;
	private static boolean conflictsResolved;

	private QuickPtt() {
	}

	static void register() {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.skyfield.quick_ptt",
			InputConstants.Type.KEYSYM,
			GLFW.GLFW_KEY_B,
			KeyMapping.Category.GAMEPLAY
		));
		ClientTickEvents.END_CLIENT_TICK.register(QuickPtt::tick);
	}

	static void setActivePos(long pos) {
		if (pos != 0L) {
			activePos = pos;
		}
	}

	private static void tick(Minecraft client) {
		if (client.player == null) {
			held = false;
			return;
		}
		if (!conflictsResolved) {
			conflictsResolved = true;
			if (hasConflict(client)) {
				// B is authoritative in HamRadio; V is also used by a vanilla
				// debug shortcut. Prefer an actually unbound key.
				int[] candidates = {GLFW.GLFW_KEY_J, GLFW.GLFW_KEY_K, GLFW.GLFW_KEY_U,
					GLFW.GLFW_KEY_Y, GLFW.GLFW_KEY_Z, GLFW.GLFW_KEY_F8, GLFW.GLFW_KEY_F9};
				for (int candidate : candidates) {
					key.setKey(InputConstants.Type.KEYSYM.getOrCreate(candidate));
					if (!hasConflict(client)) break;
				}
				if (!hasConflict(client)) {
					client.options.save();
					client.player.sendOverlayMessage(Component.literal(
						"Skyfield 快速 PTT 按键冲突，已自动改用 " +
							key.getTranslatedKeyMessage().getString() + "（可在控制设置中修改）"));
				}
			}
		}
		boolean down = key.isDown();
		if (down == held) {
			return;
		}
		held = down;
		if (activePos == 0L) {
			if (down) {
				client.player.sendOverlayMessage(Component.literal("先打开一台 Skyfield 收发信机的界面选择电台"));
			}
			return;
		}
		if (down) {
			RadioMic.update(activePos, true);
			ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(activePos, "ptt_on", ""));
			ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(activePos, "mic_on", ""));
		} else {
			ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(activePos, "ptt_off", ""));
			ClientPlayNetworking.send(new SkyfieldPackets.PanelAction(activePos, "mic_off", ""));
			RadioMic.update(activePos, false);
		}
	}

	private static boolean hasConflict(Minecraft client) {
		for (KeyMapping other : client.options.keyMappings) {
			if (other != key && other.same(key)) return true;
		}
		return false;
	}
}
