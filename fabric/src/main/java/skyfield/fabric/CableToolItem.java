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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Cable tool. Holding it highlights power, coax, audio and control links.
 * Right-click shows the aimed cable's label, Alt+right-click opens the label editor,
 * and Shift+right-click cuts that specific link and drops its matching cable reel.
 */
public final class CableToolItem extends Item {
	enum Kind { POWER, COAX, AUDIO, CONTROL_RC, CONTROL_BEACON }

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
			serverPlayer.sendOverlayMessage(Component.literal(best.label.isEmpty()
				? best.typeLabel() + "标签：（无）" : best.typeLabel() + "标签：" + best.label));
			return InteractionResult.SUCCESS;
		}
		switch (best.kind) {
			case POWER -> {
				if (level.getBlockEntity(best.source) instanceof PowerAdapterBlockEntity adapter
					&& adapter.removeLink(best.target, level, best.point)) {
					serverPlayer.sendOverlayMessage(Component.literal("已剪断电源线并回收线盘"));
				}
			}
			case COAX -> {
				if (radioAt(level, best.source) instanceof TransceiverBlockEntity radio) {
					if (radio.removeAntenna(level, best.point)) {
						serverPlayer.sendOverlayMessage(Component.literal("已剪断同轴馈线并回收线材"));
					}
				} else if (level.getBlockEntity(best.source) instanceof NetworkServerBlockEntity ns
					&& ns.removeAntenna(level, best.point)) {
					serverPlayer.sendOverlayMessage(Component.literal("已剪断同轴馈线并回收线材"));
				}
			}
			case AUDIO -> {
				if (radioAt(level, best.source) instanceof TransceiverBlockEntity radio
					&& radio.removeAudioSource(level, best.point)) {
					serverPlayer.sendOverlayMessage(Component.literal("已剪断音频线并回收线材"));
				}
			}
			case CONTROL_RC -> {
				if (radioAt(level, best.source) instanceof TransceiverBlockEntity radio
					&& radio.removeControlCable(level, best.point)) {
					serverPlayer.sendOverlayMessage(Component.literal("已剪断 RC-100 控制线并回收线材"));
				}
			}
			case CONTROL_BEACON -> {
				if (radioAt(level, best.source) instanceof TransceiverBlockEntity radio
					&& radio.removeKeyerCable(level, best.point)) {
					serverPlayer.sendOverlayMessage(Component.literal("已剪断信标控制线并回收线材，信标已停止键控链路"));
				}
			}
		}
		return InteractionResult.SUCCESS;
	}

	private static TransceiverBlockEntity radioAt(Level level, BlockPos pos) {
		return level.getBlockEntity(pos) instanceof TransceiverBlockEntity radio ? radio : null;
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
				best = nearer(best, pick(Kind.POWER, adapterPos, link.target(), eye, look, reach,
					link.meters(), link.label(), start));
			}
		}
		for (BlockPos radioPos : CoaxLinkIndex.radios(level)) {
			if (!(level.getBlockEntity(radioPos) instanceof TransceiverBlockEntity radio)) {
				continue;
			}
			Vec3 start = Vec3.atCenterOf(radioPos);
			if (radio.antennaPos != null) {
				best = nearer(best, pick(Kind.COAX, radioPos, radio.antennaPos, eye, look, reach,
					radio.coaxMeters, radio.coaxLabel, start));
			}
			if (radio.audioSourcePos != null) {
				best = nearer(best, pick(Kind.AUDIO, radioPos, radio.audioSourcePos, eye, look, reach,
					radio.audioCableMeters, radio.audioCableLabel, start));
			}
			if (radio.controlUnitPos != null && level.hasChunkAt(radio.controlUnitPos)
				&& level.getBlockEntity(radio.controlUnitPos) instanceof RepeaterControllerBlockEntity) {
				best = nearer(best, pick(Kind.CONTROL_RC, radioPos, radio.controlUnitPos, eye, look, reach,
					radio.controlCableMeters, radio.controlCableLabel, start));
			}
			if (radio.keyerPos != null && level.hasChunkAt(radio.keyerPos)
				&& level.getBlockEntity(radio.keyerPos) instanceof CwBeaconBlockEntity) {
				best = nearer(best, pick(Kind.CONTROL_BEACON, radioPos, radio.keyerPos, eye, look, reach,
					radio.keyerCableMeters, radio.keyerCableLabel, start));
			}
		}
		for (BlockPos serverPos : NetworkServerIndex.servers(level)) {
			if (!(level.getBlockEntity(serverPos) instanceof NetworkServerBlockEntity ns) || ns.antennaPos == null) {
				continue;
			}
			best = nearer(best, pick(Kind.COAX, serverPos, ns.antennaPos, eye, look, reach,
				ns.coaxMeters, ns.coaxLabel, Vec3.atCenterOf(serverPos)));
		}
		return best;
	}

	private static Hit pick(Kind kind, BlockPos source, BlockPos target, Vec3 eye, Vec3 look, double reach,
			int meters, String label, Vec3 start) {
		Vec3 end = Vec3.atCenterOf(target);
		Closest closest = closestOnRayAndSegment(eye, look, start, end);
		if (closest.distance > 0.14 || closest.rayDistance < 0.0 || closest.rayDistance > reach) {
			return null;
		}
		return new Hit(kind, source, target, closest.point, closest.rayDistance, Math.max(2, meters),
			label == null ? "" : label);
	}

	private static Hit nearer(Hit best, Hit candidate) {
		if (candidate == null) return best;
		return (best == null || candidate.rayDistance < best.rayDistance) ? candidate : best;
	}

	static LabelTarget findLabelTarget(Player player, Level level) {
		Hit hit = findAimedLink(player, level);
		if (hit == null) {
			return null;
		}
		String type = switch (hit.kind) {
			case POWER -> "power";
			case COAX -> "coax";
			case AUDIO -> "audio";
			case CONTROL_RC -> "control_rc";
			case CONTROL_BEACON -> "control_beacon";
		};
		return new LabelTarget(type, hit.source, hit.target, hit.label);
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

	record Hit(Kind kind, BlockPos source, BlockPos target, Vec3 point, double rayDistance, int meters, String label) {
		String typeLabel() {
			return switch (kind) {
				case POWER -> "电源线";
				case COAX -> "同轴馈线";
				case AUDIO -> "音频线";
				case CONTROL_RC -> "RC-100 控制线";
				case CONTROL_BEACON -> "信标控制线";
			};
		}
	}
}
