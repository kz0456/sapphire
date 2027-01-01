package dev.replay.api;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * What the picture shows, in the preview and in exports.
 */
public final class ViewOptions extends Value {
  public enum Fov { RECORDED, VIEWER }

  private static final ViewOptions DEFAULTS = new ViewOptions(true, true, true, true, true, true, true, true, true,
      true, true, true, true, true, false, Fov.RECORDED, 0, null, null, null, null);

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

  /**
   * The mods to show although they were off, by name.
   */
  public final Set<String> addedMods;

  /**
   * Where boxes of the HUD are instead of their usual place, by the name of their mod.
   */
  public final Map<String, Spot> spots;

  /**
   * Whether torches and fire light up what is near them, or null to go by the Lighting mod.
   */
  public final Boolean lights;

  public ViewOptions(boolean hud, boolean sapphireHud, boolean chat, boolean scoreboard, boolean bossBar,
      boolean titles, boolean actionBar, boolean hotbar, boolean crosshair, boolean nameTags, boolean particles,
      boolean hand, boolean screens, boolean cursor, boolean hudInFreeCamera, Fov fov, int guiScale,
      Collection<String> hiddenMods, Collection<String> addedMods, Map<String, Spot> spots, Boolean lights) {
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
    this.hiddenMods = names(hiddenMods);
    this.addedMods = names(addedMods);
    this.spots = spots == null || spots.isEmpty() ? Collections.<String, Spot>emptyMap() : Collections.unmodifiableMap(new HashMap<>(spots));
    this.lights = lights;
  }

  private static Set<String> names(Collection<String> names) {
    return names == null || names.isEmpty() ? Collections.<String>emptySet() : Collections.unmodifiableSet(new HashSet<>(names));
  }

  public ViewOptions withHud(boolean hud) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights);
  }

  public ViewOptions withSapphireHud(boolean sapphireHud) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights);
  }

  public ViewOptions withChat(boolean chat) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights);
  }

  public ViewOptions withScoreboard(boolean scoreboard) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights);
  }

  public ViewOptions withBossBar(boolean bossBar) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights);
  }

  public ViewOptions withTitles(boolean titles) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights);
  }

  public ViewOptions withActionBar(boolean actionBar) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights);
  }

  public ViewOptions withHotbar(boolean hotbar) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights);
  }

  public ViewOptions withCrosshair(boolean crosshair) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights);
  }

  public ViewOptions withNameTags(boolean nameTags) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights);
  }

  public ViewOptions withParticles(boolean particles) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights);
  }

  public ViewOptions withHand(boolean hand) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights);
  }

  public ViewOptions withScreens(boolean screens) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights);
  }

  public ViewOptions withCursor(boolean cursor) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights);
  }

  public ViewOptions withHudInFreeCamera(boolean hudInFreeCamera) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights);
  }

  public ViewOptions withFov(Fov fov) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights);
  }

  public ViewOptions withGuiScale(int guiScale) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights);
  }

  public ViewOptions withHiddenMods(Set<String> hiddenMods) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights);
  }

  public ViewOptions withAddedMods(Set<String> addedMods) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights);
  }

  public ViewOptions withSpots(Map<String, Spot> spots) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights);
  }

  public ViewOptions withLights(Boolean lights) {
    return new ViewOptions(hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair,
        nameTags, particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights);
  }

  public static ViewOptions defaults() {
    return DEFAULTS;
  }

  @Override
  Object[] values() {
    return new Object[] {hud, sapphireHud, chat, scoreboard, bossBar, titles, actionBar, hotbar, crosshair, nameTags,
        particles, hand, screens, cursor, hudInFreeCamera, fov, guiScale, hiddenMods, addedMods, spots, lights};
  }
}
