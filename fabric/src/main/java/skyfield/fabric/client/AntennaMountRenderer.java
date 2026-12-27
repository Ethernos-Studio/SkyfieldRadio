package skyfield.fabric.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer.CrumblingOverlay;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import skyfield.fabric.AntennaKind;
import skyfield.fabric.AntennaMountBlock;
import skyfield.fabric.AntennaMountBlockEntity;

/**
 * Resource-driven BER: every visible part is an editable block model JSON.
 * Indices are registered in each mount blockstate:
 * 1=base, 2=column, 3=head, 4=whip, 5/6/7=three Yagi bare heads.
 */
final class AntennaMountRenderer implements BlockEntityRenderer<AntennaMountBlockEntity, AntennaMountRenderer.State> {
	static final class State extends BlockEntityRenderState {
		AntennaKind antenna;
		dev.groundwave.mount.MountKind kind;
		float yaw, pitch, height, prevYaw, prevPitch, prevHeight, partialTick;
		BlockState mountState;
		BlockPos mountPos;
		int packedLight = 0xF000F0;
	}

	AntennaMountRenderer(BlockEntityRendererProvider.Context context) { }

	@Override public State createRenderState() { return new State(); }

	@Override public void extractRenderState(AntennaMountBlockEntity be, State s, float tickDelta, Vec3 cameraPos, CrumblingOverlay crumbling) {
		BlockEntityRenderer.super.extractRenderState(be, s, tickDelta, cameraPos, crumbling);
		s.antenna = be.antenna(); s.kind = be.kind();
		s.yaw = be.slewer().yaw(); s.pitch = be.slewer().pitch(); s.height = be.slewer().heightMeters();
		s.prevYaw = be.previousYaw(); s.prevPitch = be.previousPitch(); s.prevHeight = be.previousHeight();
		s.partialTick = tickDelta;
		s.mountState = be.getBlockState();
		s.mountPos = be.getBlockPos();
	}

	@Override public boolean shouldRenderOffScreen() { return true; }
	@Override public int getViewDistance() { return 256; }

	@Override public void submit(State s, PoseStack pose, SubmitNodeCollector nodes, CameraRenderState camera) {
		// Server snapshots are 20 Hz and arrive between client ticks; interpolating
		// across untrusted tickDelta causes visible back-and-forth jitter. Use the
		// latest authoritative pose until a client-tick animator is available.
		float yaw = s.yaw;
		float pitch = s.pitch;
		float height = s.height;
		BlockStateModelSet models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
		var clientLevel = Minecraft.getInstance().level;
		if (clientLevel != null && s.mountPos != null) {
			int sky = Math.max(0, clientLevel.getBrightness(LightLayer.SKY, s.mountPos) - clientLevel.getSkyDarken());
			int block = clientLevel.getBrightness(LightLayer.BLOCK, s.mountPos);
			s.packedLight = (block << 4) | (sky << 20);
		}
		boolean small = s.kind == dev.groundwave.mount.MountKind.SMALL_BASE;

		submitIndex(s, models, pose, nodes, 1, s.packedLight);
		if (!small) {
			float scale = s.kind.maxHeightMeters > 0 ? height / (float)s.kind.maxHeightMeters : 0.0f;
			if (scale > 0.001f) {
				pose.pushPose();
				pose.translate(0.0f, 0.42f, 0.0f);
				pose.scale(1.0f, scale, 1.0f);
				submitIndex(s, models, pose, nodes, 2, s.packedLight);
				pose.popPose();
			}
		}

		pose.pushPose();
		pose.translate(0.0f, small ? 0.25f : 0.42f + height, 0.0f);
		// Yaw rotates the whole head assembly around the block centre.
		pose.translate(0.5f, 0.0f, 0.5f);
		pose.mulPose(Axis.YP.rotationDegrees(-yaw));
		pose.translate(-0.5f, 0.0f, -0.5f);
		boolean wholeHeadTilts = s.kind == dev.groundwave.mount.MountKind.TRIPOD_127
			|| s.kind == dev.groundwave.mount.MountKind.TRIPOD_196;
		if (small) {
			submitAntenna(s, models, pose, nodes);
		} else if (wholeHeadTilts) {
			// Camera tripod: the whole head pitches around its axle. After the
			// rotation, offset it back so the bottom-centre mounting point stays
			// on the column (parts are allowed to intersect the column top).
			double rad = Math.toRadians(pitch);
			float axleY = 0.3515625f;
			pose.translate(0.0f, (float)(-axleY * (1.0 - Math.cos(rad))), (float)(axleY * Math.sin(rad)));
			pitchPose(pose, pitch);
			submitIndex(s, models, pose, nodes, 3, s.packedLight);
			submitAntenna(s, models, pose, nodes);
		} else {
			// Bearing / pan base / motor housing only yaws.
			submitIndex(s, models, pose, nodes, 3, s.packedLight);
			pose.pushPose();
			pitchPose(pose, pitch);
			submitIndex(s, models, pose, nodes, 8, s.packedLight);
			submitAntenna(s, models, pose, nodes);
			pose.popPose();
		}
		pose.popPose();
	}

	private static void pitchPose(PoseStack pose, float pitch) {
		// Rotate around the actual axle centre (model Y 5.1..6.15, centre 5.625
		// => 0.3515625 blocks), not around the bottom of the block.
		pose.translate(0.0f, 0.3515625f, 0.5f);
		pose.mulPose(Axis.XP.rotationDegrees(pitch));
		pose.translate(0.0f, -0.3515625f, -0.5f);
	}

	private static void submitAntenna(State s, BlockStateModelSet models, PoseStack pose, SubmitNodeCollector nodes) {
		if (s.antenna == null) return;
		int antennaIndex = switch (s.antenna) {
			case WHIP -> 4;
			case YAGI_U4V7_15 -> 5;
			case YAGI_U5V3_15 -> 6;
			case YAGI_U7V4_15 -> 7;
			case HF_DP_070 -> 9;
			case HF_IV_070 -> 10;
			case HF_FD_3B -> 11;
			case HF_EF_100 -> 12;
			case HF_LV_070 -> 13;
			case HF_GP_070 -> 14;
		};
		pose.pushPose();
		// Our generated head model's antenna seat is at Y=8.5/16=0.53125.
		pose.translate(0.5f, 0.53125f, 0.5f);
		switch (s.antenna) {
			case HF_DP_070 -> pose.scale(16.16f, 1.0f, 1.5f);
			case HF_IV_070 -> pose.scale(16.16f, 16.16f, 16.16f);
			case HF_FD_3B -> pose.scale(16.38f, 16.38f, 16.38f);
			case HF_EF_100 -> pose.scale(33.15f, 1.0f, 1.5f);
			case HF_LV_070 -> pose.scale(3.3f, 2.5f, 3.3f);
			case HF_GP_070 -> pose.scale(16.0f, 16.0f, 16.0f);
			default -> { }
		}
		submitIndex(s, models, pose, nodes, antennaIndex, s.packedLight);
		pose.popPose();
	}

	private static void submitIndex(State s, BlockStateModelSet models, PoseStack pose, SubmitNodeCollector nodes, int index, int light) {
		BlockState state = s.mountState.setValue(AntennaMountBlock.MODEL_INDEX, index);
		BlockStateModel model = models.get(state);
		List<BlockStateModelPart> parts = new ArrayList<>();
		model.collectParts(RandomSource.create(42L), parts);
		if (parts.isEmpty()) return;
		nodes.submitBlockModel(pose, RenderTypes.entityCutout(TextureAtlas.LOCATION_BLOCKS), parts, new int[]{-1, -1, -1, -1}, light, OverlayTexture.NO_OVERLAY, 0);
	}
}

