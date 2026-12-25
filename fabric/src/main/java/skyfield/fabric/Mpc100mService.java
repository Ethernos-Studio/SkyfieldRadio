package skyfield.fabric;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

final class Mpc100mService {
	private static final Gson GSON = new Gson();
	private static final Set<UUID> TRACKING = new HashSet<>();
	private Mpc100mService() { }

	static AntennaMountBlockEntity nearest(ServerPlayer player) {
		AntennaMountBlockEntity best = null;
		double bestDist = 32.0 * 32.0;
		BlockPos c = player.blockPosition();
		for (BlockPos p : BlockPos.betweenClosed(c.offset(-32, -16, -32), c.offset(32, 16, 32))) {
			if (player.level().getBlockEntity(p) instanceof AntennaMountBlockEntity m && m.kind().remotelyControlled) {
				double d = p.distSqr(c);
				if (d < bestDist) { bestDist = d; best = m; }
			}
		}
		return best;
	}

	static void open(ServerPlayer player) {
		AntennaMountBlockEntity m = nearest(player);
		JsonObject json = new JsonObject();
		json.addProperty("kind", "mpc_100m");
		json.addProperty("handheld", true);
		json.addProperty("title", "Skyfield™ MPC-100M 手持支架远控器");
		json.addProperty("pos", player.blockPosition().asLong());
		json.addProperty("linked", m != null);
		json.addProperty("tracking", TRACKING.contains(player.getUUID()));
		if (m != null) fillMount(json, m);
		ServerPlayNetworking.send(player, new SkyfieldPackets.OpenPanel(GSON.toJson(json)));
	}

	static void fillMount(JsonObject json, AntennaMountBlockEntity m) {
		json.addProperty("mountKind", m.kind().name());
		json.addProperty("antenna", m.antenna() == null ? "空" : m.antenna().name());
		json.addProperty("yaw", m.slewer().yaw());
		json.addProperty("pitch", m.slewer().pitch());
		json.addProperty("height", m.slewer().heightMeters());
	}

	static void handle(ServerPlayer player, String op) {
		if (op.startsWith("hm_")) {
			String action = op.substring(3);
			AntennaMountBlockEntity m = nearest(player);
			if (action.equals("mpc_track")) {
				if (!TRACKING.remove(player.getUUID())) TRACKING.add(player.getUUID());
			} else if (m != null) {
				switch (action) {
					case "mpc_yaw_down" -> m.adjustYaw(-5);
					case "mpc_yaw_up" -> m.adjustYaw(5);
					case "mpc_pitch_down" -> m.adjustPitch(-5);
					case "mpc_pitch_up" -> m.adjustPitch(5);
					case "mpc_height_down" -> m.adjustHeight(-0.05f);
					case "mpc_height_up" -> m.adjustHeight(0.05f);
					default -> { }
				}
			}
			open(player);
		}
	}

	static void tick(MinecraftServer server) {
		if (TRACKING.isEmpty()) return;
		TRACKING.removeIf(u -> server.getPlayerList().getPlayer(u) == null);
		for (UUID id : TRACKING) {
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p == null) continue;
			AntennaMountBlockEntity m = nearest(p);
			if (m == null) continue;
			double dx = p.getX() - (m.getBlockPos().getX() + 0.5);
			double dz = p.getZ() - (m.getBlockPos().getZ() + 0.5);
			double dy = p.getEyeY() - (m.getBlockPos().getY() + 0.5 + m.slewer().heightMeters());
			float yaw = (float)Math.toDegrees(Math.atan2(dx, -dz));
			float pitch = (float)Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
			m.slewer().setTarget(yaw, pitch, m.slewer().targetHeightMeters());
		}
	}
}
