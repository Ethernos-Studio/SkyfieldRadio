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
import skyfield.fabric.HfGpDroopModel;

/**
 * Programmatic 3D model for the large HF ground plane A-GP-070, matching the
 * dimensions and textures of block/mount/antenna_hf_gp_070.json (model units are
 * metres at scale 16). The ground plate and outer mast sleeve stay fixed on the
 * ground; when droop exceeds 9.5 deg the middle radial hub, feed collar and the
 * 10.4 m vertical radiator rise together by lift = 10.5*(sin(theta)-sin(9.5 deg)),
 * and the inner telescoping mast stretches to meet the rising hub. Radial tips
 * never go below their default 0.267 m clearance and never enter the ground.
 */
final class HfGpProgrammaticRenderer {
	private static final Identifier TEX_METAL = Identifier.fromNamespaceAndPath("skyfield", "block/antenna_hf_dipole");
	private static final Identifier TEX_DARK = Identifier.fromNamespaceAndPath("skyfield", "block/gpa_d_standard");
	private static final Identifier TEX_CLAMP = Identifier.fromNamespaceAndPath("skyfield", "block/gpa_g_standard");

	private static final float HUB_HALF = 0.04375f;      // 7.3..8.7 px feed-hub
	private static final float COLLAR_HALF = 0.05f;      // 7.2..8.8 px hub-collar
	private static final float LOWER_R = 0.018f;         // 36 mm lower rod
	private static final float UPPER_R = 0.012f;         // 24 mm upper rod
	private static final float TIP_R = 0.02f;            // tip sleeve
	private static final float RADIAL_R = 0.017f;        // 34 mm radial
	private static final float RADIAL_TIP_R = 0.03f;     // thicker end sleeve

	private HfGpProgrammaticRenderer() { }

	static void submit(PoseStack pose, SubmitNodeCollector nodes, double droopDeg, int packedLight) {
		TextureAtlas atlas = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(net.minecraft.data.AtlasIds.BLOCKS);
		TextureAtlasSprite metal = atlas.getSprite(TEX_METAL);
		TextureAtlasSprite dark = atlas.getSprite(TEX_DARK);
		TextureAtlasSprite clamp = atlas.getSprite(TEX_CLAMP);

		float pivotY = (float) HfGpDroopModel.feedHeightMeters(droopDeg);
		float hubBottom = pivotY - 0.1875f;                 // 1.8125 m at default 9.5 deg
		float collarBottom = pivotY - 0.125f;               // 1.875 m at default
		float lowerRodTop = pivotY + 6.0f;                  // 8.0 m at default (feed -> lowerTop = 6.0 m)
		float topY = (float) (pivotY + HfGpDroopModel.RADIATOR_LENGTH_METERS); // 12.4 m at default
		float radialLen = (float) HfGpDroopModel.RADIAL_LENGTH_METERS;

		nodes.submitCustomGeometry(pose, RenderTypes.entityCutout(TextureAtlas.LOCATION_BLOCKS), (outerNode, v) -> {
			Matrix4f outerMat = new Matrix4f(outerNode.pose());
			Matrix3f outerNorm = new Matrix3f(outerNode.normal());

			// Fixed ground plate and base foot (never move).
			box(outerMat, outerNorm, v, dark, 0, 0, 1, 1, -0.09375f, 0.0f, -0.09375f, 0.09375f, 0.075f, 0.09375f, packedLight);
			box(outerMat, outerNorm, v, dark, 0, 0, 1, 1, -0.040625f, 0.075f, -0.040625f, 0.040625f, 0.2f, 0.040625f, packedLight);

			// Fixed outer support mast sleeve (0.2 m to 1.45 m) and inner telescoping mast
			// that stretches upward to meet the rising radial hub.
			box(outerMat, outerNorm, v, clamp, 0, 0, 1, 1, -0.021f, 0.2f, -0.021f, 0.021f, 1.45f, 0.021f, packedLight);
			box(outerMat, outerNorm, v, dark, 0, 0, 1, 1, -0.012f, 1.2f, -0.012f, 0.012f, hubBottom, 0.012f, packedLight);
			// Telescopic clamp ring where the inner mast emerges from the outer sleeve.
			box(outerMat, outerNorm, v, dark, 0, 0, 1, 1, -0.026f, 1.42f, -0.026f, 0.026f, 1.48f, 0.026f, packedLight);

			// The middle radial junction / feed hub ("中间那个节") that rises with droop angle.
			box(outerMat, outerNorm, v, dark, 0, 0, 1, 1, -HUB_HALF, hubBottom, -HUB_HALF, HUB_HALF, pivotY - 0.05f, HUB_HALF, packedLight);
			box(outerMat, outerNorm, v, clamp, 0, 0, 1, 1, -COLLAR_HALF, collarBottom, -COLLAR_HALF, COLLAR_HALF, pivotY, COLLAR_HALF, packedLight);

			// Vertical radiator above the hub rises together with the hub.
			box(outerMat, outerNorm, v, metal, 0, 0, 1, 1, -LOWER_R, pivotY - 0.05f, -LOWER_R, LOWER_R, lowerRodTop, LOWER_R, packedLight);
			box(outerMat, outerNorm, v, metal, 0, 0, 1, 1, -UPPER_R, lowerRodTop, -UPPER_R, UPPER_R, topY, UPPER_R, packedLight);
			box(outerMat, outerNorm, v, dark, 0, 0, 1, 1, -TIP_R, topY, -TIP_R, TIP_R, topY + 0.08f, TIP_R, packedLight);

			// Four 10.5 m radials along cardinal directions, each rotated downward by droopDeg.
			PoseStack local = new PoseStack();
			for (int k = 0; k < 4; k++) {
				local.pushPose();
				local.translate(0.0f, pivotY, 0.0f);
				local.mulPose(Axis.YP.rotationDegrees(k * 90.0f));
				local.mulPose(Axis.ZP.rotationDegrees((float) -droopDeg));
				box(outerMat, outerNorm, local, v, metal, 0, 0, 1, 1,
					0.0f, -RADIAL_R, -RADIAL_R, radialLen, RADIAL_R, RADIAL_R, packedLight);
				box(outerMat, outerNorm, local, v, dark, 0, 0, 1, 1,
					radialLen - 0.14f, -RADIAL_TIP_R, -RADIAL_TIP_R, radialLen, RADIAL_TIP_R, RADIAL_TIP_R, packedLight);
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
		face(v, m, n, new float[][]{ {x1,y0,z1}, {x1,y0,z1}, {x1,y1,z1}, {x1,y1,z0} }, 1, 0, 0, su0, sv0, su1, sv1, light);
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
