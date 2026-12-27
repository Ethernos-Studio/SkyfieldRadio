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
			case WHIP -> java.util.List.of("A-I-0487 48.7 cm 2 m 车载/底座鞭天线；NEC 以 4×0.6 m 地网模拟安装面", "NEC-2：145.5 MHz SWR 1.67，最大 0.40 dBi@25°", "安装：右键鞭状底座/支架");
			case YAGI_U4V7_15 -> java.util.List.of("VHF 7 单元水平 + UHF 4 单元竖直（交叉极化，共享 1.5 m boom）", "全结构 NEC-2：SWR 145.5 MHz 1.53 / 435 MHz 1.50；最大 9.35 / 9.98 dBi", "前后比：13.2 / 24.3 dB；安装：右键支架");
			case YAGI_U5V3_15 -> java.util.List.of("VHF 3 单元水平 + UHF 5 单元竖直（交叉极化，共享 1.5 m boom）", "全结构 NEC-2：SWR 145.5 MHz 1.68 / 435 MHz 1.43；最大 8.28 / 10.78 dBi", "安装：右键支架");
			case YAGI_U7V4_15 -> java.util.List.of("VHF 4 单元水平 + UHF 7 单元竖直（交叉极化，共享 1.5 m boom）", "全结构 NEC-2：SWR 145.5 MHz 1.38 / 435 MHz 1.23；最大 9.51 / 11.90 dBi", "安装：右键支架");
			case HF_DP_070 -> java.util.List.of("全尺寸 20.2 m 半波偶极，架高约 10 m，NEC-2 平均地面", "7.05 MHz：78.2−j2.9 Ω、SWR 1.57；最大 6.02 dBi@70°；7.0–7.3 MHz SWR 1.59–2.29", "安装：右键支架");
			case HF_IV_070 -> java.util.List.of("独立落地倒 V：按当前模型，导线顶点约 5.96 m、单臂 36°、末端近地", "NEC-2：7.05 MHz 74.0+j69.0 Ω、SWR 3.12；最大 0.60 dBi@90°", "建议用 AT-100 匹配；直接右键地面放置，不需要支架");
			case HF_FD_3B -> java.util.List.of("40/20/10 m 三波段扇形偶极，真实两端子共馈（含互耦）", "NEC-2：7.05/14.2/28.5 MHz 为 1.23 / 2.00 / 1.68；最大 7.51/8.04/11.54 dBi", "10 m 段较窄：28.0/29.7 MHz SWR≈4.1/4.3，建议 AT-100；安装：右键支架");
			case HF_EF_100 -> java.util.List.of("20.2 m 端馈半波，49:1 unun，6 m 高支撑，2 m 垂直地网", "NEC-2（49:1 后）：7.05 MHz 1.38、14.1 2.74、21.1 6.03、28.5 6.80", "40/20 m 可直接使用或用 AT-100；10/15 m 需 AT-100；80/30/17/12 m 不可用");
			case HF_LV_070 -> java.util.List.of("2.36 m 加感短垂直 + 顶帽 + 4×2.475 m 地网（按当前外观）", "NEC-2：17.33 µH、Q200 线圈；7.05 MHz 9.16 Ω、SWR 5.46、效率 58.1%、最大 -6.63 dBi@30°", "地面架设，不能装支架；必须用 AT-100 天调匹配");
			case HF_GP_070 -> java.util.List.of("2 m 高馈电、10.4 m 垂直振子、4×10.5 m 全尺寸地网（下倾 9.5°，末端离地 0.27 m）", "NEC-2：7.05 MHz 47.7+j1.4 Ω、SWR 1.06；最大 -0.36 dBi@25°；7.0–7.3 MHz SWR 1.10–1.65", "GP144 式静态底座/2 m 桅杆 + HamRadio 式 BER 振子/地网；直接落地，不能装支架");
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
						? "已架设 A-IV-070 独立落地倒 V 桅杆；导线顶点约 5.96 m，可直接接同轴"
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
