package skyfield.fabric.client;

import com.mojang.blaze3d.vertex.PoseStack;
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
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import skyfield.fabric.AntennaKind;
import skyfield.fabric.AntennaMountBlock;
import skyfield.fabric.GroundHfAntennaBlockEntity;
import skyfield.fabric.SkyfieldMod;

/** Renders directly-placed HF ground antennas using the shared physical-scale bare models. */
final class GroundHfAntennaRenderer implements BlockEntityRenderer<GroundHfAntennaBlockEntity, GroundHfAntennaRenderer.State> {
	GroundHfAntennaRenderer(BlockEntityRendererProvider.Context context) { }

	static final class State extends BlockEntityRenderState {
		AntennaKind kind = AntennaKind.HF_LV_070;
		double armAngleDeg = GroundHfAntennaBlockEntity.DEFAULT_IV_ANGLE_DEG;
		double gpDroopDeg = 9.5;
		double yawDeg = 0.0;
		BlockPos pos;
		int packedLight = 0xF000F0;
	}

	@Override public State createRenderState() { return new State(); }

	@Override
	public void extractRenderState(GroundHfAntennaBlockEntity be, State s, float tickDelta, Vec3 cameraPos, CrumblingOverlay crumbling) {
		BlockEntityRenderer.super.extractRenderState(be, s, tickDelta, cameraPos, crumbling);
		s.kind = be.kind();
		s.armAngleDeg = be.armAngleDeg();
		s.gpDroopDeg = be.gpDroopDeg();
		s.yawDeg = be.yawDeg();
		s.pos = be.getBlockPos();
		if (Minecraft.getInstance().level != null) {
			int sky = Math.max(0, Minecraft.getInstance().level.getBrightness(LightLayer.SKY, s.pos) - Minecraft.getInstance().level.getSkyDarken());
			int block = Minecraft.getInstance().level.getBrightness(LightLayer.BLOCK, s.pos);
			s.packedLight = (block << 4) | (sky << 20);
		}
	}

	@Override
	public void submit(State s, PoseStack pose, SubmitNodeCollector nodes, CameraRenderState camera) {
		if (s.kind == AntennaKind.HF_IV_070) {
			// Programmatic inverted V: arm angle and azimuth come from the block entity.
			pose.pushPose();
			pose.translate(0.5f, 0.0f, 0.5f);
			IvProgrammaticRenderer.submit(pose, nodes, s.armAngleDeg, s.yawDeg, s.packedLight);
			pose.popPose();
			return;
		}
		if (s.kind == AntennaKind.HF_GP_070) {
			// Programmatic full-size GP: hub/radiator rise with radial droop so tips never enter ground.
			pose.pushPose();
			pose.translate(0.5f, 0.0f, 0.5f);
			HfGpProgrammaticRenderer.submit(pose, nodes, s.gpDroopDeg, s.packedLight);
			pose.popPose();
			return;
		}
		BlockStateModelSet models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
		int index = switch (s.kind) {
			case HF_GP_070 -> 14;
			case HF_LV_070 -> 13;
			case HF_EF_100 -> 12;
			case HF_IV_070 -> 10;
			default -> 12;
		};
		var state = SkyfieldMod.ANTENNA_MOUNT_1M.defaultBlockState().setValue(AntennaMountBlock.MODEL_INDEX, index);
		BlockStateModel model = models.get(state);
		List<BlockStateModelPart> parts = new ArrayList<>();
		model.collectParts(RandomSource.create(42L), parts);
		if (parts.isEmpty()) return;
		pose.pushPose();
		pose.translate(0.5f, 0.0f, 0.5f);
		switch (s.kind) {
			case HF_GP_070 -> pose.scale(16.0f, 16.0f, 16.0f);
			case HF_LV_070 -> pose.scale(3.3f, 2.5f, 3.3f);
			// Local x is compressed (20.2m wire in 9.75 units); y/z are authored in metres.
			case HF_EF_100 -> pose.scale(33.15f, 16.0f, 16.0f);
			case HF_IV_070 -> pose.scale(16.16f, 16.16f, 16.16f);
			default -> { }
		}
		nodes.submitBlockModel(pose, RenderTypes.entityCutout(TextureAtlas.LOCATION_BLOCKS), parts,
			new int[]{-1, -1, -1, -1}, s.packedLight, OverlayTexture.NO_OVERLAY, 0);
		pose.popPose();
	}
}
