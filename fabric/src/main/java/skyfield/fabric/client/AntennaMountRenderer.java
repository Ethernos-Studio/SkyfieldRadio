package skyfield.fabric.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer.CrumblingOverlay;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import skyfield.fabric.AntennaKind;
import skyfield.fabric.AntennaMountBlockEntity;

/** Procedural BER model for mounts and installed antennas. */
final class AntennaMountRenderer implements BlockEntityRenderer<AntennaMountBlockEntity, AntennaMountRenderer.State> {
	static final class State extends BlockEntityRenderState {
		float yaw, pitch, height, prevYaw, prevPitch, prevHeight;
		float partialTick;
		AntennaKind antenna;
		dev.groundwave.mount.MountKind kind;
	}

	AntennaMountRenderer(BlockEntityRendererProvider.Context context) { }

	@Override public State createRenderState() { return new State(); }
	@Override public void extractRenderState(AntennaMountBlockEntity be, State s, float tickDelta, Vec3 cameraPos, CrumblingOverlay crumbling) {
		BlockEntityRenderer.super.extractRenderState(be, s, tickDelta, cameraPos, crumbling);
		s.yaw = be.slewer().yaw(); s.pitch = be.slewer().pitch(); s.height = be.slewer().heightMeters();
		s.prevYaw = be.previousYaw(); s.prevPitch = be.previousPitch(); s.prevHeight = be.previousHeight();
		s.antenna = be.antenna(); s.kind = be.kind();
		s.partialTick = tickDelta;
	}

	@Override public void submit(State s, PoseStack pose, SubmitNodeCollector nodes, CameraRenderState camera) {
		float yaw = Mth.lerp(s.partialTick, s.prevYaw, s.yaw);
		float pitch = Mth.lerp(s.partialTick, s.prevPitch, s.pitch);
		float height = Mth.lerp(s.partialTick, s.prevHeight, s.height);
		nodes.submitCustomGeometry(pose, RenderTypes.debugQuads(), (matrix, v) -> drawMount(matrix, v, s, yaw, pitch, height));
	}

	private static void drawMount(PoseStack.Pose m, VertexConsumer v, State s, float yaw, float pitch, float height) {
		boolean tripod = s.kind == dev.groundwave.mount.MountKind.TRIPOD_127 || s.kind == dev.groundwave.mount.MountKind.TRIPOD_196;
		boolean small = s.kind == dev.groundwave.mount.MountKind.SMALL_BASE;
		int metal = 0xFF303840, columnColor = 0xFF52616A, headColor = 0xFFD39846;
		double top = small ? 0.18 : 0.42 + height;
		if (tripod) {
			for (int i = 0; i < 3; i++) {
				double a = i * Math.PI * 2.0 / 3.0;
				beam(m, v, new Vec3(0.5, 0.42, 0.5), new Vec3(0.5 + Math.cos(a) * 0.38, 0.03, 0.5 + Math.sin(a) * 0.38), 0.025, metal);
			}
			box(m, v, 0.38, 0.39, 0.38, 0.62, 0.45, 0.62, metal);
		} else {
			box(m, v, 0.34, 0.02, 0.34, 0.66, 0.09, 0.66, metal);
		}
		if (!small) {
			beam(m, v, new Vec3(0.5, 0.42, 0.5), new Vec3(0.5, top, 0.5), 0.035, columnColor);
			box(m, v, 0.39, top - 0.03, 0.39, 0.61, top + 0.12, 0.61, headColor);
		}
		if (s.antenna == null) return;
		poseRotateAntenna(m, v, s, yaw, pitch, top + 0.14);
	}

	private static void poseRotateAntenna(PoseStack.Pose m, VertexConsumer v, State s, float yaw, float pitch, double y) {
		// Build antenna vertices in a local mount-head frame rotated by yaw/pitch.
		double yr = Math.toRadians(-yaw), pr = Math.toRadians(-pitch);
		if (s.antenna == AntennaKind.WHIP) {
			beamLocal(m, v, yr, pr, new Vec3(0, 0, y), new Vec3(0, 0.49, y), 0.035, 0xFFE8EEF2);
			return;
		}
		int elements = switch (s.antenna) { case YAGI_U4V7_15 -> 4 | (7 << 8); case YAGI_U5V3_15 -> 5 | (3 << 8); case YAGI_U7V4_15 -> 7 | (4 << 8); default -> 0; };
		int uhf = elements & 0xFF, vhf = elements >> 8;
		// local forward is -Z; boom 1.5m, elements across X.
		beamLocal(m, v, yr, pr, new Vec3(0, 0, y), new Vec3(0, 0, y - 1.5), 0.035, 0xFFC6D0D8);
		for (int i = 0; i < vhf; i++) {
			double z = -1.25 + i * (1.15 / Math.max(1, vhf - 1));
			double len = 1.0 - i * 0.025;
			beamLocal(m, v, yr, pr, new Vec3(-len / 2, 0, y + z), new Vec3(len / 2, 0, y + z), 0.012, 0xFF8BD8FF);
		}
		for (int i = 0; i < uhf; i++) {
			double z = -1.15 + i * (1.05 / Math.max(1, uhf - 1));
			double len = 0.38 - i * 0.012;
			beamLocal(m, v, yr, pr, new Vec3(-len / 2, 0.025, y + z), new Vec3(len / 2, 0.025, y + z), 0.012, 0xFF6FB2FF);
		}
	}

	private static Vec3 rotateVec(double x, double y, double z, double yr, double pr) {
		double rx = Math.cos(yr) * x + Math.sin(yr) * z;
		double rz = -Math.sin(yr) * x + Math.cos(yr) * z;
		double ry = Math.cos(pr) * y + Math.sin(pr) * rz;
		double rz2 = -Math.sin(pr) * y + Math.cos(pr) * rz;
		return new Vec3(rx, ry, rz2);
	}

	private static void beamLocal(PoseStack.Pose m, VertexConsumer v, double yr, double pr, Vec3 a, Vec3 b, double w, int color) {
		Vec3 origin = rotateVec(a.x, a.y, a.z, yr, pr);
		Vec3 end = rotateVec(b.x, b.y, b.z, yr, pr);
		beam(m, v, new Vec3(0.5 + origin.x, origin.y, 0.5 + origin.z),
			new Vec3(0.5 + end.x, end.y, 0.5 + end.z), w, color);
	}

	private static void beam(PoseStack.Pose m, VertexConsumer v, Vec3 a, Vec3 b, double w, int color) {
		double[] u = {0, 1, 0};
		if (Math.abs(b.y - a.y) > 0.98 * a.distanceTo(b)) u = new double[]{1, 0, 0};
		prism(m, v, a, b, w, color, new Vec3(u[0], u[1], u[2]));
		prism(m, v, a, b, w, color, new Vec3(u[0], u[1], u[2]).cross(b.subtract(a)).normalize());
	}

	private static void prism(PoseStack.Pose m, VertexConsumer v, Vec3 a, Vec3 b, double w, int color, Vec3 side) {
		side = side.normalize().scale(w);
		Vec3 p1 = a.add(side), p2 = a.subtract(side), p3 = b.subtract(side), p4 = b.add(side);
		quad(m, v, p1, p2, p3, p4, color);
		quad(m, v, p4, p3, p2, p1, color);
	}

	private static void box(PoseStack.Pose m, VertexConsumer v, double x0, double y0, double z0, double x1, double y1, double z1, int color) {
		beam(m, v, new Vec3(x0, (y0 + y1) / 2, z0), new Vec3(x1, (y0 + y1) / 2, z0), Math.max(0.01, (y1-y0)/2), color);
		beam(m, v, new Vec3(x0, (y0 + y1) / 2, z1), new Vec3(x1, (y0 + y1) / 2, z1), Math.max(0.01, (y1-y0)/2), color);
		beam(m, v, new Vec3(x0, (y0 + y1) / 2, z0), new Vec3(x0, (y0 + y1) / 2, z1), Math.max(0.01, (y1-y0)/2), color);
		beam(m, v, new Vec3(x1, (y0 + y1) / 2, z0), new Vec3(x1, (y0 + y1) / 2, z1), Math.max(0.01, (y1-y0)/2), color);
	}

	private static void quad(PoseStack.Pose m, VertexConsumer v, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color) {
		vertex(v, m, a, color); vertex(v, m, b, color); vertex(v, m, c, color); vertex(v, m, d, color);
	}
	private static void vertex(VertexConsumer v, PoseStack.Pose m, Vec3 p, int color) {
		v.addVertex(m, (float)p.x, (float)p.y, (float)p.z).setColor(color);
	}
}
