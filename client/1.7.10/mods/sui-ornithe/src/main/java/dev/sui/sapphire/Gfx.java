package dev.sui.sapphire;

import dev.sapphire.compat.DefaultVertexFormats;
import dev.sapphire.compat.GlStateManager;
import dev.sapphire.compat.VertexBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.ResourceLocation;

/**
 * The part of Sapphire's screens that differs between versions: vertices, GL state and the click sound.
 */
public final class Gfx {
  public static final String VERSION = "1.7.10";
  public static final String INVENTORY_EFFECT_LAYOUT = "initGui";

  /**
   * The default skin and where its face row starts, as skins are 64 x 32 on 1.7.10.
   */
  public static final ResourceLocation STEVE = new ResourceLocation("textures/entity/steve.png");
  public static final float FACE_TOP = 0.25F;
  private static TitleSkin titleSkin;

  private Gfx() {}

  /**
   * The opacity of everything drawn through here, for screens that fade as a whole.
   */
  public static float veil = 1;

  /**
   * Returns a color with the {@link #veil} applied.
   */
  public static int veiled(int argb) {
    if (veil >= 1) return argb;
    int alpha = argb >>> 24;
    return Math.round((alpha == 0 ? 255 : alpha) * Math.max(0, veil)) << 24 | argb & 0xFFFFFF;
  }

  /**
   * Returns the signed-in player's skin, or the default one until it has loaded.
   *
   * <p>The game's session has no textures, so the profile is read once from Mojang's session server and the image comes
   * through the game's skin manager.
   */
  public static ResourceLocation ownSkin() {
    Minecraft mc = Minecraft.getMinecraft();
    if (titleSkin == null || titleSkin.session != mc.getSession()) titleSkin = new TitleSkin(mc);
    return titleSkin.texture(mc);
  }

  /**
   * Returns where the face row of a skin starts.
   *
   * <p>Downloaded skins are kept at 64 x 64, and the default one is 64 x 32.
   */
  public static float faceTop(ResourceLocation skin) {
    return dev.sui.skins.PlayerSkins.isModern(skin) ? 0.125F : FACE_TOP;
  }

  public static int guiScale() {
    return Math.max(1, dev.sapphire.compat.Compat.scaled(Minecraft.getMinecraft()).getScaleFactor());
  }

  /**
   * Begins a batch of smooth-shaded quads without a texture.
   *
   * <p>Triangles are quads with a repeated corner.
   */
  public static void beginColor() {
    GlStateManager.disableTexture2D();
    GlStateManager.enableBlend();
    GlStateManager.disableAlpha();
    GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
    GlStateManager.shadeModel(7425);
    VertexBuffer.INSTANCE.begin(7, DefaultVertexFormats.POSITION_COLOR);
  }

  public static void vertex(float x, float y, float r, float g, float b, float a) {
    VertexBuffer.INSTANCE.pos(x, y, 0).color(r, g, b, a * veil).endVertex();
  }

  public static void endColor() {
    Tessellator.instance.draw();
    GlStateManager.shadeModel(7424);
    GlStateManager.enableTexture2D();
    GlStateManager.enableAlpha();
    GlStateManager.color(1, 1, 1, 1);
  }

  /**
   * Draws a textured quad tinted by an ARGB color.
   */
  public static void texture(ResourceLocation texture, float x, float y, float w, float h, int argb) {
    Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
    texturedQuad(x, y, w, h, 0, 0, 1, 1, argb);
  }

  public static void texturedQuad(float x, float y, float w, float h, float u0, float v0, float u1, float v1, int argb) {
    GlStateManager.enableTexture2D();
    GlStateManager.enableBlend();
    GlStateManager.disableAlpha();
    blendOver();
    GlStateManager.color((argb >>> 16 & 255) / 255f, (argb >>> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f * veil);
    VertexBuffer wr = VertexBuffer.INSTANCE;
    wr.begin(7, DefaultVertexFormats.POSITION_TEX);
    wr.pos(x, y + h, 0).tex(u0, v1).endVertex();
    wr.pos(x + w, y + h, 0).tex(u1, v1).endVertex();
    wr.pos(x + w, y, 0).tex(u1, v0).endVertex();
    wr.pos(x, y, 0).tex(u0, v0).endVertex();
    Tessellator.instance.draw();
    blend();
    GlStateManager.enableAlpha();
    GlStateManager.color(1, 1, 1, 1);
  }

  /**
   * Makes an item icon that was just drawn opaque again.
   *
   * <p>The enchantment glint clears the opacity, and what is behind a cached picture of the HUD would shine through.
   */
  public static void solidItem(float x, float y) {
    GlStateManager.disableTexture2D();
    GlStateManager.disableBlend();
    GlStateManager.disableAlpha();
    GlStateManager.colorMask(false, false, false, true);
    // in front of the HUD and behind the icon, so only the pixels of the icon pass
    GlStateManager.enableDepth();
    GlStateManager.depthMask(false);
    GlStateManager.depthFunc(516);
    GlStateManager.color(1, 1, 1, 1);
    VertexBuffer wr = VertexBuffer.INSTANCE;
    wr.begin(7, DefaultVertexFormats.POSITION);
    wr.pos(x, y + 16, 25).endVertex();
    wr.pos(x + 16, y + 16, 25).endVertex();
    wr.pos(x + 16, y, 25).endVertex();
    wr.pos(x, y, 25).endVertex();
    Tessellator.instance.draw();
    GlStateManager.depthFunc(515);
    GlStateManager.depthMask(true);
    GlStateManager.colorMask(true, true, true, true);
    GlStateManager.enableAlpha();
    GlStateManager.enableTexture2D();
  }

  /**
   * Draws a part of the bound picture, whose colors are already multiplied by its alpha.
   */
  public static void picture(float x, float y, float w, float h, float u0, float v0, float u1, float v1) {
    GlStateManager.enableTexture2D();
    GlStateManager.enableBlend();
    GlStateManager.disableAlpha();
    GlStateManager.tryBlendFuncSeparate(1, 771, 1, 771);
    GlStateManager.color(1, 1, 1, 1);
    VertexBuffer wr = VertexBuffer.INSTANCE;
    wr.begin(7, DefaultVertexFormats.POSITION_TEX);
    wr.pos(x, y + h, 0).tex(u0, v1).endVertex();
    wr.pos(x + w, y + h, 0).tex(u1, v1).endVertex();
    wr.pos(x + w, y, 0).tex(u1, v0).endVertex();
    wr.pos(x, y, 0).tex(u0, v0).endVertex();
    Tessellator.instance.draw();
    blend();
    GlStateManager.enableAlpha();
  }

  /**
   * Sets blending that adds to the opacity already there.
   *
   * <p>In the cached HUD picture (HudCache) the usual blending would replace it, and clear pixels would cut holes in a
   * box's background.
   */
  public static void blendOver() { GlStateManager.tryBlendFuncSeparate(770, 771, 1, 771); }

  /**
   * Sets the blending the game expects between draws.
   */
  public static void blend() { GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0); }

  public static void push() { GlStateManager.pushMatrix(); }
  public static void pop() { GlStateManager.popMatrix(); }
  public static void translate(float x, float y) { GlStateManager.translate(x, y, 0); }
  public static void scale(float s) { GlStateManager.scale(s, s, 1); }


  /**
   * Sets nearest-neighbor sampling, for cape art.
   */
  public static void nearest() {
    org.lwjgl.opengl.GL11.glTexParameteri(3553, 10241, 9728);
    org.lwjgl.opengl.GL11.glTexParameteri(3553, 10240, 9728);
  }

  private static net.minecraft.client.model.ModelBiped previewModel;

  /**
   * Draws the player with their cape, if any, in a box of GUI units.
   */
  public static void player(float x, float y, float w, float h, float yaw, float pitch, float zoom, float step,
      ResourceLocation cape, float opacity) {
    Minecraft mc = Minecraft.getMinecraft();
    ResourceLocation skin = mc.thePlayer != null ? mc.thePlayer.getLocationSkin() : STEVE;
    boolean slim = mc.thePlayer != null && dev.sui.skins.PlayerSkins.isSlim(mc.thePlayer.getUniqueID());
    player(x, y, w, h, yaw, pitch, zoom, step, cape, skin, slim, opacity);
  }

  private static dev.sui.skins.PlayerSkinModel classicModel, slimModel;

  /**
   * Draws the player with a skin.
   *
   * <p>A 64 x 64 skin uses the layered model, and a 64 x 32 one the vanilla model.
   *
   * @param step The position in the walk in radians, or NaN to stand still.
   */
  public static void player(float x, float y, float w, float h, float yaw, float pitch, float zoom, float step,
      ResourceLocation cape, ResourceLocation skin, boolean slim, float opacity) {
    if (w <= 0 || h <= 0) return;
    Minecraft mc = Minecraft.getMinecraft();
    if (previewModel == null) previewModel = new net.minecraft.client.model.ModelBiped();
    net.minecraft.client.model.ModelBiped model = previewModel;
    if (dev.sui.skins.PlayerSkins.isModern(skin)) {
      if (slim) model = slimModel == null ? slimModel = new dev.sui.skins.PlayerSkinModel(true) : slimModel;
      else model = classicModel == null ? classicModel = new dev.sui.skins.PlayerSkinModel(false) : classicModel;
    }
    final net.minecraft.client.model.ModelBiped body = model;
    org.lwjgl.opengl.GL11.glPushAttrib(org.lwjgl.opengl.GL11.GL_ALL_ATTRIB_BITS);
    GlStateManager.pushMatrix();
    try {
      GlStateManager.enableDepth();
      GlStateManager.depthMask(true);
      org.lwjgl.opengl.GL11.glClear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT);
      GlStateManager.enableCull();
      GlStateManager.enableAlpha();
      GlStateManager.alphaFunc(516, 0.1F);
      GlStateManager.enableColorMaterial();
      GlStateManager.enableRescaleNormal();
      GlStateManager.color(1, 1, 1, 1);
      float size = Pose.size(w, h, zoom);
      GlStateManager.translate(x + w / 2, y + h / 2, 100);
      GlStateManager.scale(-size, size, size);
      // the game's two item lights, turned so that the brighter one comes from the camera's side
      GlStateManager.pushMatrix();
      GlStateManager.rotate(-30, 1, 0, 0);
      GlStateManager.rotate(180, 0, 0, 1);
      GlStateManager.rotate(155, 0, 1, 0);
      net.minecraft.client.renderer.RenderHelper.enableStandardItemLighting();
      GlStateManager.popMatrix();
      GlStateManager.multMatrix(Pose.lens());
      GlStateManager.rotate(pitch, 1, 0, 0);
      GlStateManager.rotate(yaw, 0, 1, 0);
      GlStateManager.translate(0, -0.5F, 0);
      seeThrough(() -> {
        mc.getTextureManager().bindTexture(skin == null ? STEVE : skin);
        body.isChild = false;
        boolean walks = !Float.isNaN(step);
        // the model turns a stride into angles itself: 0.6662 a step, 1.4 for the legs
        body.render(null, walks ? step / 0.6662F : 0, walks ? Pose.LEGS / 1.4F : 0, 0, 0, 0, 0.0625F);
        if (cape != null) {
          mc.getTextureManager().bindTexture(cape);
          GlStateManager.pushMatrix();
          GlStateManager.translate(0, 0, 0.125F);
          GlStateManager.rotate(Pose.cape(step), 1, 0, 0);
          GlStateManager.rotate(180, 0, 1, 0);
          previewModel.bipedCloak.render(0.0625F);
          GlStateManager.popMatrix();
        }
      }, opacity);
      net.minecraft.client.renderer.RenderHelper.disableStandardItemLighting();
    } finally {
      // whatever the menu draws next goes over the player
      org.lwjgl.opengl.GL11.glClear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT);
      GlStateManager.popMatrix();
      org.lwjgl.opengl.GL11.glPopAttrib();
      GlStateManager.color(1, 1, 1, 1);
    }
  }

  /**
   * Returns the cape that {@code player} is drawn with in the world, or null.
   */
  public static ResourceLocation cape(net.minecraft.client.entity.AbstractClientPlayer player) {
    return dev.sui.gui.SapphireCosmetics.shownCape(player, player.hasCape() ? player.getLocationCape() : null);
  }

  /**
   * Draws a see-through model as one picture, where only the nearest of overlapping parts shows.
   */
  private static void seeThrough(Runnable model, float opacity) {
    if (opacity >= 0.999F) {
      model.run();
      return;
    }
    GlStateManager.colorMask(false, false, false, false);
    try {
      model.run();
    } finally {
      GlStateManager.colorMask(true, true, true, true);
    }
    GlStateManager.enableBlend();
    blend();
    GlStateManager.alphaFunc(516, 0.1F * opacity);
    GlStateManager.color(1, 1, 1, opacity);
    model.run();
    GlStateManager.alphaFunc(516, 0.1F);
  }

  /**
   * Plays the game's button click.
   */
  public static void click() {
    Minecraft.getMinecraft().getSoundHandler().playSound(
        PositionedSoundRecord.createPositionedSoundRecord(new ResourceLocation("gui.button.press"), 1.0F));
  }
}
