package skyfield.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/** 2 m / 5 m tower pack: places that many stackable one-metre lattice sections upward. */
public final class TowerItem extends Item {
	private final int sections;
	public TowerItem(Properties properties, int sections) {
		super(properties);
		this.sections = sections;
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		Player player = context.getPlayer();
		if (player == null) return InteractionResult.PASS;
		Level level = context.getLevel();
		BlockPos base = context.getClickedPos().relative(context.getClickedFace());
		if (context.getClickedFace() != Direction.UP) {
			if (player instanceof ServerPlayer sp) sp.sendOverlayMessage(Component.literal("塔节需要从下往上叠放：请点击方块顶面或踏脚板顶面"));
			return InteractionResult.SUCCESS;
		}
		for (int i = 0; i < sections; i++) {
			BlockPos pos = base.above(i);
			if (!level.getBlockState(pos).isAir() && !level.getBlockState(pos).canBeReplaced()) {
				if (player instanceof ServerPlayer sp) sp.sendOverlayMessage(Component.literal(
					"塔节净空不足：第 " + (i + 1) + " 段位置 " + pos.toShortString() + " 被占用"));
				return InteractionResult.SUCCESS;
			}
		}
		if (!level.isClientSide()) {
			for (int i = 0; i < sections; i++) level.setBlock(base.above(i), SkyfieldMod.TOWER_SECTION.defaultBlockState(), 3);
			if (!player.getAbilities().instabuild) context.getItemInHand().shrink(1);
			level.playSound(null, base, net.minecraft.sounds.SoundEvents.NETHERITE_BLOCK_PLACE, net.minecraft.sounds.SoundSource.BLOCKS, 0.8f, 0.7f);
			if (player instanceof ServerPlayer sp) sp.sendOverlayMessage(Component.literal(
				"已架设 " + sections + " m 格构塔节；可在顶端继续叠放，塔顶放支架/天线"));
		}
		return InteractionResult.SUCCESS;
	}
}
