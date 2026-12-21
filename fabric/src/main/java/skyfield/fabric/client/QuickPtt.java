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
			for (KeyMapping other : client.options.keyMappings) {
				if (other != key && other.same(key)) {
					key.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_V));
					client.options.save();
					client.player.sendOverlayMessage(Component.literal(
						"Skyfield 快速 PTT 与其它模组默认按键冲突，已自动改用 V（可在控制设置中修改）"));
					break;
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
}
