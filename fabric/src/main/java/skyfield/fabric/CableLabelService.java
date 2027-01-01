package skyfield.fabric;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/** Server-side label query/edit flow for invisible power, coax and audio cables. */
final class CableLabelService {
	private static final Gson GSON = new Gson();

	private CableLabelService() {
	}

	static void openEditor(ServerPlayer player) {
		Level level = player.level();
		CableToolItem.LabelTarget target = CableToolItem.findLabelTarget(player, level);
		if (target == null) {
			player.sendOverlayMessage(Component.literal("没有对准线缆"));
			return;
		}
		JsonObject json = new JsonObject();
		json.addProperty("op", "open");
		json.addProperty("kind", "cable_label");
		json.addProperty("cableType", target.type());
		json.addProperty("source", target.source().asLong());
		json.addProperty("target", target.target().asLong());
		json.addProperty("label", target.label());
		ServerPlayNetworking.send(player, new SkyfieldPackets.OpenPanel(GSON.toJson(json)));
	}

	static void showLabel(ServerPlayer player) {
		CableToolItem.LabelTarget target = CableToolItem.findLabelTarget(player, player.level());
		if (target == null) {
			player.sendOverlayMessage(Component.literal("没有对准线缆"));
			return;
		}
		player.sendOverlayMessage(Component.literal(target.label().isEmpty() ? "线缆标签：（无）" : "线缆标签：" + target.label()));
	}

	static void setLabel(ServerPlayer player, SkyfieldPackets.SetCableLabel packet) {
		String label = packet.label().trim();
		if (label.length() > 32) {
			label = label.substring(0, 32);
		}
		BlockPos source = BlockPos.of(packet.source());
		BlockPos target = BlockPos.of(packet.target());
		boolean stored = false;
		if (player.level().getBlockEntity(source) instanceof PowerAdapterBlockEntity adapter) {
			stored = adapter.setLinkLabel(target, label);
		} else if (player.level().getBlockEntity(source) instanceof TransceiverBlockEntity radio) {
			if (target.equals(radio.antennaPos)) {
				radio.setCoaxLabel(label);
				stored = true;
			} else if (target.equals(radio.audioSourcePos)) {
				radio.setAudioCableLabel(label);
				stored = true;
			} else if (target.equals(radio.controlUnitPos)) {
				radio.setControlCableLabel(label);
				stored = true;
			} else if (target.equals(radio.keyerPos)) {
				radio.setKeyerCableLabel(label);
				stored = true;
			}
		} else if (player.level().getBlockEntity(source) instanceof NetworkServerBlockEntity ns) {
			if (target.equals(ns.antennaPos)) {
				ns.setCoaxLabel(label);
				stored = true;
			}
		}
		player.sendOverlayMessage(Component.literal(stored ? (label.isEmpty() ? "已清除线缆标签" : "已保存线缆标签：" + label) : "线缆已不存在"));
	}
}
