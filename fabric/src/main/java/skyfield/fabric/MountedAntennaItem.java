package skyfield.fabric;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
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
			if (context.getPlayer() instanceof ServerPlayer player) {
				player.sendOverlayMessage(Component.literal("这个天线不能直接放置；请装在支架或天线上座"));
			}
			return InteractionResult.SUCCESS;
		}
		if (context.getLevel().isClientSide()) return InteractionResult.SUCCESS;
		mount.tryInstall(kind, context.getItemInHand(), context.getPlayer());
		return InteractionResult.SUCCESS;
	}
}
