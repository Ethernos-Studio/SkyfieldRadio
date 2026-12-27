package skyfield.fabric;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import java.util.function.Consumer;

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
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
			Consumer<Component> consumer, TooltipFlag flag) {
		java.util.List<String> lines = switch (kind) {
			case HF_DP_070 -> java.util.List.of("全尺寸 7.05 MHz 半波偶极，约 19.8 m 端到端", "安装：右键三脚架/固定可调支架/塔顶支架");
			case HF_IV_070 -> java.util.List.of("7.05 MHz 倒 V，约 19.8 m 跨度，高仰角分量", "安装：右键支架；建议用塔节架高");
			case HF_FD_3B -> java.util.List.of("7.05 / 14.2 / 28.5 MHz 三波段扇形偶极", "安装：右键支架");
			case HF_EF_100 -> java.util.List.of("3.5–30 MHz 端馈长线，必须用 AT-100 天调匹配", "放置：直接右键地面落地，或右键支架安装");
			case HF_LV_070 -> java.util.List.of("2.5 m 加感短垂直，高 Q 窄带，-3 dBi 低效垂直", "放置：直接右键地面落地，或右键支架安装");
			case HF_GP_070 -> java.util.List.of("全尺寸 7.05 MHz 地网：约 5 m 振子 + 4×5 m 地网，低仰角", "放置：直接右键地面落地，或右键支架安装");
			default -> java.util.List.of();
		};
		for (String line : lines) consumer.accept(Component.literal("§7" + line));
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
