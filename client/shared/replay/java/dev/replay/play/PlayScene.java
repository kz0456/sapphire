package dev.replay.play;

import dev.replay.adapter.ViewSample;
import dev.replay.api.Clip;
import net.minecraft.client.gui.GuiScreen;

/**
 * The replayed moment, for hooks and the code that draws it.
 *
 * <p>Written by the player session on the client thread. The local player already stands and looks as recorded when a
 * picture is drawn.
 */
public final class PlayScene {
  /**
   * What the live camera really used.
   *
   * <p>The player looks at {@code yaw} and {@code pitch}, and the camera at {@code yaw + yawOffset} and
   * {@code pitch + pitchOffset}. {@code cursor} is whether a mouse pointer was visible.
   */
  public static final ViewSample view = new ViewSample();

  /**
   * The screen the recorded player has open.
   *
   * <p>It is never {@code mc.currentScreen} outside of {@code ReplayState.scene}.
   */
  public static GuiScreen screen;

  /**
   * The recorded window, taken from the last WINDOW entry.
   */
  public static int windowWidth = 1920, windowHeight = 1080, guiScale = 2;
  public static float fovSetting = 70;
  public static boolean viewBob = true;

  /**
   * The clip being shown, used for its volumes. Null if there is none.
   */
  public static Clip clip;

  /**
   * Whether the world is catching up with a jump.
   *
   * <p>No sound may start and nothing is drawn during this.
   */
  public static boolean rolling;

  /**
   * Whether sounds are muted for the viewer. An export ignores this.
   */
  public static boolean muted;

  private PlayScene() {}

  static void reset() {
    view.copyFrom(new ViewSample());
    screen = null;
    clip = null;
    rolling = false;
    muted = false;
  }
}
