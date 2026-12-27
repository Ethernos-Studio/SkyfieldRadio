package skyfield.fabric;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;

/** The only antenna item path for non-GP antennas: install into a mount, never place a block. */
public final class MountedAntennaItem extends Item {
	private final AntennaKind kind;

	public MountedAntennaItem(Properties properties, AntennaKind kind) {
		super(properties);
		this.kind = kind;
	}

	public AntennaKind kind() {
		return kind;
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		if (context.getPlayer() == null) return InteractionResult.PASS;
		if (!(context.getLevel().getBlockEntity(context.getClickedPos()) instanceof AntennaMountBlockEntity mount)) {
			GroundHfAntennaBlock direct = SkyfieldMod.groundBlockFor(kind);
			if (direct != null) {
				if (context.getLevel().isClientSide()) return InteractionResult.SUCCESS;
				BlockPos target = context.getClickedPos().relative(context.getClickedFace());
				if (!context.getLevel().getBlockState(target).isAir()
					&& !context.getLevel().getBlockState(target).canBeReplaced()) {
					if (context.getPlayer() instanceof ServerPlayer sp) sp.sendOverlayMessage(Component.literal("这里放不下落地天线，需要空位"));
					return InteractionResult.SUCCESS;
				}
				context.getLevel().setBlock(target, direct.defaultBlockState(), 3);
				if (!context.getPlayer().getAbilities().instabuild) context.getItemInHand().shrink(1);
				context.getLevel().playSound(null, target, net.minecraft.sounds.SoundEvents.METAL_PLACE,
					net.minecraft.sounds.SoundSource.BLOCKS, 0.8f, 0.8f);
				if (context.getPlayer() instanceof ServerPlayer sp) sp.sendOverlayMessage(Component.literal(
					"已直接落地架设 " + kind.name() + "；可直接接同轴，也可右键支架安装"));
				return InteractionResult.SUCCESS;
			}
			if (context.getPlayer() instanceof ServerPlayer player) {
				player.sendOverlayMessage(Component.literal("这个天线需要装在支架上；请右键支架或天线上座"));
			}
			return InteractionResult.SUCCESS;
		}
		if (context.getLevel().isClientSide()) return InteractionResult.SUCCESS;
		mount.tryInstall(kind, context.getItemInHand(), context.getPlayer());
		return InteractionResult.SUCCESS;
	}
}
