package yt.ren.astatine.shaderpack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GLX;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.entity.Entity;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import yt.ren.astatine.backend.MainTarget;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;







public final class NameTags {
	private static final List<Tag> TAGS = new ArrayList<>();
	private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);
	private static boolean replaying;

	private record Tag(Runnable draw, Entity entity, float[] modelView, float[] projection) {
	}

	private NameTags() {
	}

	/**
	 * Defers a name tag.
	 *
	 * <p>Must be called at the head of its draw.
	 *
	 * @return Whether the draw was taken over, by recording it or dropping it in the shadow pass.
	 */
	public static boolean defer(Entity entity, Runnable draw) {
		if (replaying || !Shaderpacks.isWorldActive()) {
			return false;
		}

		if (Shaderpacks.isRenderingShadows()) {
			return true;
		}

		TAGS.add(new Tag(draw, entity, matrix(GL11.GL_MODELVIEW_MATRIX), matrix(GL11.GL_PROJECTION_MATRIX)));
		return true;
	}

	private static float[] matrix(int name) {
		MATRIX.clear();
		GlStateManager.getFloat(name, MATRIX);
		float[] values = new float[16];
		MATRIX.get(values);
		return values;
	}

	private static void load(float[] values) {
		MATRIX.clear();
		MATRIX.put(values).flip();
		GlStateManager.loadIdentity();
		GlStateManager.multMatrix(MATRIX);
	}

	/**
	 * Draws the recorded name tags.
	 *
	 * <p>Must be called after the pack's final pass, outside of it.
	 */
	public static void drawRecorded(float tickDelta) {
		if (TAGS.isEmpty()) {
			return;
		}

		if (!MainTarget.copyDepthToGame()) {
			// there is no world depth to test against, so drop them rather than show every tag through walls
			TAGS.clear();
			return;
		}

		Minecraft minecraft = Minecraft.getInstance();
		replaying = true;

		try {
			GlStateManager.disableFog();
			GlStateManager.enableDepthTest();
			GlStateManager.depthFunc(GL11.GL_LEQUAL);
			GlStateManager.enableAlphaTest();
			GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1f);
			minecraft.gameRenderer.enableLightMap();
			GlStateManager.matrixMode(GL11.GL_PROJECTION);
			GlStateManager.pushMatrix();
			GlStateManager.matrixMode(GL11.GL_MODELVIEW);
			GlStateManager.pushMatrix();

			for (Tag tag : TAGS) {
				GlStateManager.matrixMode(GL11.GL_PROJECTION);
				load(tag.projection);
				GlStateManager.matrixMode(GL11.GL_MODELVIEW);
				load(tag.modelView);
				int light = tag.entity.isOnFire() ? 15728880 : tag.entity.getLightLevel(tickDelta);
				GLX.multiTexCoord2f(GLX.GL_TEXTURE1, light % 65536, light / 65536);
				GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f);
				tag.draw.run();
			}

			GlStateManager.matrixMode(GL11.GL_PROJECTION);
			GlStateManager.popMatrix();
			GlStateManager.matrixMode(GL11.GL_MODELVIEW);
			GlStateManager.popMatrix();
			// a name tag ends with lighting on, which would shade the HUD
			GlStateManager.disableLighting();
			minecraft.gameRenderer.disableLightMap();
		} finally {
			replaying = false;
			TAGS.clear();
		}
	}

	public static void clear() {
		TAGS.clear();
	}
}
