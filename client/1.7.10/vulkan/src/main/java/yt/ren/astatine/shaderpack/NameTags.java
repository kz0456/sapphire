package yt.ren.astatine.shaderpack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GLX;
import net.minecraft.entity.Entity;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import yt.ren.astatine.backend.MainTarget;
import yt.ren.astatine.compat.GLCompat;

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
		GLCompat.glGetFloat(name, MATRIX);
		float[] values = new float[16];
		MATRIX.get(values);
		return values;
	}

	private static void load(float[] values) {
		MATRIX.clear();
		MATRIX.put(values).flip();
		GLCompat.glLoadIdentity();
		GLCompat.glMultMatrix(MATRIX);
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
			GLCompat.glDisable(GL11.GL_FOG);
			GLCompat.glEnable(GL11.GL_DEPTH_TEST);
			GLCompat.glDepthFunc(GL11.GL_LEQUAL);
			GLCompat.glEnable(GL11.GL_ALPHA_TEST);
			GLCompat.glAlphaFunc(GL11.GL_GREATER, 0.1f);
			minecraft.gameRenderer.enableLightMap(tickDelta);
			GLCompat.glMatrixMode(GL11.GL_PROJECTION);
			GLCompat.glPushMatrix();
			GLCompat.glMatrixMode(GL11.GL_MODELVIEW);
			GLCompat.glPushMatrix();

			for (Tag tag : TAGS) {
				GLCompat.glMatrixMode(GL11.GL_PROJECTION);
				load(tag.projection);
				GLCompat.glMatrixMode(GL11.GL_MODELVIEW);
				load(tag.modelView);
				int light = tag.entity.isOnFire() ? 15728880 : tag.entity.getLightLevel(tickDelta);
				GLX.multiTexCoord2f(GLX.GL_TEXTURE1, light % 65536, light / 65536);
				GLCompat.glColor4f(1.0f, 1.0f, 1.0f, 1.0f);
				tag.draw.run();
			}

			GLCompat.glMatrixMode(GL11.GL_PROJECTION);
			GLCompat.glPopMatrix();
			GLCompat.glMatrixMode(GL11.GL_MODELVIEW);
			GLCompat.glPopMatrix();
			// a name tag ends with lighting on, which would shade the HUD
			GLCompat.glDisable(GL11.GL_LIGHTING);
			minecraft.gameRenderer.disableLightMap(tickDelta);
		} finally {
			replaying = false;
			TAGS.clear();
		}
	}

	public static void clear() {
		TAGS.clear();
	}
}
