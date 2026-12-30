package dev.sui.render;

/**
 * Finds the armor stands that are only a name.
 *
 * <p>Servers build floating text ("holograms") from invisible armor stands that carry nothing, and a lobby can have
 * hundreds of them. Has no game classes, so that it can be tested by itself.
 */
public final class BareStands {
  /**
   * Whether these stands are skipped.
   *
   * <p>The picture is the same either way, so this is only for comparisons ({@code -Dsapphire.bareStands.off=true}).
   */
  public static volatile boolean enabled = !Boolean.getBoolean("sapphire.bareStands.off");

  private BareStands() {}

  /**
   * Whether the stand has nothing to draw but its name.
   *
   * <p>It must be invisible, also to a spectator or a teammate who sees invisible entities as a ghost, and all of its
   * slots must be empty.
   */
  public static boolean nameOnly(boolean invisible, boolean hiddenFromViewer, Object[] carried) {
    if (!invisible || !hiddenFromViewer) return false;
    if (carried != null) for (Object item : carried) if (item != null) return false;
    return true;
  }
}
