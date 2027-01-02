package dev.sui.feature.hurttint;

import dev.sui.Sui;
import dev.sui.feature.oldanimations.OldAnimationsModule;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.entity.EntityLivingBase;
import org.lwjgl.opengl.GL11;

/**
 * Draws the hit color the way 1.7 does, as a second translucent pass over a model that was just drawn.
 *
 * <p>The pass is shaded like the model and only covers what is visible of it, so armor and glints are colored too.
 */
public final class LegacyHitColor {
  private static final float ALPHA = 0.4F;
  private static final MethodHandle KEEP_COLORS = findKeepColors();

  private LegacyHitColor() {}

  /**
   * Whether this replaces the overlay of 1.8.
   */
  public static boolean active() {
    OldAnimationsModule module = OldAnimationsModule.active();
    return module != null && module.hitColor.get();
  }

  /**
   * Colors a model if the entity is hurt or dying.
   */
  public static void draw(ModelBase model, EntityLivingBase entity, float swing, float swingAmount, float partialTicks,
      float age, float yaw, float pitch, float scale) {
    if (entity.hurtTime <= 0 && entity.deathTime <= 0 || !active()) return;

    float light = entity.getBrightness(partialTicks);
    float red = 1F, green = 0F, blue = 0F, alpha = ALPHA;
    HurtTintModule module = HurtTintModule.active();
    if (module != null) {
      int argb = module.overlay(entity, partialTicks);
      if (module.gameColor(entity)) {
        // only the fade is taken from the overlay, as its strength is the one of 1.8
        alpha *= (argb >>> 24) / (float) (HurtTintModule.GAME_FLASH >>> 24);
      } else {
        red = (argb >> 16 & 255) / 255F;
        green = (argb >> 8 & 255) / 255F;
        blue = (argb & 255) / 255F;
        alpha = (argb >>> 24) / 255F;
      }
    }

    texture(false);
    GlStateManager.disableAlpha();
    GlStateManager.enableBlend();
    GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
    GlStateManager.depthFunc(GL11.GL_EQUAL);
    GlStateManager.color(red * light, green * light, blue * light, alpha);
    keepColors(true);
    try {
      model.render(entity, swing, swingAmount, age, yaw, pitch, scale);
    } finally {
      keepColors(false);
      GlStateManager.color(1F, 1F, 1F, 1F);
      GlStateManager.depthFunc(GL11.GL_LEQUAL);
      GlStateManager.disableBlend();
      GlStateManager.enableAlpha();
      texture(true);
    }
  }

  private static void texture(boolean on) {
    GlStateManager.setActiveTexture(OpenGlHelper.lightmapTexUnit);
    if (on) GlStateManager.enableTexture2D();
    else GlStateManager.disableTexture2D();
    GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
    if (on) GlStateManager.enableTexture2D();
    else GlStateManager.disableTexture2D();
  }

  private static MethodHandle findKeepColors() {
    try {
      return MethodHandles.publicLookup().findStatic(Class.forName("yt.ren.astatine.render.FinalPicture"), "hurtFlash",
          MethodType.methodType(void.class, boolean.class));
    } catch (Throwable missing) {
      return null;
    }
  }

  /**
   * Invoked before and after the pass, as it can keep its color under Color Grading.
   */
  private static void keepColors(boolean begin) {
    if (KEEP_COLORS == null) return;
    try {
      KEEP_COLORS.invokeExact(begin);
    } catch (Throwable error) {
      Sui.reportOnce("hit color grading", error);
    }
  }
}
