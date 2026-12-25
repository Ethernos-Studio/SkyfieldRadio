package skyfield.fabric;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/** Handheld MPC-100M: controls the nearest remote pan-tilt mount within 32 blocks. */
public final class Mpc100mItem extends Item {
	public Mpc100mItem(Properties properties) { super(properties); }
	@Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (player instanceof ServerPlayer sp) Mpc100mService.open(sp);
		return InteractionResult.SUCCESS;
	}
	@Override public InteractionResult useOn(UseOnContext context) {
		if (context.getPlayer() == null) return InteractionResult.PASS;
		return use(context.getLevel(), context.getPlayer(), context.getHand());
	}
}
