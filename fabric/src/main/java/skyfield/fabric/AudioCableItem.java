package skyfield.fabric;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/** Fixed-length 3.5 mm-style audio cable: first right-click a transceiver, then the voice console. */
public final class AudioCableItem extends Item {
	private static final Map<UUID, Pending> SELECTED = new HashMap<>();
	private final int meters;

	public AudioCableItem(Properties properties, int meters) {
		super(properties);
		this.meters = meters;
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		if (context.getPlayer() == null) {
			return InteractionResult.PASS;
		}
		return useOnBlock(context.getPlayer(), context.getLevel(), context.getClickedPos(), context.getItemInHand());
	}

	static InteractionResult useOnBlock(Player player, Level level, BlockPos clicked, ItemStack stack) {
		if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer) || !(level instanceof ServerLevel serverLevel)) {
			return InteractionResult.SUCCESS;
		}
		if (!(stack.getItem() instanceof AudioCableItem wire)) {
			return InteractionResult.PASS;
		}
		if (serverLevel.getBlockEntity(clicked) instanceof TransceiverBlockEntity radio) {
			if (radio.hasAudioSource()) {
				serverPlayer.sendOverlayMessage(Component.literal("该收发信机已经连接了音频线"));
			} else {
				SELECTED.put(serverPlayer.getUUID(), new Pending(clicked.immutable(), wire.meters));
				serverPlayer.sendOverlayMessage(Component.literal("已选择收发信机（" + wire.meters + " 米音频线）；右键 AVC-100 或 RC-100 完成连接"));
			}
			return InteractionResult.SUCCESS;
		}
		if (!(serverLevel.getBlockEntity(clicked) instanceof AudioConsoleBlockEntity)
			&& !(serverLevel.getBlockEntity(clicked) instanceof RepeaterControllerBlockEntity)) {
			return InteractionResult.SUCCESS;
		}
		Pending pending = SELECTED.get(serverPlayer.getUUID());
		if (pending == null) {
			serverPlayer.sendOverlayMessage(Component.literal("先用音频线右键收发信机选择端点"));
			return InteractionResult.SUCCESS;
		}
		if (wire.meters != pending.meters) {
			serverPlayer.sendOverlayMessage(Component.literal("请继续使用刚才那一卷 " + pending.meters + " 米音频线"));
			return InteractionResult.SUCCESS;
		}
		if (!(serverLevel.getBlockEntity(pending.transceiver) instanceof TransceiverBlockEntity radio)) {
			SELECTED.remove(serverPlayer.getUUID());
			serverPlayer.sendOverlayMessage(Component.literal("所选收发信机已不存在"));
			return InteractionResult.SUCCESS;
		}
		double distance = Math.sqrt(pending.transceiver.distSqr(clicked));
		if (distance > pending.meters + 1.0E-6) {
			serverPlayer.sendOverlayMessage(Component.literal(String.format(java.util.Locale.ROOT,
				"音频线太短：需要 %.1f 米，这是 %d 米线", distance, pending.meters)));
			return InteractionResult.SUCCESS;
		}
		if (radio.connectAudioSource(clicked, pending.meters)) {
			SELECTED.remove(serverPlayer.getUUID());
			stack.shrink(1);
			if (serverLevel.getBlockEntity(clicked) instanceof RepeaterControllerBlockEntity) {
				radio.setMicrophoneEnabled(false);
				radio.clearAudioBuffer();
			}
			serverPlayer.sendOverlayMessage(Component.literal("已连接 " + pending.meters + " 米音频线"));
		}
		return InteractionResult.SUCCESS;
	}

	private record Pending(BlockPos transceiver, int meters) {
	}
}
