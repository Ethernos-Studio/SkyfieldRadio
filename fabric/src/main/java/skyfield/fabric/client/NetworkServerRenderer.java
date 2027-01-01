package skyfield.fabric.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer.CrumblingOverlay;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import skyfield.fabric.CableColors;
import skyfield.fabric.NetworkServerBlockEntity;
import skyfield.fabric.SkyfieldMod;

/** Draws the network server's coax feedline only while holding the Line Tracer (cable tool). */
final class NetworkServerRenderer implements BlockEntityRenderer<NetworkServerBlockEntity, NetworkServerRenderer.State> {
	NetworkServerRenderer(BlockEntityRendererProvider.Context context) {
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(NetworkServerBlockEntity be, State state, float tickDelta, Vec3 cameraPos,
			CrumblingOverlay crumbling) {
		BlockEntityRenderer.super.extractRenderState(be, state, tickDelta, cameraPos, crumbling);
		state.pos = be.getBlockPos();
		state.antennaPos = be.antennaPos;
		state.coaxMeters = be.coaxMeters;
		state.cameraPos = cameraPos;
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector nodes, CameraRenderState camera) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || state.antennaPos == null) return;
		boolean holding = mc.player.getMainHandItem().getItem() == SkyfieldMod.CABLE_TOOL_ITEM
			|| mc.player.getOffhandItem().getItem() == SkyfieldMod.CABLE_TOOL_ITEM;
		if (!holding) return;
		Vec3 blockOrigin = Vec3.atLowerCornerOf(state.pos);
		Vec3 cameraLocal = state.cameraPos.subtract(blockOrigin);
		int color = CableColors.lineColor(CableColors.Type.COAX, state.coaxMeters);
		nodes.submitCustomGeometry(pose, RenderTypes.debugQuads(), (matrix, vertices) -> {
			Vec3 start = new Vec3(0.5, 0.35, 0.5);
			Vec3 end = Vec3.atCenterOf(state.antennaPos).subtract(blockOrigin);
			Vec3 delta = end.subtract(start);
			double length = delta.length();
			if (length < 0.05) return;
			Vec3 mid = start.add(end).scale(0.5);
			Vec3 side = delta.cross(cameraLocal.subtract(mid));
			if (side.lengthSqr() < 1.0E-6) side = new Vec3(0.0, 1.0, 0.0);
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

	static final class State extends BlockEntityRenderState {
		BlockPos pos = BlockPos.ZERO;
		BlockPos antennaPos;
		int coaxMeters;
		Vec3 cameraPos = Vec3.ZERO;
	}
}
