package skyfield.fabric;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Bluetooth-like handheld controller: search + connect by mount ID within 32 blocks. */
final class Mpc100mService {
	private static final Gson GSON = new Gson();
	private static final Set<UUID> TRACKING = new HashSet<>();
	private static final Map<UUID, BlockPos> LINKS = new HashMap<>();
	private static final Map<UUID, double[]> COORD_TARGETS = new HashMap<>();
	private Mpc100mService() { }

	static AntennaMountBlockEntity linked(ServerPlayer player) {
		BlockPos p = LINKS.get(player.getUUID());
		if (p == null || !player.level().hasChunkAt(p)) return null;
		if (player.level().getBlockEntity(p) instanceof AntennaMountBlockEntity m
			&& m.kind().remotelyControlled && m.powered()
			&& p.distSqr(player.blockPosition()) <= 32.0 * 32.0) return m;
		return null;
	}

	static AntennaMountBlockEntity search(ServerPlayer player, String id) {
		id = id == null ? "" : id.trim().toUpperCase(java.util.Locale.ROOT);
		if (id.isEmpty()) return null;
		AntennaMountBlockEntity best = null; double bestDist = 32.0 * 32.0;
		BlockPos c = player.blockPosition();
		for (BlockPos p : BlockPos.betweenClosed(c.offset(-32, -16, -32), c.offset(32, 16, 32))) {
			if (player.level().getBlockEntity(p) instanceof AntennaMountBlockEntity m && m.kind().remotelyControlled
				&& m.powered() && id.equals(m.bluetoothId())) {
				double d = p.distSqr(c);
				if (d < bestDist) { bestDist = d; best = m; }
			}
		}
		return best;
	}

	static void open(ServerPlayer player) {
		AntennaMountBlockEntity m = linked(player);
		JsonObject json = new JsonObject();
		json.addProperty("kind", "mpc_100m");
		json.addProperty("op", "open");
		json.addProperty("handheld", true);
		json.addProperty("title", "Skyfield™ MPC-100M 手持支架远控器");
		json.addProperty("pos", player.blockPosition().asLong());
		json.addProperty("linked", m != null);
		json.addProperty("tracking", TRACKING.contains(player.getUUID()) || COORD_TARGETS.containsKey(player.getUUID()));
		json.addProperty("coordinateTracking", COORD_TARGETS.containsKey(player.getUUID()));
		if (m != null) Mpc100mService.fillMount(json, m);
		ServerPlayNetworking.send(player, new SkyfieldPackets.OpenPanel(GSON.toJson(json)));
	}

	static void fillMount(JsonObject json, AntennaMountBlockEntity m) {
		json.addProperty("mountKind", m.kind().name());
		json.addProperty("antenna", m.antenna() == null ? "空" : m.antenna().name());
		json.addProperty("yaw", m.slewer().yaw());
		json.addProperty("pitch", m.slewer().pitch());
		json.addProperty("height", m.slewer().heightMeters());
		json.addProperty("targetYaw", m.slewer().targetYaw());
		json.addProperty("targetPitch", m.slewer().targetPitch());
		json.addProperty("bluetoothId", m.bluetoothId());
		json.addProperty("remote", m.kind().remotelyControlled);
		json.addProperty("powered", m.powered());
	}

	static void handle(ServerPlayer player, String op, String arg) {
		if (!op.startsWith("hm_")) return;
		String action = op.substring(3);
		AntennaMountBlockEntity m = linked(player);
		if ("mpc_connect".equals(action)) {
			AntennaMountBlockEntity found = search(player, arg);
			if (found != null) LINKS.put(player.getUUID(), found.getBlockPos()); else LINKS.remove(player.getUUID());
		} else if ("mpc_disconnect".equals(action)) {
			LINKS.remove(player.getUUID());
			TRACKING.remove(player.getUUID());
			COORD_TARGETS.remove(player.getUUID());
		} else if ("mpc_track_coord".equals(action)) {
			String[] parts = arg == null ? new String[0] : arg.trim().split("[ ,]+");
			if (parts.length == 3) {
				try {
					COORD_TARGETS.put(player.getUUID(), new double[]{Double.parseDouble(parts[0]), Double.parseDouble(parts[1]), Double.parseDouble(parts[2])});
					TRACKING.remove(player.getUUID());
				} catch (NumberFormatException ignored) { }
			}
		} else if (m != null) {
			if (action.startsWith("mpc_yaw") || action.startsWith("mpc_pitch") || action.startsWith("mpc_height") || "mpc_set_angle".equals(action)) {
				// Manual control takes over from a running tracking loop.
				TRACKING.remove(player.getUUID());
				COORD_TARGETS.remove(player.getUUID());
			}
			switch (action) {
				case "mpc_yaw_down" -> m.adjustYaw(-5);
				case "mpc_yaw_up" -> m.adjustYaw(5);
				case "mpc_pitch_down" -> m.adjustPitch(-5);
				case "mpc_pitch_up" -> m.adjustPitch(5);
				case "mpc_height_down" -> m.adjustHeight(-0.05f);
				case "mpc_height_up" -> m.adjustHeight(0.05f);
				case "mpc_set_angle" -> {
					String[] p = arg.trim().split("[ ,]+");
					if (p.length == 2) try { m.setAngles(Float.parseFloat(p[0]), Float.parseFloat(p[1])); } catch (NumberFormatException ignored) { }
				}
				case "mpc_track" -> {
					if (!TRACKING.remove(player.getUUID())) TRACKING.add(player.getUUID());
					if (TRACKING.contains(player.getUUID())) COORD_TARGETS.remove(player.getUUID());
				}
				case "mpc_stop_tracking" -> { TRACKING.remove(player.getUUID()); COORD_TARGETS.remove(player.getUUID()); }
				default -> { }
			}
		}
		open(player);
	}

	static void tick(MinecraftServer server) {
		if (TRACKING.isEmpty() && COORD_TARGETS.isEmpty()) return;
		TRACKING.removeIf(u -> server.getPlayerList().getPlayer(u) == null);
		COORD_TARGETS.keySet().removeIf(u -> server.getPlayerList().getPlayer(u) == null);
		for (UUID id : new java.util.ArrayList<>(TRACKING)) {
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p == null) continue;
			AntennaMountBlockEntity m = linked(p);
			if (m == null) continue;
			double dx = p.getX() - (m.getBlockPos().getX() + 0.5);
			double dz = p.getZ() - (m.getBlockPos().getZ() + 0.5);
			double dy = p.getEyeY() - (m.getBlockPos().getY() + 0.5 + m.slewer().heightMeters());
			float yaw = (float)Math.toDegrees(Math.atan2(dx, -dz));
			float pitch = (float)Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
			m.slewer().setTarget(yaw, pitch, m.slewer().targetHeightMeters());
		}
		for (Map.Entry<UUID, double[]> e : COORD_TARGETS.entrySet()) {
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			if (p == null) continue;
			AntennaMountBlockEntity m = linked(p);
			if (m == null) continue;
			double[] t = e.getValue();
			double dx = t[0] - (m.getBlockPos().getX() + 0.5);
			double dz = t[2] - (m.getBlockPos().getZ() + 0.5);
			double dy = t[1] - (m.getBlockPos().getY() + 0.5 + m.slewer().heightMeters());
			float yaw = (float)Math.toDegrees(Math.atan2(dx, -dz));
			float pitch = (float)Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
			m.slewer().setTarget(yaw, pitch, m.slewer().targetHeightMeters());
		}
	}
}
