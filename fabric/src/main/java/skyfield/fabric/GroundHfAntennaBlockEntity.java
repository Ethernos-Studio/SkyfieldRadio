package skyfield.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/** Ground-deployed HF antenna endpoint (inverted V, full-size GP, loaded vertical, end-fed wire). */
public final class GroundHfAntennaBlockEntity extends BlockEntity implements AntennaEndpoint {
	/** A-IV-070 adjustable droop angles (degrees below horizontal); NEC-simulated per angle. */
	public static final double IV_MIN_ANGLE_DEG = 20.0;
	public static final double IV_MAX_ANGLE_DEG = 38.0;
	public static final double IV_ANGLE_STEP_DEG = 2.0;
	public static final double DEFAULT_IV_ANGLE_DEG = 36.0;

	private AntennaKind kind = AntennaKind.HF_LV_070;
	private double armAngleDeg = DEFAULT_IV_ANGLE_DEG;
	private double yawDeg = 0.0;
	private double gpDroopDeg = HfGpDroopModel.DEFAULT_DROOP_DEG;

	public GroundHfAntennaBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.GROUND_HF_ANTENNA_ENTITY, pos, state);
		this.kind = SkyfieldMod.groundHfKind(state.getBlock());
	}

	public AntennaKind kind() { return kind; }

	public double armAngleDeg() { return armAngleDeg; }

	public double yawDeg() { return yawDeg; }

	/** Physical height of the A-IV-070 wire ends above ground at the current droop angle (10 m arms, 6.5 m apex). */
	public double ivEndHeightMeters() {
		return Math.max(0.0, 6.5 - 10.0 * Math.sin(Math.toRadians(armAngleDeg)));
	}

	/** Set A-IV-070 arm droop angle (snapped to the nearest NEC-simulated 2° step in 20°–38°). */
	public void setIvAngleDeg(double angleDeg) {
		this.armAngleDeg = dev.groundwave.antenna.HfAntennaGeometry.nearestIvAngleDeg(angleDeg);
		syncState();
	}

	/** Set A-IV-070 horizontal azimuth in degrees (wrapped to 0–360, 0.1° precision). */
	public void setIvYawDeg(double yawDeg) {
		double wrapped = Double.isFinite(yawDeg) ? ((yawDeg % 360.0) + 360.0) % 360.0 : 0.0;
		this.yawDeg = Math.round(wrapped * 10.0) / 10.0;
		syncState();
	}

	public double gpDroopDeg() { return gpDroopDeg; }

	/** Feed/radial-hub height above the base of the A-GP-070 at its current droop angle. */
	public double gpHubHeightMeters() { return HfGpDroopModel.feedHeightMeters(gpDroopDeg); }

	/** Set A-GP-070 radial droop angle (snapped to the nearest NEC-simulated angle in 0°–45°). */
	public void setGpDroopDeg(double droopDeg) {
		this.gpDroopDeg = HfGpDroopModel.normalizeDroopDeg(droopDeg);
		syncState();
	}

	private void syncState() {
		this.setChanged();
		if (this.level != null) {
			this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), 3);
		}
	}

	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
		return this.saveWithoutMetadata(provider);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putDouble("arm_angle_deg", this.armAngleDeg);
		output.putDouble("yaw_deg", this.yawDeg);
		output.putDouble("gp_droop_deg", this.gpDroopDeg);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		double angle = input.getDoubleOr("arm_angle_deg", DEFAULT_IV_ANGLE_DEG);
		// Snap loaded legacy/WIP values onto a supported NEC-simulated angle.
		this.armAngleDeg = dev.groundwave.antenna.HfAntennaGeometry.nearestIvAngleDeg(angle);
		this.yawDeg = Math.floorMod((long)Math.round(input.getDoubleOr("yaw_deg", 0.0)), 360L);
		this.gpDroopDeg = HfGpDroopModel.normalizeDroopDeg(input.getDoubleOr("gp_droop_deg", HfGpDroopModel.DEFAULT_DROOP_DEG));
	}

	@Override
	public double swrAtCurrentModel(long frequencyHz) {
		if (kind == AntennaKind.HF_IV_070) {
			return kind.hfGeometry().swr50(frequencyHz, this.armAngleDeg);
		}
		if (kind == AntennaKind.HF_GP_070) {
			return HfGpDroopModel.swr50(this.gpDroopDeg, frequencyHz);
		}
		return kind.swrAt(frequencyHz);
	}

	@Override
	public double gainDbiToward(double dx, double dy, double dz, long frequencyHz) {
		if (kind == AntennaKind.HF_IV_070) {
			// Inverse of renderer's Axis.YP.rotationDegrees(-yawDeg).
			double rad = Math.toRadians(yawDeg);
			double c = Math.cos(rad), s = Math.sin(rad);
			double rx = c * dx + s * dz;
			double rz = -s * dx + c * dz;
			return kind.hfGeometry().ivGainDbiToward(frequencyHz, rx, dy, rz, armAngleDeg);
		}
		if (kind == AntennaKind.HF_GP_070) {
			return HfGpDroopModel.gainDbiToward(this.gpDroopDeg, dx, dy, dz);
		}
		return kind.gainDbiToward(frequencyHz, dx, dy, dz, 0.0f, 0.0f);
	}

	@Override
	public dev.groundwave.antenna.Polarization polarizationAt(long frequencyHz) {
		return kind.polarizationAt(frequencyHz);
	}

	@Override
	public Vec3 feedPoint() {
		double h = kind == AntennaKind.HF_GP_070 ? gpHubHeightMeters() : kind.feedHeightMeters();
		return new Vec3(worldPosition.getX() + 0.5, worldPosition.getY() + h, worldPosition.getZ() + 0.5);
	}
}
