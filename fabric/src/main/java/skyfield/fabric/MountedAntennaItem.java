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
			case HF_DP_070 -> java.util.List.of("全尺寸 7.05 MHz 半波偶极，约 20.2 m，架高约 10 m 的 NEC 数据", "官方 NEC-2D：SWR 7.05 MHz 1.61；最大增益 6.05 dBi@70°；安装：右键支架");
			case HF_IV_070 -> java.util.List.of("7.05 MHz 独立落地倒 V：单臂 10.1 m、夹角 36°、顶点 6.5 m", "官方 NEC-2D：7.05 MHz 54.5+j4.3 Ω、SWR 1.13、最大 2.25 dBi", "自带 6.5 m 支撑桅/地脚，直接右键地面放置；不需要支架");
			case HF_FD_3B -> java.util.List.of("7.05 / 14.2 / 28.5 MHz 三波段扇形偶极（独立调谐振子）", "NEC 谐振：20.47 / 10.32 / 5.11 m；SWR≈1.6 / 1.4 / 1.4", "安装：右键支架");
			case HF_EF_100 -> java.util.List.of("20.2 m 端馈半波 EFHW，49:1 unun；7/14/21/28-30 MHz 可用，其他需天调", "官方 NEC-2D：7.05 MHz SWR 1.38、14.1 MHz 2.66、21.1 MHz 6.07、28.5 MHz 6.95", "地面架设：直接右键地面放置，不能安装到支架");
			case HF_LV_070 -> java.util.List.of("2.5 m 加感短垂直：加载线圈 28.2 µH、Q200、4×2.5 m 地网", "NEC：7.05 MHz 10.5 Ω、SWR 4.75、效率 40.7%、最大约 -8.6 dBi", "地面架设，不能安装到支架；必须用 AT-100 天调匹配");
			case HF_GP_070 -> java.util.List.of("7.05 MHz 全尺寸地网：10.5 m 振子 + 4×10.5 m 地网", "官方 NEC-2D：7.05 MHz 39.4+j9.7 Ω、SWR 1.38、最大约 -0.46 dBi@26°", "GP144 式静态底座 + HamRadio 式全尺寸 BER 振子/地网；直接落地，不能装支架");
			default -> java.util.List.of();
		};
		for (String line : lines) consumer.accept(Component.literal("§7" + line));
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		if (context.getPlayer() == null) return InteractionResult.PASS;
		if (kind.directGroundOnly()
			&& context.getLevel().getBlockEntity(context.getClickedPos()) instanceof AntennaMountBlockEntity) {
			if (context.getPlayer() instanceof ServerPlayer sp) sp.sendOverlayMessage(Component.literal(
				"这是地面架设天线（倒 V / 地网 / 加感垂直 / 端馈），不能安装到支架；请右键地面空位放置"));
			return InteractionResult.SUCCESS;
		}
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
					kind == AntennaKind.HF_IV_070
						? "已架设 A-IV-070 独立落地倒 V 桅杆；顶点 6.5 m，可直接接同轴"
						: "已直接落地架设 " + kind.name() + "；可直接接同轴，不能装支架"));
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
