package dev.sui.feature.saturation;

import dev.sapphire.replay.ReplayState;
import dev.sui.Sui;
import dev.sui.hud.FontReloads;
import dev.sui.render.Draw;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.util.FoodStats;
import net.minecraft.util.ResourceLocation;

/**
 * Draws saturation and the previews of held food on the hunger bar.
 *
 * <p>Vanilla's bar is ten icons right of the hotbar center, drawn right to left, each worth 2 hunger. Saturation is a thin
 * gold ring around the pack's own hunger icons (see {@link SaturationRing}).
 *
 * <p>Servers do not send exhaustion, so it is estimated from what the client sees and corrected whenever saturation or
 * hunger drops, as each drop means that 4 exhaustion were used.
 */
public final class SaturationHud {
  private SaturationHud() {}

  private static float exhaustion;
  private static double lastX, lastY, lastZ;
  private static boolean lastOnGround, have;
  private static int lastFood, lastHurt;
  private static float lastSaturation, lastHealth;

  private static int replayGeneration;

  static void tick() {
    if (ReplayState.generation != replayGeneration) {
      replayGeneration = ReplayState.generation;
      have = false;
      exhaustion = 0;
    }
    EntityPlayer p = Minecraft.getMinecraft().thePlayer;
    if (p == null) {
      have = false;
      return;
    }
    FoodStats food = p.getFoodStats();
    int f = food.getFoodLevel();
    float sat = food.getSaturationLevel(), health = p.getHealth();
    if (have && !p.capabilities.disableDamage) {
      double dx = p.posX - lastX, dy = p.posY - lastY, dz = p.posZ - lastZ;
      double flat = Math.sqrt(dx * dx + dz * dz);
      if (flat < 10) {
        // a teleport is not movement
        if (p.isInWater()) exhaustion += 0.015f * (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        else if (p.onGround) exhaustion += (p.isSprinting() ? 0.1f : 0.01f) * (float) flat;
      }
      if (lastOnGround && !p.onGround && p.motionY > 0 && !p.isInWater()) exhaustion += p.isSprinting() ? 0.8f : 0.2f;
      if (p.hurtTime > lastHurt && p.hurtTime == p.maxHurtTime) exhaustion += 0.3f;
      // natural healing (food at 18 or more, no regeneration effect) costs 3 per health point
      if (health > lastHealth && lastFood >= 18 && !p.isPotionActive(Potion.regeneration))
        exhaustion += 3f * (health - lastHealth);
      // the server spent 4 exhaustion for every point of saturation, or of hunger once saturation is gone
      if (f <= lastFood) {
        if (sat < lastSaturation - 0.01f) exhaustion -= 4f * (lastSaturation - sat);
        else if (f < lastFood && lastSaturation <= 0.01f) exhaustion -= 4f * (lastFood - f);
      }
      exhaustion = Math.max(0f, Math.min(exhaustion, 3.999f));
    }
    lastX = p.posX;
    lastY = p.posY;
    lastZ = p.posZ;
    lastOnGround = p.onGround;
    lastHurt = p.hurtTime;
    lastFood = f;
    lastSaturation = sat;
    lastHealth = health;
    have = true;
  }

  private static SaturationModule active() {
    SaturationModule m = SaturationModule.instance;
    Minecraft mc = Minecraft.getMinecraft();
    if (m == null || !m.enabled() || mc.thePlayer == null || mc.playerController == null) return null;
    // creative and spectator have no hunger bar
    if (!mc.playerController.shouldDrawHUD()) return null;
    // mount health replaces it
    if (mc.thePlayer.ridingEntity instanceof net.minecraft.entity.EntityLivingBase) return null;
    return m;
  }

  /**
   * Returns the right edge of the hunger bar.
   */
  private static int right(int screenWidth) { return screenWidth / 2 + 91; }
  private static int top(int screenHeight) { return screenHeight - 39; }

  /**
   * Draws the exhaustion bar behind the hunger icons.
   */
  public static void beforeFood(Gui gui, int screenWidth, int screenHeight) {
    SaturationModule m = active();
    if (m == null || !m.exhaustion.get() || exhaustion <= 0.01f) return;
    try {
      int r = right(screenWidth), t = top(screenHeight);
      float w = 81f * Math.min(1f, exhaustion / 4f);
      Draw.rect(r - w, t, r, t + 9, 0x55FFFFFF);
    } finally {
      restore();
    }
  }

  /**
   * Draws the saturation outline and the previews of held food over the hunger icons.
   */
  public static void afterFood(Gui gui, int screenWidth, int screenHeight) {
    SaturationModule m = active();
    if (m == null) return;
    Minecraft mc = Minecraft.getMinecraft();
    EntityPlayer p = mc.thePlayer;
    FoodStats stats = p.getFoodStats();
    int food = stats.getFoodLevel();
    float saturation = stats.getSaturationLevel();
    int r = right(screenWidth), t = top(screenHeight);
    // screen pixels per game pixel
    int scale = Math.max(1, Math.round((float) mc.displayWidth / screenWidth));
    // what the held food would add, where eating limits hunger to 20 and saturation to the new hunger level
    ItemStack held = p.getHeldItem();
    int gainFood = 0;
    float gainSat = 0;
    if (held != null && held.getItem() instanceof ItemFood) {
      ItemFood item = (ItemFood) held.getItem();
      gainFood = item.getHealAmount(held);
      gainSat = gainFood * item.getSaturationModifier(held) * 2f;
    }
    int newFood = Math.min(20, food + gainFood);
    float newSat = Math.min(newFood, saturation + gainSat);
    float flash = 0.45f + 0.35f * (float) Math.sin(ReplayState.millis() / 160.0);
    try {
      if (m.saturation.get() && saturation >= 0.5f) outline(0f, saturation, r, t, scale, 1f);
      if (gainFood > 0 && m.foodValues.get()) {
        hunger(gui, food, newFood, r, t, flash);
        if (m.saturation.get() && newSat > saturation) outline(saturation, newSat, r, t, scale, flash);
      }
      if (gainFood > 0 && m.healthRestored.get()) health(gui, p, newFood, newSat, screenWidth, screenHeight, flash);
    } catch (Throwable error) {
      Sui.reportOnce("saturation overlay", error);
    } finally {
      restore();
    }
  }

  /**
   * Draws vanilla's hunger icons for the points from {@code from} to {@code to}.
   */
  private static void hunger(Gui gui, int from, int to, int r, int t, float alpha) {
    bindIcons();
    GlStateManager.enableBlend();
    GlStateManager.color(1f, 1f, 1f, alpha);
    for (int i = from / 2; i < (to + 1) / 2; i++) {
      int x = r - i * 8 - 9;
      int points = Math.min(2, to - i * 2);
      if (points <= 0) continue;
      gui.drawTexturedModalRect(x, t, points >= 2 ? 52 : 61, 27, 9, 9);
    }
    GlStateManager.color(1f, 1f, 1f, 1f);
  }

  /**
   * Draws the gold ring for saturation from {@code from} to {@code to}, in quarter steps of an icon.
   */
  private static void outline(float from, float to, int r, int t, int scale, float alpha) {
    ResourceLocation[] quarters = outlineTextures(scale);
    if (quarters == null) return;
    for (int i = 0; i < 10; i++) {
      float lo = i * 2f, hi = lo + 2f;
      float covered = Math.min(hi, to) - Math.max(lo, from);
      // a quarter icon is 0.5 saturation, and a leftover below that draws nothing
      int q = Math.min(4, (int) Math.floor(covered * 2f + 0.001f));
      if (q <= 0) continue;
      int x = r - i * 8 - 9;
      int pad = SaturationRing.PAD;
      Draw.texture(quarters[q - 1], x - pad, t - pad, SaturationRing.SIZE, SaturationRing.SIZE, alpha);
    }
  }

  /**
   * Draws the hearts that the held food could heal over time.
   *
   * <p>Natural healing needs 18 hunger, and each health point costs 3 exhaustion.
   */
  private static void health(Gui gui, EntityPlayer p, int newFood, float newSat, int screenWidth, int screenHeight, float alpha) {
    // only for one plain row of hearts
    if (p.getAbsorptionAmount() > 0 || p.getMaxHealth() > 20) return;
    float budget = newSat + Math.max(0, newFood - 17);
    int gain = (int) Math.floor(budget * 4f / 3f);
    int health = (int) Math.ceil(p.getHealth()), max = (int) p.getMaxHealth();
    int to = Math.min(max, health + gain);
    if (to <= health) return;
    bindIcons();
    GlStateManager.enableBlend();
    GlStateManager.color(1f, 1f, 1f, alpha);
    int left = screenWidth / 2 - 91, top = screenHeight - 39;
    for (int i = health / 2; i < (to + 1) / 2; i++) {
      int points = Math.min(2, to - i * 2);
      if (points <= 0) continue;
      gui.drawTexturedModalRect(left + i * 8, top, points >= 2 ? 52 : 61, 0, 9, 9);
    }
    GlStateManager.color(1f, 1f, 1f, 1f);
  }

  private static void bindIcons() {
    Minecraft.getMinecraft().getTextureManager().bindTexture(Gui.icons);
  }

  /**
   * Restores what vanilla expects between drawing the bars: icons bound, texturing on, white.
   */
  private static void restore() {
    GlStateManager.enableTexture2D();
    GlStateManager.color(1f, 1f, 1f, 1f);
    bindIcons();
  }

  private static final ResourceLocation[] OUTLINES = new ResourceLocation[4];
  private static final DynamicTexture[] outlineTextures = new DynamicTexture[4];
  private static int outlineReloads = -1, outlineScale;
  private static boolean outlineFailed;

  static {
    for (int q = 0; q < 4; q++) OUTLINES[q] = new ResourceLocation("sapphire", "saturation_" + (q + 1));
  }

  /**
   * Returns the outlines for the hunger icons that are loaded now, or null if they could not be built.
   *
   * <p>Clips load packs of their own without changing the player's options, so this follows the reloads and not the list
   * of chosen packs.
   */
  private static ResourceLocation[] outlineTextures(int scale) {
    int reloads = FontReloads.count();
    if (reloads == outlineReloads && scale == outlineScale) return outlineFailed ? null : OUTLINES;
    outlineReloads = reloads;
    outlineScale = scale;
    outlineFailed = true;
    Minecraft mc = Minecraft.getMinecraft();
    try (InputStream in = mc.getResourceManager().getResource(Gui.icons).getInputStream()) {
      BufferedImage[] rings = SaturationRing.build(ImageIO.read(in), scale);
      for (int q = 0; q < 4; q++) {
        if (outlineTextures[q] != null) TextureUtil.deleteTexture(outlineTextures[q].getGlTextureId());
        outlineTextures[q] = new DynamicTexture(rings[q]);
        mc.getTextureManager().loadTexture(OUTLINES[q], outlineTextures[q]);
      }
      outlineFailed = false;
      return OUTLINES;
    } catch (Throwable error) {
      Sui.reportOnce("saturation outline texture", error);
      return null;
    }
  }
}
