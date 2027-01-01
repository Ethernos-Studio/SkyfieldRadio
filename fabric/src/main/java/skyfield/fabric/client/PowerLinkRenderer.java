package skyfield.fabric.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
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
import skyfield.fabric.PowerAdapterBlockEntity;
import skyfield.fabric.CableColors;
import skyfield.fabric.SkyfieldMod;
import skyfield.fabric.TransceiverBlockEntity;

/**
 * Invisible-by-default endpoint links. Only while the player holds the Line
 * Tracer does the adapter draw white world-space ribbons to its linked
 * transceivers.
 */
final class PowerLinkRenderer implements BlockEntityRenderer<PowerAdapterBlockEntity, PowerLinkRenderer.State> {
	PowerLinkRenderer(BlockEntityRendererProvider.Context context) {
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(PowerAdapterBlockEntity adapter, State state, float tickDelta, Vec3 cameraPos, CrumblingOverlay crumbling) {
		BlockEntityRenderer.super.extractRenderState(adapter, state, tickDelta, cameraPos, crumbling);
		state.links = adapter.links();
		state.adapterPos = adapter.getBlockPos();
		state.cameraPos = cameraPos;
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector nodes, CameraRenderState camera) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || state.links.isEmpty()) {
			return;
		}
		boolean holding = minecraft.player.getMainHandItem().getItem() == SkyfieldMod.CABLE_TOOL_ITEM
			|| minecraft.player.getOffhandItem().getItem() == SkyfieldMod.CABLE_TOOL_ITEM;
		if (!holding) {
			return;
		}
		Vec3 blockOrigin = Vec3.atLowerCornerOf(state.adapterPos);
		Vec3 cameraLocal = state.cameraPos.subtract(blockOrigin);
		nodes.submitCustomGeometry(pose, RenderTypes.debugQuads(), (matrix, vertices) -> {
			for (PowerAdapterBlockEntity.PowerLink link : state.links) {
				BlockPos target = link.target();
				if (minecraft.level == null || !(minecraft.level.getBlockEntity(target) instanceof TransceiverBlockEntity)
						&& !(minecraft.level.getBlockEntity(target) instanceof skyfield.fabric.NetworkServerBlockEntity)) {
					continue;
				}
				Vec3 start = new Vec3(0.5, 0.5, 0.5);
				Vec3 end = Vec3.atCenterOf(target).subtract(blockOrigin);
				Vec3 delta = end.subtract(start);
				int color = CableColors.lineColor(CableColors.Type.POWER, link.meters());
				double length = delta.length();
				if (length < 0.05) {
					continue;
				}
				Vec3 mid = start.add(end).scale(0.5);
				Vec3 side = delta.cross(cameraLocal.subtract(mid));
				if (side.lengthSqr() < 1.0E-6) {
					side = new Vec3(0.0, 1.0, 0.0);
				}
				side = side.normalize().scale(Math.max(0.012, length * 0.0008));
				Vec3 a = start.add(side);
				Vec3 b = start.subtract(side);
				Vec3 c = end.subtract(side);
				Vec3 d = end.add(side);
				vertex(vertices, matrix, a, color);
				vertex(vertices, matrix, b, color);
				vertex(vertices, matrix, c, color);
				vertex(vertices, matrix, d, color);
			}
		});
	}

	private static void vertex(VertexConsumer vertices, PoseStack.Pose matrix, Vec3 point, int color) {
		vertices.addVertex(matrix, (float)point.x, (float)point.y, (float)point.z).setColor(color);
	}

	static final class State extends BlockEntityRenderState {
		List<PowerAdapterBlockEntity.PowerLink> links = List.of();
		BlockPos adapterPos = BlockPos.ZERO;
		Vec3 cameraPos = Vec3.ZERO;
	}
}
