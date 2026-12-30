package dev.sui.feature.labels;

import dev.sui.social.RankIcon;
import java.util.regex.Pattern;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import org.lwjgl.opengl.GL11;

/**
 * Draws an entity label in the card's style, in the same place and with the same billboard as vanilla.
 */
final class LabelPainter {
  /**
   * Vanilla's label scale, in blocks per font pixel.
   */
  private static final float BASE_SCALE = 1.6f / 60f;

  /**
   * Vanilla's alpha for the see-through copy of the text.
   */
  private static final int FAINT_ALPHA = 0x20;

  /**
   * Matches color codes, including ones a server sent with the section sign encoded twice ("Â§").
   *
   * <p>Style codes are left alone.
   */
  private static final Pattern COLOUR_CODE = Pattern.compile("Â?§[0-9a-fA-F]");
  private static final int ROUND_STEPS = 6;

  private LabelPainter() { }

  static void paint(LabelsModule card, FontRenderer font, float viewPitch, float viewYaw, Entity owner, String raw,
      double x, double y, double z) {
    Entity badgeOwner = LabelsModule.badgeOwner(owner, raw);
    boolean badge = badgeOwner != null;
    boolean sneaking = owner.isSneaking();
    String text = card.forceColour.get() ? COLOUR_CODE.matcher(raw).replaceAll("") : raw;
    float scale = BASE_SCALE * card.size.get();
    int width = font.getStringWidth(text);
    int space = badge ? LabelsModule.BADGE_SPACE : 0;
    int half = width / 2 + space / 2;
    float textX = -half + space;
    float lift = "deadmau5".equals(raw) ? -10f : 0f;
    boolean throughWalls = !card.walls.get() && !sneaking;
    int colour = card.nameColour.get();
    int boxColour = card.boxColour.get();
    boolean hasBox = card.box.get() && (boxColour >>> 24) != 0;
    float padX = card.padSides.get(), padY = card.padEnds.get();
    float radius = card.rounded.get() ? card.roundness.get() : 0f;
    float left = -half - 1 - padX, right = half + 1 + padX;
    float top = -1 + lift - padY, bottom = 8 + lift + padY;

    GlStateManager.pushMatrix();
    try {
      float labelY = (float) y + owner.height + 0.5f;
      GlStateManager.translate((float) x, sneaking ? labelY + LabelsModule.SNEAK_Y : labelY, (float) z);
      GL11.glNormal3f(0f, 1f, 0f);
      GlStateManager.rotate(-viewYaw, 0f, 1f, 0f);
      GlStateManager.rotate(viewPitch, 1f, 0f, 0f);
      GlStateManager.scale(-scale, -scale, scale);
      GlStateManager.translate(0f, -card.shift.get(), 0f);
      GlStateManager.disableLighting();
      GlStateManager.depthMask(false);
      // the background seen through walls covers every pixel once, and the visible depth is written after the text
      if (throughWalls) GlStateManager.disableDepth();
      else GlStateManager.enableDepth();
      GlStateManager.depthFunc(GL11.GL_LEQUAL);
      GlStateManager.enableBlend();
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);

      if (hasBox) box(left, top, right, bottom, radius, boxColour);

      // faint copy first (seen through blocks unless they block labels), then the solid text on top
      // a sneaking player's label is one dimmed copy, hidden behind blocks
      if (sneaking) {
        int dimmed = LabelsModule.sneakColour(colour);
        if (badge) RankIcon.drawSneaking(badgeOwner, textX, lift, (dimmed >>> 24) / 255f);
        font.drawString(text, textX, lift, dimmed, card.shadow.get());
      } else {
        int faint = faint(colour, card.box.get());
        // the game drops anything under 10% opacity, which at this strength is most of a letter's soft edge
        GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1f * (faint >>> 24) / 255f);
        font.drawString(text, textX, lift, faint, false);
        GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1f);
        if (badge) RankIcon.drawFaint(badgeOwner, textX, lift, (faint >>> 24) / 255f);
        GlStateManager.enableDepth();
        if (badge) RankIcon.draw(badgeOwner, textX, lift, true);
        font.drawString(text, textX, lift, colour, card.shadow.get());

        // the box, text and shadow share a plane, so depth is written after them to keep them from fighting
        // glass and water drawn later still stay behind the label
        GlStateManager.depthMask(true);
        GlStateManager.colorMask(false, false, false, false);
        try {
          if (hasBox) box(left, top, right, bottom, radius, boxColour);
          else font.drawString(text, textX, lift, colour, false);
          if (badge) RankIcon.draw(badgeOwner, textX, lift, true, false);
        } finally {
          GlStateManager.colorMask(true, true, true, true);
        }
      }
    } finally {
      GlStateManager.depthFunc(GL11.GL_LEQUAL);
      GlStateManager.depthMask(true);
      GlStateManager.enableDepth();
      GlStateManager.enableLighting();
      GlStateManager.disableBlend();
      GlStateManager.color(1f, 1f, 1f, 1f);
      GlStateManager.popMatrix();
    }
  }

  /**
   * Returns the color of the see-through copy: vanilla's faint strength, or up to half the text's strength without a
   * box behind it.
   */
  private static int faint(int colour, boolean withBox) {
    int alpha = colour >>> 24;
    int faintAlpha = withBox ? FAINT_ALPHA : Math.max(FAINT_ALPHA, alpha / 2);
    return (faintAlpha << 24) | (colour & 0xFFFFFF);
  }

  /**
   * Draws a flat box in the label plane.
   *
   * @param radius The radius of the corners, limited to half the box.
   */
  private static void box(float left, float top, float right, float bottom, float radius, int argb) {
    float r = Math.max(0f, Math.min(radius, Math.min((right - left) / 2f, (bottom - top) / 2f)));
    float red = (argb >> 16 & 255) / 255f, green = (argb >> 8 & 255) / 255f, blue = (argb & 255) / 255f, alpha = (argb >>> 24) / 255f;
    GlStateManager.disableTexture2D();
    Tessellator tessellator = Tessellator.getInstance();
    WorldRenderer buffer = tessellator.getWorldRenderer();
    buffer.begin(7, DefaultVertexFormats.POSITION_COLOR);
    if (r <= 0f) {
      rect(buffer, left, top, right, bottom, red, green, blue, alpha);
    } else {
      rect(buffer, left + r, top, right - r, bottom, red, green, blue, alpha);
      rect(buffer, left, top + r, left + r, bottom - r, red, green, blue, alpha);
      rect(buffer, right - r, top + r, right, bottom - r, red, green, blue, alpha);
      corner(buffer, left + r, top + r, r, 180, red, green, blue, alpha);
      corner(buffer, right - r, top + r, r, 270, red, green, blue, alpha);
      corner(buffer, right - r, bottom - r, r, 0, red, green, blue, alpha);
      corner(buffer, left + r, bottom - r, r, 90, red, green, blue, alpha);
    }
    tessellator.draw();
    GlStateManager.enableTexture2D();
  }

  /**
   * Adds a quad wound the same way as vanilla's label box.
   */
  private static void rect(WorldRenderer buffer, float x0, float y0, float x1, float y1, float r, float g, float b, float a) {
    buffer.pos(x0, y0, 0).color(r, g, b, a).endVertex();
    buffer.pos(x0, y1, 0).color(r, g, b, a).endVertex();
    buffer.pos(x1, y1, 0).color(r, g, b, a).endVertex();
    buffer.pos(x1, y0, 0).color(r, g, b, a).endVertex();
  }

  /**
   * Adds a quarter circle as thin triangles (quads with a repeated corner), wound like {@link #rect}.
   */
  private static void corner(WorldRenderer buffer, float cx, float cy, float r, float startDegrees, float red, float green, float blue, float alpha) {
    for (int i = 0; i < ROUND_STEPS; i++) {
      double a0 = Math.toRadians(startDegrees + 90.0 * i / ROUND_STEPS);
      double a1 = Math.toRadians(startDegrees + 90.0 * (i + 1) / ROUND_STEPS);
      float x0 = cx + (float) Math.cos(a0) * r, y0 = cy + (float) Math.sin(a0) * r;
      float x1 = cx + (float) Math.cos(a1) * r, y1 = cy + (float) Math.sin(a1) * r;
      // vanilla's box turns clockwise in these coordinates (negative signed area), so every piece must too
      boolean clockwise = (x0 - cx) * (y1 - cy) - (y0 - cy) * (x1 - cx) < 0;
      float ax = clockwise ? x0 : x1, ay = clockwise ? y0 : y1, bx = clockwise ? x1 : x0, by = clockwise ? y1 : y0;
      buffer.pos(cx, cy, 0).color(red, green, blue, alpha).endVertex();
      buffer.pos(ax, ay, 0).color(red, green, blue, alpha).endVertex();
      buffer.pos(bx, by, 0).color(red, green, blue, alpha).endVertex();
      buffer.pos(bx, by, 0).color(red, green, blue, alpha).endVertex();
    }
  }
}
