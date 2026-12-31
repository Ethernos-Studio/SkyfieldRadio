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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import skyfield.fabric.AntennaBlockEntity;
import skyfield.fabric.SkyfieldMod;
import skyfield.fabric.TallAntennaBlock;

/**
 * Block entity renderer for ANTENNA_ENTITY. Draws AGP-144 and AGP-185 (from its
 * bottom LOWER cell only) with the live droop-angle programmatic model; for the
 * whip and Yagi antennas sharing the entity type it renders their static block
 * model exactly as vanilla would.
 */
final class GpAntennaRenderer implements BlockEntityRenderer<AntennaBlockEntity, GpAntennaRenderer.State> {
	GpAntennaRenderer(BlockEntityRendererProvider.Context context) { }

	static final class State extends BlockEntityRenderState {
		BlockState blockState;
		BlockPos pos;
		double droopDeg = 45.0;
		int packedLight = 0xF000F0;
	}

	@Override public State createRenderState() { return new State(); }

	@Override
	public void extractRenderState(AntennaBlockEntity be, State s, float tickDelta, Vec3 cameraPos, CrumblingOverlay crumbling) {
		BlockEntityRenderer.super.extractRenderState(be, s, tickDelta, cameraPos, crumbling);
		s.blockState = be.getBlockState();
		s.pos = be.getBlockPos();
		s.droopDeg = be.gpDroopDeg();
		if (Minecraft.getInstance().level != null && s.pos != null) {
			int sky = Math.max(0, Minecraft.getInstance().level.getBrightness(LightLayer.SKY, s.pos) - Minecraft.getInstance().level.getSkyDarken());
			int block = Minecraft.getInstance().level.getBrightness(LightLayer.BLOCK, s.pos);
			s.packedLight = (block << 4) | (sky << 20);
		}
	}

	@Override
	public void submit(State s, PoseStack pose, SubmitNodeCollector nodes, CameraRenderState camera) {
		if (s.blockState == null) return;
		if (s.blockState.getBlock() == SkyfieldMod.AGP_144) {
			pose.pushPose();
			pose.translate(0.5f, 0.0f, 0.5f);
			GpProgrammaticRenderer.submit(pose, nodes, true, s.droopDeg, s.packedLight);
			pose.popPose();
			return;
		}
		if (s.blockState.getBlock() == SkyfieldMod.AGP_185) {
			if (s.blockState.getValue(TallAntennaBlock.PART) != TallAntennaBlock.Part.LOWER) return;
			pose.pushPose();
			pose.translate(0.5f, 0.0f, 0.5f);
			GpProgrammaticRenderer.submit(pose, nodes, false, s.droopDeg, s.packedLight);
			pose.popPose();
			return;
		}
		// Fallback for A-I-0487 whip and Yagi antennas sharing ANTENNA_ENTITY.
		BlockStateModelSet models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
		BlockStateModel model = models.get(s.blockState);
		List<BlockStateModelPart> parts = new ArrayList<>();
		model.collectParts(RandomSource.create(42L), parts);
		if (parts.isEmpty()) return;
		nodes.submitBlockModel(pose, RenderTypes.entityCutout(TextureAtlas.LOCATION_BLOCKS), parts,
			new int[]{-1, -1, -1, -1}, s.packedLight, OverlayTexture.NO_OVERLAY, 0);
	}
}
