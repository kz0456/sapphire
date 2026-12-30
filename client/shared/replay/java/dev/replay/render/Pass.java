package dev.replay.render;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

/**
 * Draws whole pictures over each other in plain OpenGL.
 *
 * <p>{@code begin} saves everything it touches and {@code end} restores it, so the game's own idea of the OpenGL state
 * stays right. Coordinates go from 0 to 1 with the origin at the bottom left. Only one pass may be open at a time, on
 * the client thread.
 */
public final class Pass {
  private static final int STATE = GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT
      | GL11.GL_CURRENT_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_TRANSFORM_BIT | GL11.GL_LIGHTING_BIT | GL11.GL_FOG_BIT
      | GL11.GL_SCISSOR_BIT | GL11.GL_VIEWPORT_BIT;

  private static int before;

  private Pass() {}

  /**
   * Draw into an OpenGL framebuffer from now on, without blending.
   */
  public static void begin(int framebuffer, int width, int height) {
    before = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
    GL11.glPushAttrib(STATE);
    GL13.glActiveTexture(GL13.GL_TEXTURE0);
    for (int matrix : new int[] {GL11.GL_TEXTURE, GL11.GL_PROJECTION, GL11.GL_MODELVIEW}) {
      GL11.glMatrixMode(matrix);
      GL11.glPushMatrix();
      GL11.glLoadIdentity();
      if (matrix == GL11.GL_PROJECTION) GL11.glOrtho(0, 1, 0, 1, -1, 1);
    }
    GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
    GL11.glViewport(0, 0, width, height);
    GL11.glDisable(GL11.GL_DEPTH_TEST);
    GL11.glDepthMask(false);
    GL11.glDisable(GL11.GL_ALPHA_TEST);
    GL11.glDisable(GL11.GL_CULL_FACE);
    GL11.glDisable(GL11.GL_LIGHTING);
    GL11.glDisable(GL11.GL_FOG);
    GL11.glDisable(GL11.GL_SCISSOR_TEST);
    GL11.glDisable(GL11.GL_BLEND);
    GL11.glColorMask(true, true, true, true);
  }

  public static void end() {
    for (int matrix : new int[] {GL11.GL_MODELVIEW, GL11.GL_PROJECTION, GL11.GL_TEXTURE}) {
      GL11.glMatrixMode(matrix);
      GL11.glPopMatrix();
    }
    GL11.glPopAttrib();
    GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, before);
  }

  /**
   * Blend what is drawn next by its opacity.
   */
  public static void mix() {
    GL11.glEnable(GL11.GL_BLEND);
    GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
  }

  /**
   * Add what is drawn next.
   */
  public static void add() {
    GL11.glEnable(GL11.GL_BLEND);
    GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE);
  }

  public static void fill(float red, float green, float blue, float alpha) {
    GL11.glDisable(GL11.GL_TEXTURE_2D);
    GL11.glColor4f(red, green, blue, alpha);
    quad(0, 0, 1, 1);
  }

  /**
   * Draw the used part of a texture over the whole target.
   *
   * <p>It is upside down if {@code v0} is larger than {@code v1}.
   */
  public static void picture(int texture, float u0, float v0, float u1, float v1, float alpha) {
    GL11.glEnable(GL11.GL_TEXTURE_2D);
    GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
    GL11.glColor4f(1, 1, 1, alpha);
    quad(u0, v0, u1, v1);
  }

  static void quad(float u0, float v0, float u1, float v1) {
    GL11.glBegin(GL11.GL_QUADS);
    GL11.glTexCoord2f(u0, v0);
    GL11.glVertex2f(0, 0);
    GL11.glTexCoord2f(u1, v0);
    GL11.glVertex2f(1, 0);
    GL11.glTexCoord2f(u1, v1);
    GL11.glVertex2f(1, 1);
    GL11.glTexCoord2f(u0, v1);
    GL11.glVertex2f(0, 1);
    GL11.glEnd();
  }

  /**
   * Make the picture opaque, as the game leaves holes in its opacity.
   */
  public static void opaque() {
    GL11.glColorMask(false, false, false, true);
    GL11.glDisable(GL11.GL_BLEND);
    fill(1, 1, 1, 1);
    GL11.glColorMask(true, true, true, true);
  }
}
