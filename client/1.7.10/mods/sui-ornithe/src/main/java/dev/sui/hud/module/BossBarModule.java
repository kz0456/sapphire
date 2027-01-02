package dev.sui.hud.module;

import dev.sapphire.text.T;
import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.Anchor;
import dev.sui.hud.Setting;
import dev.sui.mixin.GuiIngameBossInvoker;
import net.minecraft.client.gui.Gui;
import dev.sapphire.compat.Compat;
import dev.sapphire.compat.GlStateManager;
import net.minecraft.entity.boss.BossStatus;
import org.lwjgl.opengl.GL11;

/**
 * Shows the boss bar as a HUD element that can be moved, scaled or hidden.
 *
 * <p>The game's own drawing runs inside this box, so a bar that a server styles through Envoy moves along with it. While
 * the module is off, no boss bar is drawn at all. The default place is the game's own.
 */
public final class BossBarModule extends AbstractHudModule {
  private static final int BAR = 182;
  private static final String SAMPLE = "Ender Dragon";
  private static volatile BossBarModule instance;

  private final Setting.Toggle showBar = grouped("Display", add(new Setting.Toggle("Show bar", true, "Draw the health bar")));
  private final Setting.Toggle showName = grouped("Display", add(new Setting.Toggle("Show name", true, "Draw the boss name above the bar")));
  private final Setting.Toggle guiScale = grouped("Display", add(new Setting.Toggle("Minecraft GUI scale", true,
      "The bar keeps the size Minecraft draws it at and changes with GUI scale. Off: it follows HUD scale like the other boxes")));

  /**
   * Whether a boss bar is up this frame.
   *
   * <p>Set where the game would draw its own.
   */
  private boolean showing;

  @Override protected boolean pixelArt() { return true; }

  public BossBarModule() {
    // the box starts one row under the name, so that at the default place the name is at y 2 and the bar at y 12 like
    // in the game
    super("Boss bar", true, Anchor.TOP_CENTER, 0, 1, BAR, 16);
    background.makeDefault(false);
    instance = this;
  }

  /**
   * Invoked once per frame where the game would draw its boss bar.
   *
   * @return Whether this module shows or hides the bar, or false to leave it to the game.
   */
  public static boolean takesOver() {
    BossBarModule m = instance;
    if (m == null || m.serverBlocked()) return false;
    boolean on = m.enabled();
    if (on && m.mc.gameSettings.showDebugInfo) return false;
    boolean up = active();
    m.showing = on && up;
    // the bar's timer runs down once per frame here, whether or not the box is drawn
    if (up) BossStatus.statusBarTime--;
    return true;
  }

  private static boolean active() {
    return BossStatus.bossName != null && BossStatus.statusBarTime > 0;
  }

  /**
   * Whether a boss is up and at least one of the two parts is on.
   */
  boolean live() {
    return showing && BossStatus.bossName != null && (showBar.get() || showName.get());
  }

  @Override protected boolean nothingToShow() { return !live(); }

  @Override protected boolean padded() { return false; }

  @Override protected boolean guiScaled() { return guiScale.get(); }

  /**
   * One GUI unit under the anchor at any scale, which at scale 1 puts the name and the bar where the game draws them.
   */
  @Override protected double rowShift(float drawnScale) { return -(double) (1.0f / drawnScale) + (double) (1.0f / scale()); }

  /**
   * How far the name sticks out on each side of the bar.
   */
  @Override protected float reach() {
    if (!live() || !showName.get()) return 0;
    return Math.max(0, (mc.fontRendererObj.getStringWidth(BossStatus.bossName) - BAR) / 2f);
  }

  @Override public float minScale() { return .5f; }

  @Override public float maxScale() { return 1.5f; }

  @Override
  protected void draw(float partialTicks, boolean editor) {
    if (mc.ingameGUI == null) return;
    boolean bar = showBar.get(), name = showName.get();
    if (live()) {
      if (bar && name) vanilla();
      else parts(bar, name, BossStatus.bossName, BossStatus.healthScale);
    } else if (editor) {
      // GuiIngame draws its icons behind the editor background when depth testing is on
      boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
      if (depth) GlStateManager.disableDepth();
      try {
        parts(bar, name, T.t(SAMPLE), 1f);
      } finally {
        if (depth) GlStateManager.enableDepth();
      }
    }
  }

  /**
   * Runs the game's own drawing, moved onto this box.
   *
   * <p>It draws from x (width / 2 - 91), with the name at y 2 and the bar at y 12.
   */
  private void vanilla() {
    int left = Compat.scaled(mc).getScaledWidth() / 2 - BAR / 2;
    int time = BossStatus.statusBarTime;
    GlStateManager.pushMatrix();
    try {
      GlStateManager.translate(-left, -3, 0);
      GlStateManager.color(1f, 1f, 1f, 1f);
      mc.getTextureManager().bindTexture(Gui.icons);
      // the game only draws while its timer runs, and takesOver has already counted this frame
      BossStatus.statusBarTime = Math.max(1, time);
      ((GuiIngameBossInvoker) mc.ingameGUI).sui$renderBossHealth();
    } finally {
      BossStatus.statusBarTime = time;
      GlStateManager.popMatrix();
    }
  }

  /**
   * Draws the bar and the name separately, at the places the game uses.
   */
  private void parts(boolean bar, boolean name, String text, float health) {
    GlStateManager.color(1f, 1f, 1f, 1f);
    GlStateManager.enableBlend();
    if (bar) {
      mc.getTextureManager().bindTexture(Gui.icons);
      mc.ingameGUI.drawTexturedModalRect(0, 9, 0, 74, BAR, 5);
      mc.ingameGUI.drawTexturedModalRect(0, 9, 0, 74, BAR, 5);
      int filled = (int) (Math.max(0f, Math.min(1f, health)) * (BAR + 1));
      if (filled > 0) mc.ingameGUI.drawTexturedModalRect(0, 9, 0, 79, filled, 5);
    }
    if (name && text != null)
      mc.fontRendererObj.drawStringWithShadow(text, BAR / 2 - mc.fontRendererObj.getStringWidth(text) / 2, -1, 0xFFFFFF);
    GlStateManager.color(1f, 1f, 1f, 1f);
  }
}
