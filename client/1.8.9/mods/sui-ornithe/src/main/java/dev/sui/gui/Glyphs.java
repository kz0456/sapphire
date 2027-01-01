package dev.sui.gui;

import dev.sui.Sui;
import dev.sui.sapphire.Gfx;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.WorldRenderer;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/**
 * The line icons of the mod menu, from one sheet (assets/sapphire/ui/icons/modules.png, 16 x 8 cells of 64 px, names in
 * modules-cells.txt).
 *
 * <p>Each icon is resampled once for the device pixel size it is drawn at, which keeps it crisp at every GUI scale. The
 * table maps each module and mod to its icon, group and description.
 */
public final class Glyphs {
  public static final int HUD = 1, VISUAL = 2, COMBAT = 3, MOVEMENT = 4, UTILITY = 5;
  public static final String[] GROUPS = {"All", "HUD", "Visual", "Combat", "Movement", "Utility"};
  private static final ResourceLocation SHEET = new ResourceLocation("sapphire", "ui/icons/modules.png");
  private static final ResourceLocation NAMES = new ResourceLocation("sapphire", "ui/icons/modules-cells.txt");
  private static final int CELL = 64, COLUMNS = 16;
  private static final Map<String, Entry> MODULES = new HashMap<>();
  private static final Entry UNKNOWN = new Entry("puzzle", UTILITY, "");
  private static final Map<String, Integer> CELLS = new HashMap<>();
  private static final Map<Long, Sized> SIZED = new HashMap<>();
  private static BufferedImage sheet;
  private static boolean failed;

  static {
    add("FPS", "gauge", HUD, "Frames per second");
    add("CPS", "mouse-pointer-click", HUD, "Clicks per second");
    add("Keystrokes", "keyboard", HUD, "Keys and mouse buttons");
    add("Ping", "signal", HUD, "Latency to the server");
    add("Coordinates", "map-pin", HUD, "Position, facing and biome");
    add("Direction", "compass", HUD, "Compass and heading");
    add("Armour status", "shield", HUD, "Remaining durability");
    add("Potion status", "flask-conical", HUD, "Active effects and timers");
    add("Potion counter", "flask-round", HUD, "Potions left in inventory");
    add("Scoreboard", "list-ordered", HUD, "Sidebar position and style");
    add("Boss bar", "skull", HUD, "Show, hide or move it");
    add("Cooldowns", "hourglass", HUD, "Server and item cooldowns");
    add("Pearl cooldown", "timer", HUD, "Time until the next pearl");
    add("Resource packs", "package", HUD, "Active resource packs");
    add("Saturation", "drumstick", HUD, "Hidden hunger value");
    add("Team HUD", "users", HUD, "Teammates near you");
    add("Tab List", "list", HUD, "Player list with ping");
    add("Media player", "volume-2", HUD, "Song playing on your PC");
    add("Crosshair", "crosshair", VISUAL, "Shape, size and color");
    add("Block Overlay", "box", VISUAL, "Color, width and fill");
    add("Nametags", "tag", VISUAL, "Size, shadow and own tag");
    add("No Glint", "gem", VISUAL, "Hide the enchantment shimmer");
    add("Particle Multiplier", "sparkles", VISUAL, "More or fewer hit particles");
    add("FOVChanger", "focus", VISUAL, "Limit speed and bow zoom");
    add("Time Changer", "cloud-sun", VISUAL, "Time of day and moon");
    add("Fullbright", "sun", VISUAL, "Fullbright and dynamic lights");
    add("Color Grading", "palette", VISUAL, "Saturation, gamma and more");
    add("Zoom", "zoom-in", VISUAL, "Zoom while holding the key");
    add("Old Animations", "activity", VISUAL, "Older swing and block animations");
    add("Overlay Tweaks", "sliders-horizontal", VISUAL, "Low fire, overlays and more");
    add("Render Tweaks", "sliders-vertical", VISUAL, "What the world draws");
    add("Hide Blocks", "eye-off", VISUAL, "Leave chosen blocks out");
    add("Menu Blur", "blend", VISUAL, "Blur behind menus");
    add("Numerical Enchantments", "hash", VISUAL, "Levels as numbers");
    // Combat
    add("Combat 1.7 Feel", "sword", COMBAT, "Remove the delay after a miss");
    add("Hitboxes", "scan", COMBAT, "Entity outlines");
    add("DamageTint", "droplet", COMBAT, "Color of players and mobs when hit");
    add("BetterHurtCam", "camera", COMBAT, "Camera shake on damage");
    add("Reach", "ruler", COMBAT, "Distance of your last hit");
    add("Combo", "swords", COMBAT, "Hits in a row");
    add("Duel info", "chart-column", COMBAT, "Hits, crits and pots in a duel");
    add("HitFix", "zap", COMBAT, "Hits land sooner");
    add("Staff Mode", "user", COMBAT, "Staff tools while moderating");
    add("Toggle sprint", "footprints", MOVEMENT, "Sprint without holding the key");
    add("Always sprint", "fast-forward", MOVEMENT, "Sprint whenever you move");
    add("Toggle sneak", "chevrons-down", MOVEMENT, "Sneak without holding");
    add("Freelook", "orbit", MOVEMENT, "Look around while moving");
    add("Chat", "message-square", UTILITY, "Background, height and filters");
    add("Chat Macros", "message-square-code", UTILITY, "Messages on a key");
    add("Nick Hider", "venetian-mask", UTILITY, "Hide your name on screen");
    add("FPS Profiler", "chart-column", UTILITY, "Where frame time goes");
    add("Raw Input", "mouse", UTILITY, "Exact mouse movement");
    add("Scroll Tweaks", "arrow-up-down", UTILITY, "Scroll speed and hotbar wheel");
    add("SoundTweaks", "volume-2", UTILITY, "Volume per sound");
    add("Auto Reconnect", "refresh-cw", UTILITY, "Rejoin after a kick");
    add("Confirm Disconnect", "log-out", UTILITY, "Ask before leaving");
    add("Auto Center Inventory", "layout-grid", UTILITY, "Inventory stays centred");
    add("Screenshot Message Enhancer", "image", UTILITY, "Quick actions in chat");
    add("CrashPatch", "shield-check", UTILITY, "Recover from crashes");
    add("Keybinds", "key", UTILITY, "Extra mod shortcuts");
    add("Clips", "video", UTILITY, "Clip, edit and export fights");
    add("Waypoints", "map", UTILITY, "Saved locations and distances");
    add("Team View", "users", UTILITY, "Teammate markers");
    add("Motion Blur", "wind", VISUAL, "Blur when you move");
    add("bakeplus", "layers", UTILITY, "Faster chunk building");
    add("customcolors", "palette", VISUAL, "Resource pack colors and fonts");
    add("customsky", "moon", VISUAL, "Resource pack skies");
    add("envoy", "puzzle", UTILITY, "Server feature bridge");
    add("fastpacks", "feather", UTILITY, "Faster resource pack loading");
    add("fullbright", "sun", VISUAL, "Fullbright and dynamic lights");
    add("hcfopt", "cpu", UTILITY, "Performance for busy servers");
    add("motionblur", "wind", VISUAL, "Blur when you move");
    add("astatine", "monitor", UTILITY, "Vulkan renderer");
  }

  private Glyphs() {}

  public static void add(String name, String icon, int group, String about) {
    MODULES.put(name.toLowerCase(Locale.ROOT), new Entry(icon, group, about));
  }

  /**
   * Returns the entry for a module name, mod name or mod id, or a neutral one when it is unknown.
   */
  public static Entry of(String module) {
    Entry entry = module == null ? null : MODULES.get(module.trim().toLowerCase(Locale.ROOT));
    return entry == null ? UNKNOWN : entry;
  }

  public static boolean known(String module) {
    return of(module) != UNKNOWN;
  }

  /**
   * Draws a module's icon in a square.
   *
   * @param size The size in GUI units.
   * @param pixels The device pixels per unit.
   */
  public static void module(String name, float x, float y, float size, int color, float pixels) {
    draw(of(name).icon, x, y, size, color, pixels);
  }

  /**
   * Draws an icon from the sheet, centered in the square and snapped to the device pixel grid.
   */
  public static void draw(String icon, float x, float y, float size, int color, float pixels) {
    if (failed) return;
    try {
      int px = Math.max(1, Math.round(size * pixels));
      Sized sized = sized(icon, px);
      if (sized == null) return;
      float drawn = px / pixels;
      float left = Math.round((x + (size - drawn) / 2f) * pixels) / pixels;
      float top = Math.round((y + (size - drawn) / 2f) * pixels) / pixels;
      Minecraft.getMinecraft().getTextureManager().bindTexture(sized.location);
      GlStateManager.enableTexture2D();
      GlStateManager.enableBlend();
      Gfx.blendOver();
      GlStateManager.color((color >>> 16 & 255) / 255f, (color >>> 8 & 255) / 255f, (color & 255) / 255f,
          (color >>> 24 & 255) / 255f);
      WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
      wr.begin(7, DefaultVertexFormats.POSITION_TEX);
      wr.pos(left, top + drawn, 0).tex(0, 1).endVertex();
      wr.pos(left + drawn, top + drawn, 0).tex(1, 1).endVertex();
      wr.pos(left + drawn, top, 0).tex(1, 0).endVertex();
      wr.pos(left, top, 0).tex(0, 0).endVertex();
      Tessellator.getInstance().draw();
      Gfx.blend();
      GlStateManager.color(1, 1, 1, 1);
    } catch (Throwable error) {
      failed = true;
      Sui.reportOnce("module icons", error);
    }
  }

  /**
   * Returns the icon resampled to px by px, created once per size.
   */
  private static Sized sized(String icon, int px) {
    Integer cell = cell(icon);
    if (cell == null) cell = cell("puzzle");
    if (cell == null) return null;
    long key = (long) cell << 32 | px;
    Sized sized = SIZED.get(key);
    if (sized != null) return sized;
    BufferedImage source = sheet.getSubimage(cell % COLUMNS * CELL, cell / COLUMNS * CELL, CELL, CELL);
    BufferedImage image = resample(source, px);
    DynamicTexture texture = new DynamicTexture(image);
    ResourceLocation location = Minecraft.getMinecraft().getTextureManager()
        .getDynamicTextureLocation("sapphire_glyph_" + cell + "_" + px, texture);
    GlStateManager.bindTexture(texture.getGlTextureId());
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
    sized = new Sized(location);
    SIZED.put(key, sized);
    return sized;
  }

  /**
   * Scales an image down by halving it while possible, then with one bicubic step, so that thin strokes keep their
   * weight.
   */
  private static BufferedImage resample(BufferedImage source, int px) {
    BufferedImage current = copy(source);
    while (current.getWidth() >= px * 2) current = scale(current, current.getWidth() / 2);
    return current.getWidth() == px ? current : scale(current, px);
  }

  private static BufferedImage copy(BufferedImage source) {
    BufferedImage out = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = out.createGraphics();
    g.drawImage(source, 0, 0, null);
    g.dispose();
    return out;
  }

  private static BufferedImage scale(BufferedImage source, int size) {
    BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = out.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, size * 2 == source.getWidth()
        ? RenderingHints.VALUE_INTERPOLATION_BILINEAR : RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
    g.drawImage(source, 0, 0, size, size, null);
    g.dispose();
    return out;
  }

  private static Integer cell(String icon) {
    if (sheet == null) load();
    return CELLS.get(icon);
  }

  private static void load() {
    Minecraft mc = Minecraft.getMinecraft();
    try (InputStream image = mc.getResourceManager().getResource(SHEET).getInputStream();
         InputStream names = mc.getResourceManager().getResource(NAMES).getInputStream()) {
      sheet = ImageIO.read(image);
      String[] lines = new String(readAll(names), java.nio.charset.StandardCharsets.UTF_8).split("\\r?\\n");
      for (int i = 0; i < lines.length; i++) if (!lines[i].trim().isEmpty()) CELLS.put(lines[i].trim(), i);
    } catch (Exception error) {
      throw new IllegalStateException("Cannot load the module icons", error);
    }
  }

  private static byte[] readAll(InputStream in) throws java.io.IOException {
    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
    byte[] buffer = new byte[4096];
    for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
    return out.toByteArray();
  }

  private static final class Sized {
    final ResourceLocation location;

    Sized(ResourceLocation location) {
      this.location = location;
    }
  }

  public static final class Entry {
    public final String icon, about;
    public final int group;

    Entry(String icon, int group, String about) {
      this.icon = icon;
      this.group = group;
      this.about = about;
    }
  }
}
