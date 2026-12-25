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
	private BlockPos linkedMount;
	private boolean coordinateTracking;
	private double targetX, targetY, targetZ;

	public Mpc100BlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.MPC100_ENTITY, pos, state);
	}

	AntennaMountBlockEntity remoteMount(Level level) {
		if (level == null || linkedMount == null || !level.hasChunkAt(linkedMount)) return null;
		if (level.getBlockEntity(linkedMount) instanceof AntennaMountBlockEntity mount
			&& mount.kind().remotelyControlled && mount.powered()
			&& linkedMount.distSqr(worldPosition) <= 16.0 * 16.0) return mount;
		return null;
	}

	void connectBluetooth(String id) {
		if (level == null || id == null) return;
		id = id.trim().toUpperCase(java.util.Locale.ROOT);
		if (id.isEmpty()) return;
		AntennaMountBlockEntity found = null;
		for (BlockPos p : BlockPos.betweenClosed(worldPosition.offset(-16, -6, -16), worldPosition.offset(16, 6, 16))) {
			if (level.getBlockEntity(p) instanceof AntennaMountBlockEntity mount && mount.kind().remotelyControlled
				&& mount.powered() && id.equals(mount.bluetoothId())) {
				found = mount; break;
			}
		}
		if (found != null) {
			linkedMount = found.getBlockPos();
			setChanged();
			if (level.getServer() != null) {
				// feedback is shown by the refreshed panel
			}
		}
	}
	void disconnectBluetooth() { linkedMount = null; tracking = false; trackingPlayer = null; setChanged(); }

	boolean tracking() { return tracking; }
	boolean coordinateTracking() { return coordinateTracking; }

	void toggleTracking(Player player) {
		tracking = !tracking;
		trackingPlayer = tracking ? player.getUUID() : null;
		if (tracking) coordinateTracking = false;
		setChanged();
	}
	void trackCoordinates(double x, double y, double z) {
		targetX = x; targetY = y; targetZ = z;
		coordinateTracking = true; tracking = false; trackingPlayer = null; setChanged();
	}
	void stopTracking() { tracking = false; trackingPlayer = null; coordinateTracking = false; setChanged(); }
	void setAngles(float yaw, float pitch) { stopTracking(); AntennaMountBlockEntity m = remoteMount(level); if (m != null) m.setAngles(yaw, pitch); }

	void adjust(String op) {
		// Manual control takes over from an active tracking loop.
		stopTracking();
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
		if (level.isClientSide() || !(level instanceof ServerLevel sl)) return;
		if (!be.tracking && !be.coordinateTracking) return;
		AntennaMountBlockEntity m = be.remoteMount(level);
		if (m == null) return;
		double tx, ty, tz;
		if (be.coordinateTracking) { tx = be.targetX; ty = be.targetY; tz = be.targetZ; }
		else {
			Player target = be.trackingPlayer == null ? null : sl.getServer().getPlayerList().getPlayer(be.trackingPlayer);
			if (target == null) return;
			tx = target.getX(); ty = target.getEyeY(); tz = target.getZ();
		}
		double dx = tx - (m.getBlockPos().getX() + 0.5);
		double dz = tz - (m.getBlockPos().getZ() + 0.5);
		double dy = ty - (m.getBlockPos().getY() + 0.5 + m.slewer().heightMeters());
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
		long linked = input.getLongOr("linked_mount", Long.MIN_VALUE);
		linkedMount = linked == Long.MIN_VALUE ? null : BlockPos.of(linked);
		coordinateTracking = input.getBooleanOr("coordinate_tracking", false);
		targetX = input.getDoubleOr("target_x", 0.0); targetY = input.getDoubleOr("target_y", 0.0); targetZ = input.getDoubleOr("target_z", 0.0);
	}

	@Override protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putBoolean("tracking", tracking);
		output.putString("tracking_player", trackingPlayer == null ? "" : trackingPlayer.toString());
		output.putLong("linked_mount", linkedMount == null ? Long.MIN_VALUE : linkedMount.asLong());
		output.putBoolean("coordinate_tracking", coordinateTracking);
		output.putDouble("target_x", targetX); output.putDouble("target_y", targetY); output.putDouble("target_z", targetZ);
	}
}
