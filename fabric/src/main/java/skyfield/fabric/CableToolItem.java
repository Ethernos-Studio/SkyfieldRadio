package skyfield.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Cable tool. Holding it shows the invisible power links as white lines.
 * Shift+right-click while aiming at a line cuts that specific link and drops
 * its matching wire reel at the hit point.
 */
public final class CableToolItem extends Item {
	public CableToolItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		return this.tryCut(player, level);
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		if (context.getPlayer() != null) {
			return this.tryCut(context.getPlayer(), context.getLevel());
		}
		return InteractionResult.PASS;
	}

	InteractionResult tryCut(Player player, Level level) {
		if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
			return InteractionResult.SUCCESS;
		}
		Hit best = findAimedLink(player, level);
		if (best == null) {
			serverPlayer.sendOverlayMessage(Component.literal("没有对准线缆"));
			return InteractionResult.SUCCESS;
		}
		if (!player.isShiftKeyDown()) {
			serverPlayer.sendOverlayMessage(Component.literal(best.label.isEmpty() ? "线缆标签：（无）" : "线缆标签：" + best.label));
			return InteractionResult.SUCCESS;
		}
		if (best.adapter != null) {
			if (best.adapter.removeLink(best.target, level, best.point)) {
				serverPlayer.sendOverlayMessage(Component.literal("已剪断电源线并回收线盘"));
			}
		} else if (best.radio != null) {
			if (best.audio) {
				if (best.radio.removeAudioSource(level, best.point)) {
					serverPlayer.sendOverlayMessage(Component.literal("已剪断音频线并回收线材"));
				}
			} else if (best.radio.removeAntenna(level, best.point)) {
				serverPlayer.sendOverlayMessage(Component.literal("已剪断同轴馈线并回收线材"));
			}
		}
		return InteractionResult.SUCCESS;
	}

	static Hit findAimedLink(Player player, Level level) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F).normalize();
		double reach = Math.max(8.0, player.blockInteractionRange() + 4.0);
		Hit best = null;
		for (BlockPos adapterPos : PowerLinkIndex.adapters(level)) {
			if (!(level.getBlockEntity(adapterPos) instanceof PowerAdapterBlockEntity adapter)) {
				continue;
			}
			Vec3 start = Vec3.atCenterOf(adapterPos);
			for (PowerAdapterBlockEntity.PowerLink link : adapter.links()) {
				Vec3 end = Vec3.atCenterOf(link.target());
				Closest closest = closestOnRayAndSegment(eye, look, start, end);
				if (closest.distance > 0.14 || closest.rayDistance < 0.0 || closest.rayDistance > reach) {
					continue;
				}
				if (best == null || closest.rayDistance < best.rayDistance) {
					best = new Hit(adapter, null, link.target(), closest.point, closest.rayDistance, false, link.label());
				}
			}
		}
		for (BlockPos radioPos : CoaxLinkIndex.radios(level)) {
			if (!(level.getBlockEntity(radioPos) instanceof TransceiverBlockEntity radio) || radio.antennaPos == null) {
				continue;
			}
			Vec3 start = Vec3.atCenterOf(radioPos);
			Vec3 end = Vec3.atCenterOf(radio.antennaPos);
			Closest closest = closestOnRayAndSegment(eye, look, start, end);
			if (closest.distance > 0.14 || closest.rayDistance < 0.0 || closest.rayDistance > reach) {
				continue;
			}
			if (best == null || closest.rayDistance < best.rayDistance) {
				best = new Hit(null, radio, radio.antennaPos, closest.point, closest.rayDistance, false, radio.coaxLabel);
			}
		}
		for (BlockPos radioPos : CoaxLinkIndex.radios(level)) {
			if (!(level.getBlockEntity(radioPos) instanceof TransceiverBlockEntity radio) || radio.audioSourcePos == null) {
				continue;
			}
			Vec3 start = Vec3.atCenterOf(radioPos);
			Vec3 end = Vec3.atCenterOf(radio.audioSourcePos);
			Closest closest = closestOnRayAndSegment(eye, look, start, end);
			if (closest.distance > 0.14 || closest.rayDistance < 0.0 || closest.rayDistance > reach) {
				continue;
			}
			if (best == null || closest.rayDistance < best.rayDistance) {
				best = new Hit(null, radio, radio.audioSourcePos, closest.point, closest.rayDistance, true, radio.audioCableLabel);
			}
		}
		return best;
	}

	static LabelTarget findLabelTarget(Player player, Level level) {
		Hit hit = findAimedLink(player, level);
		if (hit == null) {
			return null;
		}
		if (hit.adapter != null) {
			return new LabelTarget("power", hit.adapter.getBlockPos(), hit.target, hit.label);
		}
		return new LabelTarget(hit.audio ? "audio" : "coax", hit.radio.getBlockPos(), hit.target, hit.label);
	}

	private static Closest closestOnRayAndSegment(Vec3 eye, Vec3 look, Vec3 start, Vec3 end) {
		Vec3 segment = end.subtract(start);
		Vec3 offset = eye.subtract(start);
		double a = look.dot(look);
		double b = look.dot(segment);
		double c = segment.dot(segment);
		double d = look.dot(offset);
		double e = segment.dot(offset);
		double denominator = a * c - b * b;
		double s = 0.0;
		double t = 0.0;
		if (c > 1.0E-9) {
			if (denominator > 1.0E-9) {
				s = (b * e - c * d) / denominator;
				t = Math.clamp((a * e - b * d) / denominator, 0.0, 1.0);
				s = (b * t - d) / a;
			} else {
				t = Math.clamp(e / c, 0.0, 1.0);
				s = 0.0;
			}
		}
		if (s < 0.0) {
			s = 0.0;
			t = c > 1.0E-9 ? Math.clamp(e / c, 0.0, 1.0) : 0.0;
		}
		Vec3 point = start.add(segment.scale(t));
		Vec3 rayPoint = eye.add(look.scale(s));
		return new Closest(s, point, point.distanceTo(rayPoint));
	}

	private record Closest(double rayDistance, Vec3 point, double distance) {
	}

	record LabelTarget(String type, BlockPos source, BlockPos target, String label) {
	}

	record Hit(PowerAdapterBlockEntity adapter, TransceiverBlockEntity radio, BlockPos target, Vec3 point, double rayDistance, boolean audio, String label) {
	}
}
