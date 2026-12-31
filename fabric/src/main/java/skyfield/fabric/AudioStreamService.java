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
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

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
		register(player, transceiverPos.asLong());
	}

	static void register(ServerPlayer player, long key) {
		SESSIONS.put(player.getUUID(), new Session(key));
	}

	static void stop(UUID playerId) {
		SESSIONS.remove(playerId);
	}

	static boolean isHandheldSession(UUID playerId) {
		Session session = SESSIONS.get(playerId);
		return session != null && session.key() == HandheldStationService.KEY;
	}

	static void tickStation(ServerLevel level, BlockPos pos, TransceiverBlockEntity station) {
		if (station.isRadiatingNow() && !station.receivesWhileTransmitting()) return;
		List<ServerPlayer> listeners = new ArrayList<>();
		Iterator<Map.Entry<UUID, Session>> iterator = SESSIONS.entrySet().iterator();
		while (iterator.hasNext()) {
			Map.Entry<UUID, Session> entry = iterator.next();
			if (entry.getValue().key() != pos.asLong()) {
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
		if (level.getGameTime() % 10L == 0L) {
			for (ServerPlayer listener : listeners) {
				PanelService.sendState(listener, station, "update");
			}
		}
		ReceptionService.Result result = ReceptionService.receive(level, station, FRAME_SAMPLES);
		if (result != null && level.getGameTime() % 20L == 0L) {
			double sum = 0.0;
			for (double sample : result.audio()) sum += sample * sample;
			SkyfieldMod.LOGGER.info("Skyfield rx [{}] tick={} listeners={} squelched={} signalDbm={} snr={} audioRms={}",
				pos, level.getGameTime(), listeners.size(), result.squelched(), result.signalDbm(),
				result.snrDb(), Math.sqrt(sum / Math.max(1, result.audio().length)));
		}
		if (result == null || result.squelched()) {
			return;
		}
		SkyfieldPackets.AudioFrame frame = new SkyfieldPackets.AudioFrame(pos.asLong(), toPcm(result.audio()));
		for (ServerPlayer listener : listeners) {
			ServerPlayNetworking.send(listener, frame);
		}
	}

	static void receiveMic(ServerPlayer player, SkyfieldPackets.MicFrame frame) {
		if (frame.pos() == HandheldStationService.KEY) {
			ItemStack stack = player.getMainHandItem();
			if (HandheldStationService.isHandheld(stack) && HandheldStationService.transmitting(stack)
				&& HandheldStationService.microphoneEnabled(stack)) {
				HandheldStationService.acceptMicrophone(player, frame.pcm());
			}
			return;
		}
		BlockPos pos = BlockPos.of(frame.pos());
		if (player.level().getBlockEntity(pos) instanceof TransceiverBlockEntity radio && radio.transmitting
			&& radio.microphoneEnabled) {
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

	static void tickHandhelds(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Session session = SESSIONS.get(player.getUUID());
			ItemStack main = player.getMainHandItem();
			ItemStack offhand = player.getOffhandItem();
			ItemStack stack = HandheldStationService.isHandheld(main) ? main
				: HandheldStationService.isHandheld(offhand) ? offhand : ItemStack.EMPTY;
			if (stack.isEmpty()) {
				continue;
			}
			if (HandheldStationService.transmitting(stack)) continue;
			if (session == null) {
				if (!HandheldStationService.monitoring(stack)) {
					continue;
				}
				SESSIONS.put(player.getUUID(), new Session(HandheldStationService.KEY));
				session = SESSIONS.get(player.getUUID());
			}
			if (session.key() != HandheldStationService.KEY) {
				continue;
			}
			if (server.getTickCount() % 10 == 0) {
				HandheldStationService.sendState(player, stack, "update");
			}
			ReceptionService.Result result = ReceptionService.receiveHandheld(player, stack, FRAME_SAMPLES);
			if (result == null || result.squelched()) {
				continue;
			}
			ServerPlayNetworking.send(player, new SkyfieldPackets.AudioFrame(HandheldStationService.KEY, toPcm(result.audio())));
		}
	}

	private record Session(long key) {
	}
}
