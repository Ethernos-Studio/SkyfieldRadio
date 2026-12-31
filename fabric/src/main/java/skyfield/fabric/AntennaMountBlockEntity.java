package skyfield.fabric;

import dev.groundwave.mount.MountKind;
import dev.groundwave.mount.MountSlewer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/** Server-authoritative antenna mount: stores the installed antenna item and smoothed pose. */
public final class AntennaMountBlockEntity extends BlockEntity implements AntennaEndpoint {
	private final MountKind kind;
	private final MountSlewer slewer;
	private AntennaKind antenna;
	private float previousYaw, previousPitch, previousHeight;
	private String bluetoothId = "";
	public final SimpleEnergyStorage energyStorage = new SimpleEnergyStorage(4000L, 1000L, 0L);

	public AntennaMountBlockEntity(BlockPos pos, BlockState state) {
		super(SkyfieldMod.MOUNT_ENTITY, pos, state);
		this.kind = SkyfieldMod.mountKind(state.getBlock());
		this.slewer = new MountSlewer(kind);
	}

	public MountKind kind() { return kind; }
	public MountSlewer slewer() { return slewer; }
	public AntennaKind antenna() { return antenna; }
	public boolean powered() { return !kind.remotelyControlled || energyStorage.amount > 0L; }
	public String bluetoothId() { return bluetoothId; }
	void setBluetoothId(String id) {
		id = id.toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z0-9_-]", "");
		bluetoothId = id.length() > 16 ? id.substring(0, 16) : id;
		sync();
	}
	public float previousYaw() { return previousYaw; }
	public float previousPitch() { return previousPitch; }
	public float previousHeight() { return previousHeight; }
	public boolean fixedFacingFromPlacement() { return false; }
	void adjustYaw(float delta) { slewer.setTarget(slewer.targetYaw() + delta, slewer.targetPitch(), slewer.targetHeightMeters()); }
	void adjustPitch(float delta) { slewer.setTarget(slewer.targetYaw(), slewer.targetPitch() + delta, slewer.targetHeightMeters()); }
	void adjustHeight(float delta) { slewer.setTarget(slewer.targetYaw(), slewer.targetPitch(), slewer.targetHeightMeters() + delta); }
	void zeroPose() { slewer.setTarget(0, 0, 0); }
	void setAngles(float yaw, float pitch) { slewer.setTarget(yaw, pitch, slewer.targetHeightMeters()); }

	void tryInstall(AntennaKind next, ItemStack stack, Player player) {
		if (antenna != null) {
			if (player instanceof ServerPlayer sp) sp.sendOverlayMessage(Component.literal("支架上已经安装了天线"));
			return;
		}
		if (!next.acceptsMount(kind)) {
			if (player instanceof ServerPlayer sp) sp.sendOverlayMessage(Component.literal(
				next.directGroundOnly() ? "这是地面架设天线，不能安装到支架；请直接右键地面放置"
					: kind.whipOnly ? "这个小型底座只能安装鞭状天线" : "这个支架不能安装这种天线"));
			return;
		}
		antenna = next;
		if (!player.isCreative()) stack.shrink(1);
		sync();
	}

	ItemStack antennaStack() {
		if (antenna == null) return ItemStack.EMPTY;
		Item item = switch (antenna) {
			case WHIP -> SkyfieldMod.ANTENNA_ITEM;
			case YAGI_U4V7_15 -> SkyfieldMod.A_Y_U4V7_15_ITEM;
			case YAGI_U5V3_15 -> SkyfieldMod.A_Y_U5V3_15_ITEM;
			case YAGI_U7V4_15 -> SkyfieldMod.A_Y_U7V4_15_ITEM;
			case HF_DP_070 -> SkyfieldMod.A_DP_070_ITEM;
			case HF_IV_070 -> SkyfieldMod.A_IV_070_ITEM;
			case HF_FD_3B -> SkyfieldMod.A_FD_3B_ITEM;
			case HF_EF_100 -> SkyfieldMod.A_EF_100_ITEM;
			case HF_LV_070 -> SkyfieldMod.A_LV_070_ITEM;
			case HF_GP_070 -> SkyfieldMod.A_GP_070_ITEM;
		};
		return new ItemStack(item);
	}

	void removeAntenna(Player player) {
		if (antenna == null) return;
		ItemStack removed = antennaStack();
		antenna = null;
		sync();
		if (player instanceof ServerPlayer sp) {
			if (!player.addItem(removed)) sp.drop(removed, false);
			sp.sendOverlayMessage(Component.literal("已取下天线"));
		}
	}

	public void sync() {
		setChanged();
		if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
	}

	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
		return this.saveWithoutMetadata(provider);
	}

	static void tick(Level level, BlockPos pos, BlockState state, AntennaMountBlockEntity mount) {
		if (level.isClientSide()) return;
		// Old saves may still have a ground-only HF antenna attached from the
		// short-lived "everything fits mounts" build. Eject it instead of
		// letting it act like a rotator-mounted antenna.
		if (mount.antenna != null && mount.antenna.directGroundOnly()) {
			ItemStack reclaimed = mount.antennaStack();
			mount.antenna = null;
			mount.sync();
			if (!reclaimed.isEmpty()) net.minecraft.world.level.block.Block.popResource(level, pos.above(), reclaimed);
		}
		mount.previousYaw = mount.slewer.yaw();
		mount.previousPitch = mount.slewer.pitch();
		mount.previousHeight = mount.slewer.heightMeters();
		boolean wantsMove = mount.slewer.yaw() != mount.slewer.targetYaw()
			|| mount.slewer.pitch() != mount.slewer.targetPitch()
			|| mount.slewer.heightMeters() != mount.slewer.targetHeightMeters();
		if (mount.powered() && wantsMove) {
			mount.slewer.tick();
			if (mount.kind.remotelyControlled) mount.energyStorage.amount = Math.max(0L, mount.energyStorage.amount - 1L);
		} else if (!mount.powered()) {
			mount.slewer.setTarget(mount.slewer.yaw(), mount.slewer.pitch(), mount.slewer.heightMeters());
		}
		boolean moved = mount.previousYaw != mount.slewer.yaw() || mount.previousPitch != mount.slewer.pitch()
			|| mount.previousHeight != mount.slewer.heightMeters();
		if (moved && level instanceof ServerLevel sl) {
			mount.setChanged();
			sl.sendBlockUpdated(pos, state, state, 2);
		}
	}

	@Override
	public double swrAtCurrentModel(long frequencyHz) {
		return antenna == null ? 12.0 : antenna.swrAt(frequencyHz);
	}

	@Override
	public Vec3 feedPoint() {
		// Mount height raises the electrical feed point; the renderer uses the
		// same height state for its column/head model. SMALL_BASE has a fixed
		// 0.25 m head instead of the 0.42 m + adjustable column.
		double headY = kind == MountKind.SMALL_BASE ? 0.25 : 0.42 + slewer.heightMeters();
		double antennaSeat = antenna == null ? 0.0 : 0.53125 + antenna.mountFeedOffsetMeters();
		return new Vec3(worldPosition.getX() + 0.5,
			worldPosition.getY() + headY + antennaSeat,
			worldPosition.getZ() + 0.5);
	}

	@Override
	public double gainDbiToward(double dx, double dy, double dz, long frequencyHz) {
		if (antenna == null) return -120.0;
		double height = 10.0;
		if (this.level != null) {
			height = AntennaSupport.heightAboveGround(this.level, worldPosition, feedPoint().y);
		}
		return antenna.gainDbiToward(frequencyHz, dx, dy, dz, slewer.yaw(), slewer.pitch(), height);
	}

	@Override
	public dev.groundwave.antenna.Polarization polarizationAt(long frequencyHz) {
		return antenna == null ? dev.groundwave.antenna.Polarization.VERTICAL : antenna.polarizationAt(frequencyHz);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		String a = input.getStringOr("antenna", "");
		try { antenna = a.isEmpty() ? null : AntennaKind.valueOf(a); } catch (IllegalArgumentException ignored) { antenna = null; }
		slewer.snap((float)input.getDoubleOr("yaw", 0.0), (float)input.getDoubleOr("pitch", 0.0),
			(float)input.getDoubleOr("height", 0.0));
		previousYaw = (float)input.getDoubleOr("previous_yaw", slewer.yaw());
		previousPitch = (float)input.getDoubleOr("previous_pitch", slewer.pitch());
		previousHeight = (float)input.getDoubleOr("previous_height", slewer.heightMeters());
		bluetoothId = input.getStringOr("bluetooth_id", "");
		energyStorage.amount = Math.clamp(input.getLongOr("energy", 0L), 0L, energyStorage.capacity);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putString("antenna", antenna == null ? "" : antenna.name());
		output.putFloat("yaw", slewer.yaw());
		output.putFloat("pitch", slewer.pitch());
		output.putFloat("height", slewer.heightMeters());
		output.putFloat("previous_yaw", previousYaw);
		output.putFloat("previous_pitch", previousPitch);
		output.putFloat("previous_height", previousHeight);
		output.putString("bluetooth_id", bluetoothId);
		output.putLong("energy", energyStorage.amount);
	}
}
