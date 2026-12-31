package skyfield.fabric.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Programmatic 3D model for the A-GP-144 and A-GP-185 ground-plane antennas.
 * Like the inverted-V renderer, everything is built in metres from live block
 * entity state. When radial droop exceeds 45 deg the middle radial-hub joint
 * ("中间那个节") rises along the mast together with the vertical radiator by
 * lift = L*(sin(droop)-sin45), while the lower mast stretches to meet it. That
 * keeps radial tips from ever dropping below their 45-degree ground clearance
 * and matches real ground-plane mast practice.
 */
final class GpProgrammaticRenderer {
	private static final Identifier TEX_METAL = Identifier.fromNamespaceAndPath("skyfield", "block/gpa_t_standard");
	private static final Identifier TEX_DARK = Identifier.fromNamespaceAndPath("skyfield", "block/gpa_d_standard");
	private static final Identifier TEX_CLAMP = Identifier.fromNamespaceAndPath("skyfield", "block/gpa_g_standard");

	private GpProgrammaticRenderer() { }

	static void submit(PoseStack pose, SubmitNodeCollector nodes, boolean is144, double droopDeg, int packedLight) {
		TextureAtlas atlas = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(net.minecraft.data.AtlasIds.BLOCKS);
		TextureAtlasSprite metal = atlas.getSprite(TEX_METAL);
		TextureAtlasSprite dark = atlas.getSprite(TEX_DARK);
		TextureAtlasSprite clamp = atlas.getSprite(TEX_CLAMP);

		int radialCount = is144 ? 4 : 5;
		double radialLen = is144 ? 0.5625 : 0.6375;
		double elementLen = is144 ? 0.5152 : 1.2879;
		double pivot0 = is144 ? 1.240625 : 2.0375;
		double feed0 = is144 ? 1.25625 : 2.0375;

		double lift = Math.max(0.0, radialLen * (Math.sin(Math.toRadians(droopDeg)) - Math.sin(Math.toRadians(45.0))));
		double hubPivotY = (float)(pivot0 + lift);
		double feedY = (float)(feed0 + lift);

		nodes.submitCustomGeometry(pose, RenderTypes.entityCutout(TextureAtlas.LOCATION_BLOCKS), (outerNode, v) -> {
			Matrix4f outerMat = new Matrix4f(outerNode.pose());
			Matrix3f outerNorm = new Matrix3f(outerNode.normal());

			// Fixed ground base collar and lower connector sleeve (never move).
			box(outerMat, outerNorm, v, dark, 0, 0, 1, 1, -0.09375f, 0.0f, -0.09375f, 0.09375f, 0.05f, 0.09375f, packedLight);
			box(outerMat, outerNorm, v, clamp, 0, 0, 1, 1, -0.0375f, 0.05f, -0.0375f, 0.0375f, 0.10f, 0.0375f, packedLight);

			// Lower mast/insulator tube stretches cleanly from the fixed base up to the rising hub bottom.
			float hubHalf = 0.0375f;
			float hubBottom = (float)hubPivotY - 0.05f;
			box(outerMat, outerNorm, v, dark, 0, 0, 1, 1, -0.03125f, 0.10f, -0.03125f, 0.03125f, hubBottom, 0.03125f, packedLight);

			// Telescopic sleeve collar just below the moving junction so extension is visibly supported.
			box(outerMat, outerNorm, v, clamp, 0, 0, 1, 1, -0.044f, hubBottom - 0.06f, -0.044f, 0.044f, hubBottom - 0.035f, 0.044f, packedLight);

			// The middle radial junction joint ("中间那个节") that rises with droop angle.
			box(outerMat, outerNorm, v, dark, 0, 0, 1, 1, -hubHalf, hubBottom, -hubHalf, hubHalf, (float)hubPivotY + 0.03f, hubHalf, packedLight);
			box(outerMat, outerNorm, v, clamp, 0, 0, 1, 1, -0.045f, (float)hubPivotY - 0.012f, -0.045f, 0.045f, (float)hubPivotY + 0.012f, 0.045f, packedLight);

			// Vertical radiating element above the feed point rises together with the hub.
			box(outerMat, outerNorm, v, metal, 0, 0, 1, 1, -0.0125f, (float)feedY, -0.0125f, 0.0125f, (float)(feedY + elementLen), 0.0125f, packedLight);

			// Radials: each rotated downward by the live droop angle around the rising hub pivot.
			PoseStack local = new PoseStack();
			for (int k = 0; k < radialCount; k++) {
				local.pushPose();
				local.translate(0.0f, (float)hubPivotY, 0.0f);
				float az = is144 ? k * 90.0f : (36.0f + k * 72.0f);
				local.mulPose(Axis.YP.rotationDegrees(az));
				local.mulPose(Axis.ZP.rotationDegrees((float)-droopDeg));
				// Local +X now points along the radial outward and downward.
				float r = 0.0055f;
				box(outerMat, outerNorm, local, v, clamp, 0, 0, 1, 1,
					0.02f, -r, -r, (float)radialLen, r, r, packedLight);
				// Small tip cap socketed into the radial end.
				box(outerMat, outerNorm, local, v, dark, 0, 0, 1, 1,
					(float)radialLen - 0.016f, -0.0065f, -0.0065f, (float)radialLen, 0.0065f, 0.0065f, packedLight);
				local.popPose();
			}
		});
	}

	private static void box(Matrix4f outerMat, Matrix3f outerNorm, VertexConsumer v,
			TextureAtlasSprite sprite, float u0f, float v0f, float u1f, float v1f,
			float x0, float y0, float z0, float x1, float y1, float z1, int light) {
		PoseStack identity = new PoseStack();
		box(outerMat, outerNorm, identity, v, sprite, u0f, v0f, u1f, v1f, x0, y0, z0, x1, y1, z1, light);
	}

	private static void box(Matrix4f outerMat, Matrix3f outerNorm, PoseStack local, VertexConsumer v,
			TextureAtlasSprite sprite, float u0f, float v0f, float u1f, float v1f,
			float x0, float y0, float z0, float x1, float y1, float z1, int light) {
		Matrix4f m = new Matrix4f(outerMat).mul(local.last().pose());
		Matrix3f n = new Matrix3f(outerNorm).mul(local.last().normal());
		float su0 = sprite.getU(u0f), su1 = sprite.getU(u1f);
		float sv0 = sprite.getV(v0f), sv1 = sprite.getV(v1f);

		face(v, m, n, new float[][]{ {x0,y1,z1}, {x1,y1,z1}, {x1,y1,z0}, {x0,y1,z0} }, 0, 1, 0, su0, sv0, su1, sv1, light);
		face(v, m, n, new float[][]{ {x0,y0,z0}, {x1,y0,z0}, {x1,y0,z1}, {x0,y0,z1} }, 0, -1, 0, su0, sv0, su1, sv1, light);
		face(v, m, n, new float[][]{ {x0,y0,z1}, {x1,y0,z1}, {x1,y1,z1}, {x0,y1,z1} }, 0, 0, 1, su0, sv0, su1, sv1, light);
		face(v, m, n, new float[][]{ {x1,y0,z0}, {x0,y0,z0}, {x0,y1,z0}, {x1,y1,z0} }, 0, 0, -1, su0, sv0, su1, sv1, light);
		face(v, m, n, new float[][]{ {x1,y0,z1}, {x1,y0,z0}, {x1,y1,z0}, {x1,y1,z1} }, 1, 0, 0, su0, sv0, su1, sv1, light);
		face(v, m, n, new float[][]{ {x0,y0,z0}, {x0,y0,z1}, {x0,y1,z1}, {x0,y1,z0} }, -1, 0, 0, su0, sv0, su1, sv1, light);
	}

	private static void face(VertexConsumer v, Matrix4f m, Matrix3f n, float[][] p, float nx, float ny, float nz,
			float u0, float v0, float u1, float v1, int light) {
		Vector3f tn = n.transform(nx, ny, nz, new Vector3f()).normalize();
		float[] us = {u0, u1, u1, u0};
		float[] vs = {v0, v0, v1, v1};
		for (int i = 0; i < 4; i++) {
			Vector3f tp = m.transformPosition(p[i][0], p[i][1], p[i][2], new Vector3f());
			v.addVertex(tp.x, tp.y, tp.z)
				.setColor(255, 255, 255, 255)
				.setUv(us[i], vs[i])
				.setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(light)
				.setNormal(tn.x, tn.y, tn.z);
		}
	}
}
