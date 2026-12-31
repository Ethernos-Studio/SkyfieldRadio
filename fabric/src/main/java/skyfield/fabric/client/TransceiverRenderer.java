package skyfield.fabric.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer.CrumblingOverlay;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.Direction;
import skyfield.fabric.TransceiverBlock;
import skyfield.fabric.TransceiverBlockEntity;
import skyfield.fabric.AntennaBlockEntity;
import skyfield.fabric.AudioConsoleBlockEntity;
import skyfield.fabric.CableColors;
import skyfield.fabric.SkyfieldMod;
import skyfield.rig.Mode;

/**
 * World-space LCD readout: the LCD texture stays dark; two text lines are drawn
 * over the LCD front face only while the transceiver has energy. The F1-111
 * LCD is at Y 4.4..8.2, while the authored F3-151/F3-151E models place it at
 * Y 2.4..6.2 (same X range and front Z).
 */
final class TransceiverRenderer implements BlockEntityRenderer<TransceiverBlockEntity, TransceiverRenderer.State> {
	private static final float LCD_LEFT = 4.6F / 16.0F;
	private static final float LCD_RIGHT = 11.6F / 16.0F;
	private static final float LCD_TOP = 8.2F / 16.0F;
	private static final float LCD_BOTTOM = 4.4F / 16.0F;
	private static final float LCD_Z = 1.05F / 16.0F - 0.002F;
	private static final int FULL_BRIGHT = 0xF000F0;
	private static final int LINE_ONE_COLOR = 0xFF7FE8C8;
	private static final int LINE_TWO_COLOR = 0xFFEAF4EB;

	TransceiverRenderer(BlockEntityRendererProvider.Context context) {
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(TransceiverBlockEntity station, State state, float tickDelta, Vec3 cameraPos, CrumblingOverlay crumbling) {
		BlockEntityRenderer.super.extractRenderState(station, state, tickDelta, cameraPos, crumbling);
		state.frequencyHz = station.frequencyHz;
		state.powerWatts = station.powerWatts();
		state.mode = station.mode;
		state.energy = station.energyStorage.amount;
		boolean f3 = station.getBlockState().getBlock() == SkyfieldMod.F3_151
			|| station.getBlockState().getBlock() == SkyfieldMod.F3_151_E;
		state.lcdTop = (f3 ? 6.2F : 8.2F) / 16.0F;
		state.lcdBottom = (f3 ? 2.4F : 4.4F) / 16.0F;
		state.lcdLeft = LCD_LEFT;
		state.lcdRight = LCD_RIGHT;
		state.lcdZ = LCD_Z;
		if (station.getBlockState().getBlock() == SkyfieldMod.F4_150) {
			state.lcdLeft = 5.35F / 16.0F; state.lcdRight = 10.25F / 16.0F;
			state.lcdBottom = 5.2F / 16.0F; state.lcdTop = 7.3F / 16.0F;
			state.lcdZ = 4.72F / 16.0F - 0.002F;
		} else if (station.getBlockState().getBlock() == SkyfieldMod.F4_112) {
			state.lcdLeft = 6.4F / 16.0F; state.lcdRight = 12.4F / 16.0F;
			state.lcdBottom = 4.95F / 16.0F; state.lcdTop = 7.35F / 16.0F;
			state.lcdZ = 4.22F / 16.0F - 0.002F;
		}
		state.facing = station.getBlockState().getValue(TransceiverBlock.FACING);
		state.antennaPos = station.antennaPos;
		state.coaxMeters = station.coaxMeters;
		state.audioSourcePos = station.audioSourcePos;
		state.audioCableMeters = station.audioCableMeters;
		state.controlUnitPos = station.controlUnitPos;
		state.controlCableMeters = station.controlCableMeters;
		state.keyerPos = station.keyerPos;
		state.keyerCableMeters = station.keyerCableMeters;
		state.stationPos = station.getBlockPos();
		state.cameraPos = cameraPos;
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector nodes, CameraRenderState camera) {
		Minecraft minecraft = Minecraft.getInstance();
		boolean holding = minecraft.player != null
			&& (minecraft.player.getMainHandItem().getItem() == SkyfieldMod.CABLE_TOOL_ITEM
			|| minecraft.player.getOffhandItem().getItem() == SkyfieldMod.CABLE_TOOL_ITEM);
		if (holding && minecraft.level != null) {
			if (state.antennaPos != null && minecraft.level.getBlockEntity(state.antennaPos) instanceof skyfield.fabric.AntennaEndpoint) {
				this.drawLinkLine(state, pose, nodes, state.antennaPos,
					CableColors.lineColor(CableColors.Type.COAX, state.coaxMeters));
			}
			if (state.audioSourcePos != null && (minecraft.level.getBlockEntity(state.audioSourcePos) instanceof AudioConsoleBlockEntity
				|| minecraft.level.getBlockEntity(state.audioSourcePos) instanceof skyfield.fabric.RepeaterControllerBlockEntity)) {
				this.drawLinkLine(state, pose, nodes, state.audioSourcePos,
					CableColors.lineColor(CableColors.Type.AUDIO, state.audioCableMeters));
			}
			if (state.controlUnitPos != null && minecraft.level.getBlockEntity(state.controlUnitPos) instanceof skyfield.fabric.RepeaterControllerBlockEntity) {
				this.drawLinkLine(state, pose, nodes, state.controlUnitPos,
					CableColors.lineColor(CableColors.Type.CONTROL, state.controlCableMeters));
			}
			if (state.keyerPos != null && minecraft.level.getBlockEntity(state.keyerPos) instanceof skyfield.fabric.CwBeaconBlockEntity) {
				this.drawLinkLine(state, pose, nodes, state.keyerPos,
					CableColors.lineColor(CableColors.Type.CONTROL, state.keyerCableMeters));
			}
		}
		if (state.energy <= 0L) {
			return;
		}
		Font font = minecraft.font;
		String lineOne = String.format(Locale.ROOT, "%03d.%03d.%03d MHz",
			state.frequencyHz / 1_000_000L, (state.frequencyHz / 1_000L) % 1_000L, state.frequencyHz % 1_000L);
		String lineTwo = state.mode.name() + " " + Math.round(state.powerWatts) + "W";
		float textWidth = Math.max(font.width(lineOne), font.width(lineTwo));
		float maxWidth = (state.lcdRight - state.lcdLeft) * 0.86F;
		float scale = Math.min(maxWidth / Math.max(1, textWidth), (state.lcdTop - state.lcdBottom) * 0.42F / font.lineHeight);

		pose.pushPose();
		float yRot = switch (state.facing) {
			case EAST -> 90.0F;
			case SOUTH -> 180.0F;
			case WEST -> 270.0F;
			default -> 0.0F;
		};
		pose.translate(0.5F, 0.0F, 0.5F);
		// Blockstate y rotations use the opposite sign from JOML's right-handed
		// Axis.YP rotation; matching the furnace/sign convention needs -yRot.
		pose.mulPose(Axis.YP.rotationDegrees(-yRot));
		pose.translate(-0.5F, 0.0F, -0.5F);
		pose.translate((state.lcdLeft + state.lcdRight) / 2.0F, (state.lcdTop + state.lcdBottom) / 2.0F + font.lineHeight * scale, state.lcdZ);
		// The model front faces north (-Z). Rotate 180° so text faces north and
		// flip Y because font coordinates grow downward while world Y grows up.
		pose.mulPose(Axis.YP.rotationDegrees(180.0F));
		pose.scale(scale, -scale, scale);
		this.submitLine(nodes, pose, font, lineOne, 0, LINE_ONE_COLOR);
		this.submitLine(nodes, pose, font, lineTwo, font.lineHeight, LINE_TWO_COLOR);
		pose.popPose();
	}

	private void drawLinkLine(State state, PoseStack pose, SubmitNodeCollector nodes, BlockPos target, int color) {
		Vec3 blockOrigin = Vec3.atLowerCornerOf(state.stationPos);
		Vec3 cameraLocal = state.cameraPos.subtract(blockOrigin);
		nodes.submitCustomGeometry(pose, RenderTypes.debugQuads(), (matrix, vertices) -> {
			Vec3 start = new Vec3(0.5, 0.5, 0.5);
			Vec3 end = Vec3.atCenterOf(target).subtract(blockOrigin);
			Vec3 delta = end.subtract(start);
			double length = delta.length();
			if (length < 0.05) {
				return;
			}
			Vec3 mid = start.add(end).scale(0.5);
			Vec3 side = delta.cross(cameraLocal.subtract(mid));
			if (side.lengthSqr() < 1.0E-6) {
				side = new Vec3(0.0, 1.0, 0.0);
			}
			side = side.normalize().scale(Math.max(0.012, length * 0.0008));
			vertex(vertices, matrix, start.add(side), color);
			vertex(vertices, matrix, start.subtract(side), color);
			vertex(vertices, matrix, end.subtract(side), color);
			vertex(vertices, matrix, end.add(side), color);
		});
	}

	private static void vertex(VertexConsumer vertices, PoseStack.Pose matrix, Vec3 point, int color) {
		vertices.addVertex(matrix, (float)point.x, (float)point.y, (float)point.z).setColor(color);
	}

	private void submitLine(SubmitNodeCollector nodes, PoseStack pose, Font font, String text, int y, int color) {
		FormattedCharSequence sequence = Component.literal(text).getVisualOrderText();
		pose.pushPose();
		pose.translate(-font.width(text) / 2.0F, y, 0.0F);
		nodes.submitText(pose, 0.0F, 0.0F, sequence, false, Font.DisplayMode.POLYGON_OFFSET, FULL_BRIGHT, color, 0, 0);
		pose.popPose();
	}

	static final class State extends BlockEntityRenderState {
		long frequencyHz;
		double powerWatts;
		Mode mode = Mode.FM;
		long energy;
		float lcdTop = 8.2F / 16.0F;
		float lcdBottom = 4.4F / 16.0F;
		float lcdLeft = LCD_LEFT, lcdRight = LCD_RIGHT, lcdZ = LCD_Z;
		Direction facing = Direction.NORTH;
		BlockPos antennaPos;
		int coaxMeters;
		BlockPos audioSourcePos;
		int audioCableMeters;
		BlockPos controlUnitPos;
		int controlCableMeters;
		BlockPos keyerPos;
		int keyerCableMeters;
		BlockPos stationPos = BlockPos.ZERO;
		Vec3 cameraPos = Vec3.ZERO;
	}
}
