package skyfield.fabric;

import dev.groundwave.space.VirtualWorld;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import skyfield.rig.Mode;

/**
 * Stable, reflection-friendly bridge surface for a co-installed radio mod
 * (initially HamRadio). The returned Object[] layout is intentionally simple
 * and versioned by the caller; all values are Groundwave primitives or plain
 * Java arrays so HamRadio does not need a compile-time dependency on Skyfield.
 */
public final class SkyfieldBridge {
	public static final int FRAME_SAMPLES = 2400;
	private static final long SKYFIELD_BLOCK_NAMESPACE = 0x534B594649454C44L;
	private static final long SKYFIELD_HANDHELD_NAMESPACE = 0x534B594648414E44L;

	private SkyfieldBridge() {
	}

	public static VirtualWorld world(ServerLevel level, BlockPos reference) {
		return new SkyfieldGroundwaveWorld(level, reference);
	}

	/**
	 * Snapshot of active transmissions in one level.
	 * Each element: {UUID id, String callsign, double x, double y, double z,
	 * long frequencyHz, double watts, double[] audioOrKeyEnvelope, String modeName}.
	 * CW entries carry the 0/1 keying envelope (as expected by CwBaseband.modulate),
	 * not microphone PCM.
	 */
	public static List<Object[]> activeTransmitters(ServerLevel level) {
		List<Object[]> result = new ArrayList<>();
		for (BlockPos pos : CoaxLinkIndex.radios(level)) {
			if (!level.hasChunkAt(pos)) continue;
			if (!(level.getBlockEntity(pos) instanceof TransceiverBlockEntity tx) || !tx.isRadiatingNow()) continue;
			AntennaEndpoint txAntenna = tx.txAntenna();
			if (txAntenna == null) continue;
			double[] audio = tx.mode == Mode.CW ? tx.cwKeying(FRAME_SAMPLES) : tx.transmitAudio(FRAME_SAMPLES);
			if (audio == null) audio = new double[FRAME_SAMPLES];
			UUID id = new UUID(SKYFIELD_BLOCK_NAMESPACE, pos.asLong());
			var center = txAntenna.feedPoint();
			result.add(new Object[]{id, "SKY-BLOCK-" + pos.getX() + "_" + pos.getZ(), center.x, center.y, center.z,
				tx.frequencyHz, tx.foldedPowerWatts(), audio, tx.mode.name()});
		}
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			if (player.level() != level) continue;
			ItemStack stack = player.getMainHandItem();
			if (!HandheldStationService.isHandheld(stack) || !HandheldStationService.transmitting(stack)
				|| !HandheldStationService.hasAntenna(stack) || HandheldStationService.batteryEnergy(stack) <= 0L) continue;
			double[] audio = HandheldStationService.transmitAudio(player, FRAME_SAMPLES);
			if (audio == null) audio = new double[FRAME_SAMPLES];
			UUID id = new UUID(SKYFIELD_HANDHELD_NAMESPACE,
				player.getUUID().getMostSignificantBits() ^ player.getUUID().getLeastSignificantBits());
			var eye = player.getEyePosition();
			result.add(new Object[]{id, "SKY-HANDHELD-" + player.getGameProfile().name(), eye.x, eye.y, eye.z,
				HandheldStationService.frequency(stack), HandheldStationService.foldedPowerWatts(stack), audio, Mode.FM.name()});
		}
		return result;
	}
}
