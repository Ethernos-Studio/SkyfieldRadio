package skyfield.fabric.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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
import com.mojang.math.Axis;

/**
 * Programmatic 3D model for the A-IV-070 inverted-V antenna. Unlike the old
 * pre-rotated JSON blocks, every tube, collar, insulator, arm and rubber end cap
 * is built in metres and rotated at render time from the live droop angle and
 * azimuth stored in the block entity.
 *
 * <p>The rubber end boots use the exact geometry and six-face UVs of the user's
 * hand-built Yagi element caps ({@code cap-VHF-element-*}): cross-section
 * 0.38/12.5mm-scaled to 12 mm wire (~22.8 mm), 4.8 mm sleeve overlap on the tube,
 * 16.8 mm closed overhang past the sharp cut pipe end, rendered with
 * {@code antenna_yagi_cap}.
 */
final class IvProgrammaticRenderer {
	private static final Identifier TEX_METAL = Identifier.fromNamespaceAndPath("skyfield", "block/antenna_hf_dipole");
	private static final Identifier TEX_DARK = Identifier.fromNamespaceAndPath("skyfield", "block/gpa_d_standard");
	private static final Identifier TEX_CLAMP = Identifier.fromNamespaceAndPath("skyfield", "block/gpa_g_standard");
	private static final Identifier TEX_CAP = Identifier.fromNamespaceAndPath("skyfield", "block/antenna_yagi_cap");

	private static final float APEX_Y = 6.50f;
	private static final float ARM_LENGTH = 10.0f;
	private static final float WIRE_RADIUS = 0.006f;
	// Yagi cap proportions scaled to a 12 mm tube: 22.8 mm OD, 4.8 mm overlap, 16.8 mm closed overhang.
	private static final float CAP_RADIUS = 0.0114f;
	private static final float CAP_OVERLAP = 0.0048f;
	private static final float CAP_OVERHANG = 0.0168f;

	// Yagi cap JSON UV [0, 6.4, 2, 8.4] expressed as 0..1 fractions of the texture.
	private static final float CAP_U0 = 0.0f, CAP_V0 = 6.4f / 16.0f, CAP_U1 = 2.0f / 16.0f, CAP_V1 = 8.4f / 16.0f;

	private IvProgrammaticRenderer() {
	}

	static void submit(PoseStack pose, SubmitNodeCollector nodes, double angleDeg, double yawDeg, int packedLight) {
		TextureAtlas atlas = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(net.minecraft.data.AtlasIds.BLOCKS);
		TextureAtlasSprite metal = atlas.getSprite(TEX_METAL);
		TextureAtlasSprite dark = atlas.getSprite(TEX_DARK);
		TextureAtlasSprite clamp = atlas.getSprite(TEX_CLAMP);
		TextureAtlasSprite cap = atlas.getSprite(TEX_CAP);

		nodes.submitCustomGeometry(pose, RenderTypes.entityCutout(TextureAtlas.LOCATION_BLOCKS), (outerNode, v) -> {
			Matrix4f outerMat = new Matrix4f(outerNode.pose());
			Matrix3f outerNorm = new Matrix3f(outerNode.normal());

			// Ground foot and dark mast tubes (matching Yagi mast palette).
			box(outerMat, outerNorm, v, dark, 0, 0, 1, 1, -0.15f, 0.0f, -0.15f, 0.15f, 0.12f, 0.15f, packedLight);
			box(outerMat, outerNorm, v, dark, 0, 0, 1, 1, -0.065f, 0.10f, -0.065f, 0.065f, 4.98f, 0.065f, packedLight);
			// Metal mast clamp rings.
			box(outerMat, outerNorm, v, clamp, 0, 0, 1, 1, -0.085f, 4.92f, -0.085f, 0.085f, 5.08f, 0.085f, packedLight);
			box(outerMat, outerNorm, v, dark, 0, 0, 1, 1, -0.055f, 5.08f, -0.055f, 0.055f, 6.36f, 0.055f, packedLight);
			// Slim metal top collar instead of the old 24 x 29 cm black block.
			box(outerMat, outerNorm, v, clamp, 0, 0, 1, 1, -0.075f, 6.36f, -0.075f, 0.075f, 6.43f, 0.075f, packedLight);
			// Compact feed hub / centre insulator around the 6.50 m feed point.
			box(outerMat, outerNorm, v, dark, 0, 0, 1, 1, -0.055f, 6.42f, -0.04f, 0.055f, 6.60f, 0.04f, packedLight);
			box(outerMat, outerNorm, v, metal, 0, 0, 1, 1, -0.03f, 6.60f, -0.03f, 0.03f, 6.635f, 0.03f, packedLight);

			// Two arms in a shared azimuth frame, each rotated by the live droop angle.
			PoseStack local = new PoseStack();
			for (int side : new int[]{1, -1}) {
				local.pushPose();
				local.translate(0.0f, APEX_Y, 0.0f);
				local.mulPose(Axis.YP.rotationDegrees((float)-yawDeg));
				if (side < 0) local.mulPose(Axis.YP.rotationDegrees(180.0f));
				local.mulPose(Axis.ZP.rotationDegrees((float)-angleDeg));

				// Local +X now points along the arm downward from the hub.
				float xStart = 0.04f, xTubeEnd = ARM_LENGTH;
				box(outerMat, outerNorm, local, v, metal, 0, 0, 1, 1,
					xStart, -WIRE_RADIUS, -WIRE_RADIUS, xTubeEnd, WIRE_RADIUS, WIRE_RADIUS, packedLight);

				// Yagi-scale closed rubber boot pushed over the tube mouth.
				float bx0 = xTubeEnd - CAP_OVERLAP;
				float bx1 = xTubeEnd + CAP_OVERHANG;
				box(outerMat, outerNorm, local, v, cap, CAP_U0, CAP_V0, CAP_U1, CAP_V1,
					bx0, -CAP_RADIUS, -CAP_RADIUS, bx1, CAP_RADIUS, CAP_RADIUS, packedLight);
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

		// Six outward-facing quads, CCW winding; UVs map the same cap face rectangle on every side.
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
