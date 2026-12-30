package dev.sui.social;

import dev.sui.Sui;
import dev.sui.feature.Features;
import dev.sui.feature.online.SapphireOnlineModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/**
 * The small Sapphire mark left of a Sapphire player's name tag, in the color of their rank.
 */
public final class RankIcon {
  private static final ResourceLocation LOGO = new ResourceLocation("sui", "logo_white.png");
  private static final float FAINT = .15f;
  private RankIcon() {}

  /**
   * Returns the rank color of an entity that is a Sapphire player whose icon should be shown, or -1.
   */
  public static int colorFor(Entity owner) {
    try {
      if (!(owner instanceof AbstractClientPlayer)) return -1;
      SapphireOnlineModule module = Features.get(SapphireOnlineModule.class);
      if (module == null || !module.enabled() || !module.showIcons()) return -1;
      SapphireNet.Info info = SapphireNet.info(owner.getUniqueID());
      if (info == null) return Embers.legacy(owner, null) ? Embers.BOTTOM : -1;
      return Ranks.get(info.rank).color;
    } catch (Throwable error) {
      Sui.reportOnce("rank icon", error);
      return -1;
    }
  }

  public static boolean tab(java.util.UUID id) {
    return tabColor(id) >= 0;
  }

  public static int tabColor(java.util.UUID id) {
    SapphireOnlineModule module = Features.get(SapphireOnlineModule.class);
    if (module == null || !module.enabled() || !module.showTab()) return -1;
    SapphireNet.Info info = SapphireNet.info(id);
    return info == null ? -1 : Ranks.get(info.rank).color;
  }

  public static void drawTab(float[] x, float[] y, int[] rgb, int count) {
    GlStateManager.enableTexture2D();
    GlStateManager.enableBlend();
    GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
    GlStateManager.color(1f, 1f, 1f, 1f);
    Minecraft.getMinecraft().getTextureManager().bindTexture(dev.sui.sapphire.Images.tabBadge());
    Tessellator tess = Tessellator.getInstance();
    WorldRenderer wr = tess.getWorldRenderer();
    wr.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
    for (int i = 0; i < count; i++) {
      int red = rgb[i] >> 16 & 255, green = rgb[i] >> 8 & 255, blue = rgb[i] & 255;
      wr.pos(x[i], y[i] + 8, 0).tex(0, 1).color(red, green, blue, 255).endVertex();
      wr.pos(x[i] + 8, y[i] + 8, 0).tex(1, 1).color(red, green, blue, 255).endVertex();
      wr.pos(x[i] + 8, y[i], 0).tex(1, 0).color(red, green, blue, 255).endVertex();
      wr.pos(x[i], y[i], 0).tex(0, 0).color(red, green, blue, 255).endVertex();
    }
    tess.draw();
    GlStateManager.color(1f, 1f, 1f, 1f);
  }

  private static void blit(ResourceLocation texture, float x, float y, float size, int rgb, float alpha) {
    GlStateManager.enableBlend();
    GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
    Tessellator tess = Tessellator.getInstance();
    WorldRenderer wr = tess.getWorldRenderer();
    Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
    GlStateManager.color((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    wr.begin(7, DefaultVertexFormats.POSITION_TEX);
    wr.pos(x, y + size, 0).tex(0, 1).endVertex();
    wr.pos(x + size, y + size, 0).tex(1, 1).endVertex();
    wr.pos(x + size, y, 0).tex(1, 0).endVertex();
    wr.pos(x, y, 0).tex(0, 0).endVertex();
    tess.draw();
    GlStateManager.color(1f, 1f, 1f, 1f);
  }

  /**
   * Whether a line is the one a server's below-name objective puts under a player's name ("20 ❤").
   *
   * <p>Vanilla draws it through the same label routine, but the icon only belongs on the name.
   */
  public static boolean isBelowNameScore(String text) {
    try {
      Minecraft mc = Minecraft.getMinecraft();
      if (text == null || mc.theWorld == null) return false;
      net.minecraft.scoreboard.ScoreObjective objective = mc.theWorld.getScoreboard().getObjectiveInDisplaySlot(2);
      if (objective == null) return false;
      String suffix = " " + objective.getDisplayName();
      if (!text.endsWith(suffix) || text.length() == suffix.length()) return false;
      String number = text.substring(0, text.length() - suffix.length());
      for (int i = number.charAt(0) == '-' && number.length() > 1 ? 1 : 0; i < number.length(); i++) {
        if (!Character.isDigit(number.charAt(i))) return false;
      }
      return true;
    } catch (Throwable error) {
      return false;
    }
  }

  public static void draw(Entity owner, float textX, float textY, boolean solid) {
    draw(owner, textX, textY, solid, solid);
  }

  /**
   * Draws the mark.
   *
   * @param effects Whether to add the glow and embers of a legacy badge, which must be off where only depth is written.
   */
  public static void draw(Entity owner, float textX, float textY, boolean solid, boolean effects) {
    draw(owner, textX, textY, solid ? 1f : FAINT, effects);
  }

  /**
   * Draws the mark beside a see-through name, as strong as the name but never weaker than the usual faint copy.
   */
  public static void drawFaint(Entity owner, float textX, float textY, float alpha) {
    draw(owner, textX, textY, Math.max(FAINT, alpha), false);
  }

  /**
   * Draws the mark beside a sneaking player's dimmed name.
   *
   * <p>A legacy badge keeps its glow and embers, equally dimmed.
   */
  public static void drawSneaking(Entity owner, float textX, float textY, float alpha) {
    draw(owner, textX, textY, alpha, true);
  }

  private static void draw(Entity owner, float textX, float textY, float alpha, boolean effects) {
    int rgb = colorFor(owner);
    if (rgb < 0) return;
    // the game drops anything under 10% opacity, which would cut the soft edge off a dimmed mark
    GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1f * alpha);
    if (Embers.legacy(owner, SapphireNet.info(owner.getUniqueID()))) {
      try {
        burning(owner, textX - 12f, textY - 1.5f, 10f, alpha, effects);
      } catch (Throwable error) {
        Sui.reportOnce("legacy badge", error);
      }
    } else blit(LOGO, textX - 12f, textY - 1.5f, 10f, rgb, alpha);
    GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1f);
  }

  /**
   * Draws the legacy badge: the mark in gold over a warm glow, with embers rising off it.
   */
  private static void burning(Entity owner, float x, float y, float size, float strength, boolean effects) {
    final float cx = x + size / 2, cy = y + size / 2;
    final Tessellator tess = Tessellator.getInstance();
    final WorldRenderer wr = tess.getWorldRenderer();
    float breath = Embers.breath(owner);
    boolean depthWrite = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
    GlStateManager.enableTexture2D();
    GlStateManager.enableBlend();
    GlStateManager.color(1f, 1f, 1f, 1f);
    try {
      if (effects) {
        // a warm light behind the mark
        GlStateManager.depthMask(false);
        GlStateManager.tryBlendFuncSeparate(770, 1, 0, 1);
        Minecraft.getMinecraft().getTextureManager().bindTexture(Embers.glow());
        wr.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
        glowQuad(wr, cx, cy + .4f, size * .95f, 1f, .45f, .08f, .4f * breath * strength);
        tess.draw();
        GlStateManager.depthMask(depthWrite);
      }
      // the mark, from light gold at the top to deep orange at the bottom
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
      Minecraft.getMinecraft().getTextureManager().bindTexture(LOGO);
      int alpha = Math.round(strength * 255);
      int top = Embers.TOP, bottom = Embers.BOTTOM;
      wr.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
      wr.pos(x, y + size, 0).tex(0, 1).color(bottom >> 16 & 255, bottom >> 8 & 255, bottom & 255, alpha).endVertex();
      wr.pos(x + size, y + size, 0).tex(1, 1).color(bottom >> 16 & 255, bottom >> 8 & 255, bottom & 255, alpha).endVertex();
      wr.pos(x + size, y, 0).tex(1, 0).color(top >> 16 & 255, top >> 8 & 255, top & 255, alpha).endVertex();
      wr.pos(x, y, 0).tex(0, 0).color(top >> 16 & 255, top >> 8 & 255, top & 255, alpha).endVertex();
      tess.draw();
      if (effects) {
        GlStateManager.depthMask(false);
        Minecraft.getMinecraft().getTextureManager().bindTexture(Embers.glow());
        Embers.Sink sink = new Embers.Sink() {
          @Override public void quad(float px, float py, float half, float r, float g, float b, float a) {
            glowQuad(wr, cx + px, cy + py, half, r, g, b, a * strength);
          }
        };
        // the light of each ember adds to what is behind it, and the ember is drawn over it to stay orange on a bright
        // sky
        GlStateManager.tryBlendFuncSeparate(770, 1, 0, 1);
        wr.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
        Embers.draw(owner, size, true, sink);
        tess.draw();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        wr.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
        Embers.draw(owner, size, false, sink);
        tess.draw();
      }
    } finally {
      GlStateManager.depthMask(depthWrite);
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
      GlStateManager.color(1f, 1f, 1f, 1f);
    }
  }

  private static void glowQuad(WorldRenderer wr, float x, float y, float half, float r, float g, float b, float a) {
    wr.pos(x - half, y + half, 0).tex(0, 1).color(r, g, b, a).endVertex();
    wr.pos(x + half, y + half, 0).tex(1, 1).color(r, g, b, a).endVertex();
    wr.pos(x + half, y - half, 0).tex(1, 0).color(r, g, b, a).endVertex();
    wr.pos(x - half, y - half, 0).tex(0, 0).color(r, g, b, a).endVertex();
  }
}
