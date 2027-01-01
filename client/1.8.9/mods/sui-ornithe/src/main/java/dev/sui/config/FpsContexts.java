package dev.sui.config;

import dev.sui.gui.ModuleMenu;
import dev.sui.gui.PacedScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiContainer;

/**
 * The frame rate caps for particular screens: the main menu, the pause menu, open containers and the HUD editor.
 *
 * <p>The first one that matches the screen decides the cap. With none matching, or that cap set to Off, the normal limit
 * applies.
 *
 * <p>Only applied while the window has focus, so the background limits still decide when it does not.
 */
public final class FpsContexts {
  /**
   * The choices of a row, where "Off" leaves the screen to the normal limit.
   */
  public static final String[] CHOICES = {"Off", "Refresh rate", "30", "60", "90", "120", "144", "240"};

  /**
   * The saved value of "Refresh rate", which is read when the cap is asked for.
   */
  public static final int REFRESH = -1;

  private FpsContexts() {}

  /**
   * Returns the cap for the current screen, or 0 when none matches.
   */
  public static int cap(Minecraft mc) {
    int cap = chosen(mc);
    return cap == REFRESH ? refreshRate() : cap;
  }

  private static int chosen(Minecraft mc) {
    GuiScreen screen = mc.currentScreen;
    if (screen == null) return 0;
    if (screen instanceof PacedScreen) {
      int wanted = ((PacedScreen) screen).framesPerSecond();
      if (wanted > 0) return wanted;
    }
    if (mc.theWorld == null) return GlobalOptions.menuFps;
    if (screen instanceof GuiIngameMenu) return GlobalOptions.pauseFps;
    if (screen instanceof GuiContainer) return GlobalOptions.containerFps;
    if (ModuleMenu.hudEditorOpen()) return GlobalOptions.hudEditorFps;
    return 0;
  }

  /**
   * Returns the player's own frame limit for menus outside a world, or the refresh rate when it is unlimited.
   *
   * <p>Minecraft itself holds every screen outside a world at 30 FPS.
   */
  public static int outsideWorld(Minecraft mc) {
    int limit = mc.gameSettings.limitFramerate;
    if (limit > 0 && limit < FrameRateLimit.UNLIMITED) return Math.max(30, limit);
    return refreshRate();
  }

  /**
   * Returns the cap of a menu outside a world, or {@link #outsideWorld} when that is off.
   */
  public static int menu(Minecraft mc) {
    int cap = cap(mc);
    return cap > 0 ? cap : outsideWorld(mc);
  }

  /**
   * Returns the screen's refresh rate, from 30 to 360, or 144 when it is unknown.
   */
  public static int refreshRate() {
    int hz = 0;
    try {
      hz = org.lwjgl.opengl.Display.getDesktopDisplayMode().getFrequency();
      // that one cuts off the fraction, so at 143.98 Hz the animations would miss a frame every second
      if (org.lwjgl.opengl.Display.getDisplayMode().getFrequency() == hz + 1) hz++;
    } catch (Throwable ignored) {
      // no display mode, use the fallback below
    }
    return hz >= 30 ? Math.min(hz, 360) : 144;
  }

  /**
   * The range of "Max unfocused FPS".
   *
   * <p>The top stays under the unlimited setting, where the game stops pacing frames.
   */
  public static final int UNFOCUSED_MIN = 15, UNFOCUSED_MAX = 240;

  /**
   * Returns the frame rate used in the background when "Limit FPS when unfocused" is on.
   */
  public static int unfocused() {
    return unfocused(GlobalOptions.unfocusedFps);
  }

  /**
   * Limits a saved "Max unfocused FPS" value to the slider's range.
   */
  public static int unfocused(int saved) {
    return Math.max(UNFOCUSED_MIN, Math.min(UNFOCUSED_MAX, saved));
  }

  /**
   * Applies the background limit to the game's own, which it can only lower.
   */
  public static int unfocusedLimit(int current) {
    return Math.min(current, unfocused());
  }

  /**
   * Returns the limit while the window is in the background, which is lowered when "Limit FPS when unfocused" is on.
   */
  public static int background(int own) {
    return GlobalOptions.unfocusedLimit ? unfocusedLimit(own) : own;
  }

  /**
   * Returns the row's index for a saved cap.
   */
  public static int index(int fps) {
    if (fps == REFRESH) return 1;
    for (int i = 2; i < CHOICES.length; i++) if (Integer.parseInt(CHOICES[i]) == fps) return i;
    return 0;
  }

  /**
   * Returns the cap for a row choice.
   */
  public static int value(String choice) {
    if (choice == null || "Off".equals(choice)) return 0;
    return CHOICES[1].equals(choice) ? REFRESH : Integer.parseInt(choice);
  }
}
