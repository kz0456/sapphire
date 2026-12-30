package dev.sui.hud;

/**
 * Whether the entity preview of the inventory is being drawn.
 *
 * <p>This never includes the world drawn behind an open screen.
 */
public final class InventoryModel {
  private static int depth;

  private InventoryModel() {}

  public static void begin() { depth++; }
  public static void end() { depth--; }
  public static boolean drawing() { return depth > 0; }
}
