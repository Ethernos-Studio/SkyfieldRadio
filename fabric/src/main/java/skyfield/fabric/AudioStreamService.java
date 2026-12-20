package skyfield.fabric;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Sends 50 ms (2400 samples @ 48 kHz) receiver audio frames to players who
 * have a transceiver screen open. This is the first audible vertical slice of
 * the server-side RadioWorld; later it moves to a dedicated frame executor.
 */
final class AudioStreamService {
	private static final int FRAME_SAMPLES = 2_400;
	private static final Map<UUID, Session> SESSIONS = new HashMap<>();

	private AudioStreamService() {
	}

	static void register(ServerPlayer player, BlockPos transceiverPos) {
		SESSIONS.put(player.getUUID(), new Session(transceiverPos.immutable()));
	}

	static void stop(UUID playerId) {
		SESSIONS.remove(playerId);
	}

	static void tickStation(ServerLevel level, BlockPos pos, TransceiverBlockEntity station) {
		List<ServerPlayer> listeners = new ArrayList<>();
		Iterator<Map.Entry<UUID, Session>> iterator = SESSIONS.entrySet().iterator();
		while (iterator.hasNext()) {
			Map.Entry<UUID, Session> entry = iterator.next();
			if (!entry.getValue().transceiverPos().equals(pos)) {
				continue;
			}
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(entry.getKey());
			if (player == null) {
				iterator.remove();
				continue;
			}
			listeners.add(player);
		}
		if (listeners.isEmpty()) {
			return;
		}
		ReceptionService.Result result = ReceptionService.receive(level, station, FRAME_SAMPLES);
		if (result == null || result.squelched()) {
			return;
		}
		SkyfieldPackets.AudioFrame frame = new SkyfieldPackets.AudioFrame(pos.asLong(), toPcm(result.audio()));
		for (ServerPlayer listener : listeners) {
			ServerPlayNetworking.send(listener, frame);
		}
	}

	static void receiveMic(ServerPlayer player, SkyfieldPackets.MicFrame frame) {
		BlockPos pos = BlockPos.of(frame.pos());
		if (player.distanceToSqr(Vec3.atCenterOf(pos)) > Math.pow(player.blockInteractionRange() + 8.0, 2.0)) {
			return;
		}
		if (player.level().getBlockEntity(pos) instanceof TransceiverBlockEntity radio && radio.transmitting
			&& !radio.hasActiveAudioConsole(player.level())) {
			radio.acceptMicrophone(frame.pcm());
		}
	}

	private static byte[] toPcm(double[] audio) {
		byte[] pcm = new byte[audio.length * 2];
		for (int i = 0; i < audio.length; i++) {
			int sample = (int)Math.round(audio[i] * 32767.0);
			sample = Math.clamp(sample, Short.MIN_VALUE, Short.MAX_VALUE);
			pcm[i * 2] = (byte)sample;
			pcm[i * 2 + 1] = (byte)(sample >> 8);
		}
		return pcm;
	}

	private record Session(BlockPos transceiverPos) {
	}
}
