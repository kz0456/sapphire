package dev.sui.feature.labels;

import dev.sui.Sui;
import dev.sapphire.compat.GlStateManager;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.entity.Entity;
import org.lwjgl.opengl.GL11;

/**
 * Holds the labels of the world's entities back until the rest of the world is drawn.
 *
 * <p>A label drawn between the entities would either cut out what is drawn behind it later, or be painted over by it.
 */
public final class LabelQueue {
  private static final List<Label> LABELS = new ArrayList<>();
  private static final MethodHandle KEEP_COLOURS = findKeepColours();

  /**
   * Whether the world's entities are being drawn. Labels elsewhere, such as in the inventory, are drawn right away.
   */
  private static boolean collecting;
  private static boolean fog;
  private static float partialTicks;

  private LabelQueue() { }

  /**
   * Invoked before the world's entities are drawn.
   */
  public static void begin(float partialTicks) {
    LABELS.clear();
    LabelQueue.partialTicks = partialTicks;
    fog = GL11.glIsEnabled(GL11.GL_FOG);
    collecting = true;
  }

  /**
   * Invoked after the world's entities were drawn.
   */
  public static void end() {
    collecting = false;
  }

  /**
   * Draws the label at the end of the world, or right away outside of it.
   */
  static void add(LabelsModule card, FontRenderer font, float viewPitch, float viewYaw, Entity owner, String text,
      double x, double y, double z) {
    Label label = new Label(card, font, viewPitch, viewYaw, owner, text, x, y, z);
    if (collecting) LABELS.add(label);
    else label.paint();
  }

  /**
   * Draws the labels that were held back, the furthest first.
   *
   * <p>Must be called before the world's depth is cleared for the hand.
   */
  public static void draw() {
    if (LABELS.isEmpty()) return;
    Minecraft mc = Minecraft.getMinecraft();
    keepColours(true);
    // labels have the light and fog of their entity
    mc.entityRenderer.enableLightmap(partialTicks);
    if (fog) GlStateManager.enableFog();
    try {
      LABELS.sort((a, b) -> Double.compare(b.distance, a.distance));
      for (Label label : LABELS) {
        int light = label.owner.isBurning() ? 0xF000F0 : label.owner.getBrightnessForRender(partialTicks);
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, light & 0xFFFF, light >>> 16);
        label.paint();
      }
    } catch (Throwable error) {
      Sui.reportOnce("nametag draw", error);
    } finally {
      LABELS.clear();
      GlStateManager.disableFog();
      GlStateManager.disableLighting();
      mc.entityRenderer.disableLightmap(partialTicks);
      keepColours(false);
    }
  }

  private static MethodHandle findKeepColours() {
    try {
      return MethodHandles.publicLookup().findStatic(Class.forName("yt.ren.astatine.render.FinalPicture"), "nametag",
          MethodType.methodType(void.class, boolean.class));
    } catch (Throwable missing) {
      return null;
    }
  }

  /**
   * Invoked before and after labels are drawn, as they can keep their colors under Color Grading.
   */
  private static void keepColours(boolean begin) {
    if (KEEP_COLOURS == null) return;
    try {
      KEEP_COLOURS.invokeExact(begin);
    } catch (Throwable error) {
      Sui.reportOnce("nametag colors", error);
    }
  }

  private static final class Label {
    private final LabelsModule card;
    private final FontRenderer font;
    private final float viewPitch, viewYaw;
    private final Entity owner;
    private final String text;
    private final double x, y, z, distance;

    Label(LabelsModule card, FontRenderer font, float viewPitch, float viewYaw, Entity owner, String text,
        double x, double y, double z) {
      this.card = card;
      this.font = font;
      this.viewPitch = viewPitch;
      this.viewYaw = viewYaw;
      this.owner = owner;
      this.text = text;
      this.x = x;
      this.y = y;
      this.z = z;
      distance = x * x + y * y + z * z;
    }

    void paint() {
      LabelPainter.paint(card, font, viewPitch, viewYaw, owner, text, x, y, z);
    }
  }
}
