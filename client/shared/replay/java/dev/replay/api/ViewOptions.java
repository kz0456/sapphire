package dev.replay.api;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * What the picture shows, in the preview and in exports.
 */
public final class ViewOptions extends Value {
  public enum Fov { RECORDED, VIEWER }

  private static final ViewOptions DEFAULTS = new ViewOptions(true, true, true, true, true, true, true, true, true,
      true, true, true, true, true, false, Fov.RECORDED, 0, null);

  public final boolean hud;
  public final boolean sapphireHud;
  public final boolean chat;
  public final boolean scoreboard;
  public final boolean bossBar;
  public final boolean titles;
  public final boolean actionBar;
  public final boolean hotbar;
  public final boolean crosshair;
  public final boolean nameTags;
  public final boolean particles;
  public final boolean hand;
  public final boolean screens;
  public final boolean cursor;
  public final boolean hudInFreeCamera;

  /**
   * {@code VIEWER} uses the viewer's own setting.
   */
  public final Fov fov;

  /**
   * The GUI scale, or 0 for the recorded one scaled to the picture.
   */
  public final int guiScale;

  /**
   * The mods to hide by name.
   *
   * <p>See {@code ReplayMods}.
   */
  public final Set<String> hiddenMods;

  public ViewOptions(boolean hud, boolean sapphireHud, boolean chat, boolean scoreboard, boolean bossBar,
      boolean titles, boolean actionBar, boolean hotbar, boolean crosshair, boolean nameTags, boolean particles,
      boolean hand, boolean screens, boolean cursor, boolean hudInFreeCamera, Fov fov, int guiScale,
      Collection<String> hiddenMods) {
    this.hud = hud;
    this.sapphireHud = sapphireHud;
    this.chat = chat;
    this.scoreboard = scoreboard;
    this.bossBar = bossBar;
    this.titles = titles;
    this.actionBar = actionBar;
    this.hotbar = hotbar;
    this.crosshair = crosshair;
    this.nameTags = nameTags;
    this.particles = particles;
    this.hand = hand;
    this.screens = screens;
    this.cursor = cursor;
    this.hudInFreeCamera = hudInFreeCamera;
    this.fov = fov == null ? Fov.RECORDED : fov;
    this.guiScale = Limits.clamp(guiScale, 0, 16);
    this.hiddenMods = hiddenMods == null || hiddenMods.isEmpty() ? Collections.<String>emptySet()
        : Collections.unmodifiableSet(new HashSet<>(hiddenMods));
  }

  public ViewOptions withHud(boolean hud) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods);
  }

  public ViewOptions withSapphireHud(boolean sapphireHud) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods);
  }

  public ViewOptions withChat(boolean chat) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods);
  }

  public ViewOptions withScoreboard(boolean scoreboard) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods);
  }

  public ViewOptions withBossBar(boolean bossBar) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods);
  }

  public ViewOptions withTitles(boolean titles) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods);
  }

  public ViewOptions withActionBar(boolean actionBar) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods);
  }

  public ViewOptions withHotbar(boolean hotbar) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods);
  }

  public ViewOptions withCrosshair(boolean crosshair) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods);
  }

  public ViewOptions withNameTags(boolean nameTags) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods);
  }

  public ViewOptions withParticles(boolean particles) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods);
  }

  public ViewOptions withHand(boolean hand) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods);
  }

  public ViewOptions withScreens(boolean screens) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods);
  }

  public ViewOptions withCursor(boolean cursor) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods);
  }

  public ViewOptions withHudInFreeCamera(boolean hudInFreeCamera) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods);
  }

  public ViewOptions withFov(Fov fov) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods);
  }

  public ViewOptions withGuiScale(int guiScale) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods);
  }

  public ViewOptions withHiddenMods(Set<String> hiddenMods) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods);
  }

  public static ViewOptions defaults() {
    return DEFAULTS;
  }

  @Override
  Object[] values() {
    return new Object[] {hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair, nameTags,
        particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods};
  }
}
