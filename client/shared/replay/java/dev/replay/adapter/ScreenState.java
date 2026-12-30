package dev.replay.adapter;

/**
 * The open screen and what is switched on around it.
 *
 * <p>Reused by its owner.
 */
public final class ScreenState {
  public static final int NONE = 0, INVENTORY = 1, CREATIVE = 2, CHAT = 3, PAUSE = 4, CONTAINER = 5, DEATH = 6,
      // values of kind. OTHER is not shown in a replay.
      OTHER = 7, BOOK = 8, SIGN = 9;

  public int kind;

  /**
   * The class name. For information only, it is never loaded.
   */
  public String type = "";
  public boolean debug, hudHidden, tabList, sapphireHudHidden;
  public int creativeTab, chatScroll, dragMode;
  public float creativeScroll;
  public int[] dragSlots = {};
  public String[] texts = {};
  public int[] scrolls = {};
}
