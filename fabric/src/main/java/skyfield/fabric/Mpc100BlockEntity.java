package skyfield.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.UUID;

/** Remote controller for the nearest remote pan-tilt mount in a 16-block radius. */
public final class Mpc100BlockEntity extends BlockEntity {
	private UUID trackingPlayer;
	private boolean tracking;

	public Mpc100BlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.MPC100_ENTITY, pos, state);
	}

	AntennaMountBlockEntity remoteMount(Level level) {
		if (level == null) return null;
		AntennaMountBlockEntity best = null;
		double bestDist = 16.0 * 16.0;
		for (BlockPos p : BlockPos.betweenClosed(worldPosition.offset(-16, -6, -16), worldPosition.offset(16, 6, 16))) {
			if (level.getBlockEntity(p) instanceof AntennaMountBlockEntity mount && mount.kind().remotelyControlled) {
				double d = p.distSqr(worldPosition);
				if (d < bestDist) { bestDist = d; best = mount; }
			}
		}
		return best;
	}

	boolean tracking() { return tracking; }

	void toggleTracking(Player player) {
		tracking = !tracking;
		trackingPlayer = tracking ? player.getUUID() : null;
		setChanged();
	}

	void adjust(String op) {
		AntennaMountBlockEntity m = remoteMount(level);
		if (m == null) return;
		switch (op) {
			case "mpc_yaw_down" -> m.adjustYaw(-5);
			case "mpc_yaw_up" -> m.adjustYaw(5);
			case "mpc_pitch_down" -> m.adjustPitch(-5);
			case "mpc_pitch_up" -> m.adjustPitch(5);
			case "mpc_height_down" -> m.adjustHeight(-0.05f);
			case "mpc_height_up" -> m.adjustHeight(0.05f);
			default -> { }
		}
	}

	static void tick(Level level, BlockPos pos, BlockState state, Mpc100BlockEntity be) {
		if (level.isClientSide() || !be.tracking || !(level instanceof ServerLevel sl)) return;
		if (be.trackingPlayer == null) return;
		Player target = sl.getServer().getPlayerList().getPlayer(be.trackingPlayer);
		AntennaMountBlockEntity m = be.remoteMount(level);
		if (target == null || m == null) return;
		double dx = target.getX() - (m.getBlockPos().getX() + 0.5);
		double dz = target.getZ() - (m.getBlockPos().getZ() + 0.5);
		double dy = target.getEyeY() - (m.getBlockPos().getY() + 0.5 + m.slewer().heightMeters());
		float yaw = (float)Math.toDegrees(Math.atan2(dx, -dz));
		float pitch = (float)Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
		m.slewer().setTarget(yaw, pitch, m.slewer().targetHeightMeters());
		be.setChanged();
	}

	@Override protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		tracking = input.getBooleanOr("tracking", false);
		String u = input.getStringOr("tracking_player", "");
		trackingPlayer = u.isEmpty() ? null : UUID.fromString(u);
	}

	@Override protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putBoolean("tracking", tracking);
		output.putString("tracking_player", trackingPlayer == null ? "" : trackingPlayer.toString());
	}
}
