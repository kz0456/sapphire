package dev.sui.hud;

import dev.sapphire.replay.HudValues;
import dev.sapphire.replay.ReplayMods;
import dev.sapphire.replay.ReplayState;
import dev.sui.Sui;
import dev.sui.hud.module.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Mouse;

/**
 * Owns the modules and draws them.
 */
public final class HudManager {
  private static volatile float partialTicks;
  private final Minecraft mc = Minecraft.getMinecraft();
  private final List<AbstractHudModule> modules = new ArrayList<>();
  private final Map<AbstractHudModule, HudElement> nativeElements = new IdentityHashMap<>();
  private boolean editorOpen;
  private final DirectionModule direction = new DirectionModule();
  private final java.util.function.Consumer<ScaledResolution> cachedPaint =
      resolution -> paintModules(resolution, partialTicks, false, true);
  private final CpsModule cps;
  private final KeystrokesModule keystrokes;
  private ComboModule combo;
  private ReachModule reach;
  private ToggleSprintModule sprint;
  private final MediaPlayerModule media = new MediaPlayerModule();

  /**
   * Whether the time spent on the HUD is logged every 600 frames, which is when config/sui-hudprofile exists.
   */
  private final boolean profile = new java.io.File(Minecraft.getMinecraft().mcDataDir, "config/sui-hudprofile").exists();
  private long guiStart, guiNanos;
  private long profileNanos;
  private int profileFrames, profileDrawn;

  public HudManager() {
    cps = new CpsModule();
    keystrokes = new KeystrokesModule(cps, HudManager::held);
    modules.add(keystrokes); modules.add(cps); modules.add(new FpsModule()); modules.add(new CoordinatesModule());
    modules.add(new ArmourModule()); modules.add(new PotionModule()); modules.add(direction); modules.add(new ToggleSprintModule()); modules.add(new PotionCounterModule()); modules.add(new PearlCooldownModule()); modules.add(new ResourcePacksModule()); modules.add(new PingModule()); modules.add(new ComboModule()); modules.add(new ReachModule()); modules.add(new CooldownsModule()); modules.add(new ScoreboardModule()); modules.add(new BossBarModule()); modules.add(new GuiBlurModule()); modules.add(new TeamHudModule()); modules.add(new dev.sui.feature.duelinfo.DuelInfoModule());
    modules.add(media);
    try { modules.addAll(dev.sui.feature.Features.create()); } catch (Throwable error) { Sui.reportOnce("feature modules", error); }
    for (AbstractHudModule module : modules) {
      if (module instanceof ComboModule) combo = (ComboModule) module;
      else if (module instanceof ReachModule) reach = (ReachModule) module;
      else if (module instanceof ToggleSprintModule) sprint = (ToggleSprintModule) module;
    }
  }

  /**
   * Invoked when a key or mouse button went down, as the game reads it from its input queue.
   */
  public void keyPress(int keyCode) {
    followReplay();
    if (keyCode >= 256 && sprint != null) sprint.characterPress(keyCode);
    cps.press(keyCode);
    media.key(keyCode);
  }

  /**
   * Invoked for every left click in the world, before the game handles it.
   */
  public void leftClick() {
    cps.click();
    if (combo != null && (combo.enabled() || combo.onlyRecorded())) combo.click();
    if (reach != null && (reach.enabled() || reach.onlyRecorded())) reach.click();
  }

  /**
   * Handles a left click while chat is open.
   *
   * @return Whether a box used it.
   */
  public boolean chatClick() {
    try { return media.click(); }
    catch (Throwable error) { Sui.reportOnce("media buttons", error); return false; }
  }

  /**
   * Invoked for the mouse wheel while chat is open.
   *
   * @return Whether a box used it.
   */
  public boolean chatWheel(int direction) {
    try { return media.wheel(direction); }
    catch (Throwable error) { Sui.reportOnce("media buttons", error); return false; }
  }

  public void tick() {
    followReplay();
    if (ReplayState.active) GameClock.replayTick();
    if (recording != HudValues.recording) {
      recording = HudValues.recording;
      // what only worked for the recording stops
      if (!recording) for (AbstractHudModule module : modules) if (module.alwaysRecorded() && !module.enabled()) module.enabled(module.userEnabled());
    }
    try { FontReloads.listen(mc); } catch (Throwable error) { Sui.reportOnce("font reloads", error); }
    for (int i = 0, n = modules.size(); i < n; i++) {
      AbstractHudModule module = modules.get(i);
      if (module.enabled())
        try { module.tick(); }
        catch (Throwable error) { module.enabled(false); Sui.reportOnce("module tick: " + module.name(), error); }
      else if (module.onlyRecorded())
        try { module.tickForRecording(); }
        catch (Throwable error) { Sui.reportOnce("module tick for a recording: " + module.name(), error); }
      else if (module == sprint && !module.fromRecording()) sprint.releaseInputs();
    }
    if (ReplayState.active) showRecorded(true);
    else if (HudValues.recording) record();
  }

  /**
   * Records what a replay cannot work out by itself.
   */
  private void record() {
    StringBuilder flipped = null;
    boxes.setLength(0);
    for (int i = 0, n = modules.size(); i < n; i++) {
      AbstractHudModule module = modules.get(i);
      if (module.held()) (flipped == null ? flipped = new StringBuilder() : flipped.append('\n')).append(module.name());
      if (module.hasHud()) module.mark(boxes);
      if (module.recordedAs() < 0) continue;
      boolean shown = false;
      try {
        shown = (module.enabled() ? module.shownOnHud() || module.alwaysRecorded() && !module.serverBlocked() : module.onlyRecorded())
            && !module.nothingToShow();
        // the keystrokes show the clicks too
        if (module == cps) shown |= keystrokes.enabled() && keystrokes.shownOnHud();
        module.record(shown);
      } catch (Throwable error) { Sui.reportOnce("module record: " + module.name(), error); }
    }
    try {
      dev.sui.feature.online.SapphireOnlineModule online = dev.sui.feature.Features.get(dev.sui.feature.online.SapphireOnlineModule.class);
      dev.sui.social.SapphireNet.record(online != null && online.enabled());
    } catch (Throwable error) { Sui.reportOnce("badges record", error); }
    try { dev.sui.feature.chat.ChatModule.record(); }
    catch (Throwable error) { Sui.reportOnce("chat record", error); }
    String told = HudValues.shown(HudValues.MODS);
    if (told == null || !told.contentEquals(boxes)) HudValues.show(HudValues.MODS, boxes.toString());
    HudValues.show(HudValues.HELD, flipped == null ? null : flipped.toString());
  }

  /**
   * The boxes of the mods that are on, one line each.
   */
  private final StringBuilder boxes = new StringBuilder();
  private int recordedRevision;
  private String flipped;
  private List<String> flippedNames = Collections.emptyList();

  /**
   * Updates the recorded boxes of a replay.
   *
   * @param always Whether to update when nothing new was recorded, for what runs on by itself.
   */
  private void showRecorded(boolean always) {
    if (!always && recordedRevision == HudValues.revision) return;
    recordedRevision = HudValues.revision;
    for (int i = 0, n = modules.size(); i < n; i++) {
      AbstractHudModule module = modules.get(i);
      if (module.recordedAs() >= 0) module.readRecorded();
      if (module.inReplay()) ReplayMods.add(module.name(), false);
      else if (module.hasHud() && (module.recordedAs() >= 0 || !module.offInReplay())) ReplayMods.off(module.name(), module.couldBeInReplay());
    }
    if (!always) HudCache.dirty = true;
  }

  /**
   * The HUD's units in the picture of a replay, or null if it was not drawn yet.
   */
  private HudSpace sceneSpace;

  public HudSpace sceneSpace() { return sceneSpace; }

  private int lookRevision;

  private boolean recording;
  private int replayGeneration;

  private void followReplay() {
    int now = ReplayState.generation;
    if (now == replayGeneration) return;
    replayGeneration = now;
    for (AbstractHudModule module : modules)
      try { module.replayJumped(); } catch (Throwable error) { Sui.reportOnce("replay jump: " + module.name(), error); }
    HudCache.dirty = true;
  }

  /**
   * Invoked at the start of vanilla's GUI pass, for profiling.
   */
  public void guiBegin() { if (profile) guiStart = System.nanoTime(); }

  /**
   * Invoked at the end of vanilla's GUI pass, just before the HUD is drawn.
   */
  public void guiEnd() { if (profile && guiStart != 0L) { guiNanos += System.nanoTime() - guiStart; guiStart = 0L; } }

  public void render(float partialTicks) { render(partialTicks, false); }

  public void render(float partialTicks, boolean editor) {
    HudManager.partialTicks = partialTicks;
    followReplay();
    if (ReplayState.active) showRecorded(false);
    if (lookRevision != ReplayMods.revision) {
      lookRevision = ReplayMods.revision;
      HudCache.dirty = true;
    }
    if (!editor) {
      updateHolds();
      // right clicks are read here once per frame, as the game repeats its own handling while the button is held
      if (!ReplayState.active && (cps.enabled() || keystrokes.enabled())) try { cps.frame(); } catch (Throwable error) { Sui.reportOnce("CPS right click", error); }
      // the sprint and sneak keys too, as a tap can be shorter than a tick
      if (sprint != null && sprint.enabled()) try { sprint.frame(); } catch (Throwable error) { Sui.reportOnce("toggle sprint keys", error); }
    }
    // the HUD editor draws its own preview of every box, which the live HUD would show through
    if (editorOpen && !editor) return;
    if (mc.gameSettings.showDebugInfo && !editor) return;
    if (mc.displayWidth <= 0 || mc.displayHeight <= 0) return;
    ScaledResolution resolution = new ScaledResolution(mc);
    if (!editor && media.pointerMoved(space(resolution))) HudCache.dirty = true;
    if (!editor && HudCache.active()) {
      HudCache.draw(resolution, cachedPaint);
      // the compass and the keystrokes change every frame, even when the other widgets reuse a cached image
      for (int i = 0, n = modules.size(); i < n; i++) {
        AbstractHudModule module = modules.get(i);
        if (module.everyFrame() && (module.drawn() || module.drawnWhileOff())) paintModule(module, resolution, partialTicks, false, false);
      }
      return;
    }
    paintModules(resolution, partialTicks, editor, false);
  }

  /**
   * Draws what the game's own HUD shows, for the menu that fades its own version in over it.
   */
  public void drawLive(float partialTicks) { paintModules(new ScaledResolution(mc), partialTicks, false, false); }

  private void paintModule(AbstractHudModule module, ScaledResolution resolution, float partialTicks, boolean editor, boolean cached) {
    try {
      module.render(resolution, partialTicks, editor);
      if (ReplayState.scene && !editor) {
        sceneSpace = space(resolution);
        float[] at = module.box(sceneSpace).drawnBounds(sceneSpace);
        if (at[2] > 0 && at[3] > 0 && module.shownOnHud() && !module.nothingToShow()) ReplayMods.drawn(module.name(), at);
      }
      if (cached) HudCache.mark(module.paintedBounds(resolution), resolution);
    } catch (Throwable error) {
      // the content of a file must not switch off the player's module
      if (module.fromRecording()) module.unreadable();
      else module.enabled(false);
      Sui.reportOnce("module render: " + module.name(), error);
    }
  }

  private void paintModules(ScaledResolution resolution, float partialTicks, boolean editor, boolean cached) {
    long started = profile ? System.nanoTime() : 0L;
    int drawn = 0;
    if (ReplayState.scene && !editor) ReplayMods.drawn().clear();
    for (int i = 0, n = modules.size(); i < n; i++) {
      AbstractHudModule module = modules.get(i);
      if (cached && module.everyFrame()) continue;
      if ((editor || module.drawn() || module.everyFrame() && module.drawnWhileOff()) && module.hasHud()) {
        paintModule(module, resolution, partialTicks, editor, cached);
        drawn++;
      }
    }
    if (profile && !editor) {
      profileNanos += System.nanoTime() - started;
      profileDrawn += drawn;
      if (++profileFrames >= 600) {
        try {
          String line = String.format(java.util.Locale.ROOT, "HUD pass: %.1f us/frame CPU, %.1f modules drawn/frame; vanilla GUI pass: %.1f us/frame (600 frames)%n",
              profileNanos / 600.0 / 1000.0, profileDrawn / 600.0, guiNanos / 600.0 / 1000.0);
          guiNanos = 0L;
          java.nio.file.Files.write(new java.io.File(mc.mcDataDir, "config/sui-hudprofile.log").toPath(), line.getBytes("UTF-8"),
              java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (Throwable ignored) { }
        profileNanos = 0L; profileDrawn = 0; profileFrames = 0;
      }
    }
  }

  /**
   * Flips the visibility of the boxes whose hold key is down while no screen is open, and switches it for those whose
   * toggle key was pressed.
   *
   * <p>Read every frame, so that the box follows the key at once. Only the toggle key's choice is saved.
   */
  private void updateHolds() {
    boolean free = mc.currentScreen == null && !ReplayState.active;
    boolean changed = false;
    String then = HudValues.replayed(HudValues.HELD);
    if (then != flipped) {
      flipped = then;
      flippedNames = then == null ? Collections.<String>emptyList() : Arrays.asList(then.split("\n"));
    }
    for (int i = 0, n = modules.size(); i < n; i++) {
      AbstractHudModule m = modules.get(i);
      if (then != null) {
        if (m.hasHud() && m.held(flippedNames.contains(m.name()))) changed = true;
        continue;
      }
      int toggle = m.toggleKeyCode();
      // a press while a screen is open is read too, so that it does not count once the screen closes
      if (toggle != 0 && m.togglePressed(keyDown(toggle)) && free && m.enabled()) {
        m.hudVisible(!m.hudVisible());
        if (Sui.config() != null) Sui.config().save(this);
        changed = true;
      }
      int code = m.holdKeyCode();
      if (code == 0 && !m.held()) continue;
      if (m.held(free && code != 0 && keyDown(code))) changed = true;
    }
    if (changed) HudCache.dirty = true;
  }

  private static boolean keyDown(int code) {
    try {
      return code < 0 ? Mouse.isButtonDown(code + 100) : org.lwjgl.input.Keyboard.isKeyDown(code);
    } catch (Throwable notReady) {
      return false;
    }
  }

  /**
   * Whether a key is held in this frame, which the game's own state only follows at the next tick.
   */
  private static boolean held(KeyBinding binding) {
    int code = binding.getKeyCode();
    return ReplayState.active || code == 0 || code >= 256 ? binding.isKeyDown() : keyDown(code);
  }

  /**
   * Returns the partial ticks of the latest frame.
   */
  public static float partialTicks() { return partialTicks; }

  private static HudSpace space;
  private static volatile boolean guiUnitOffsets, wholeScales;

  public static HudSpace space() {
    return space(new ScaledResolution(Minecraft.getMinecraft()));
  }

  /**
   * Returns the HUD's units for the current window.
   */
  public static HudSpace space(ScaledResolution r) {
    Minecraft mc = Minecraft.getMinecraft();
    int mode = dev.sui.config.GlobalOptions.hudScale;
    HudSpace s = space;
    if (s == null || !s.same(mc.displayWidth, mc.displayHeight, r.getScaleFactor(), mode))
      space = s = new HudSpace(mc.displayWidth, mc.displayHeight, r.getScaleFactor(), mode);
    if (guiUnitOffsets && Sui.hud() != null) {
      // done here as the window and its GUI scale are only certain once something is drawn
      guiUnitOffsets = false;
      for (AbstractHudModule module : Sui.hud().modules) module.offsetFromGuiUnits(s);
    }
    if (wholeScales && Sui.hud() != null) {
      wholeScales = false;
      for (AbstractHudModule module : Sui.hud().modules) module.wholeScale(s);
    }
    return s;
  }

  /**
   * Sets whether the loaded layout has offsets in GUI units, as configs older than version 5 do.
   */
  public static void offsetsInGuiUnits(boolean old) { guiUnitOffsets = old; }

  /**
   * Sets whether the loaded layout has scales that were drawn rounded to whole pixels, as configs older than version 6 do.
   */
  public static void scalesInWholePixels(boolean old) { wholeScales = old; }

  /**
   * Returns the format version of the layout, which is an older one until the first drawn frame has converted it.
   */
  public static int layoutVersion() { return guiUnitOffsets ? 4 : wholeScales ? 5 : 6; }

  /**
   * Returns every box that the HUD editor can move.
   */
  public List<HudElement> editorElements() {
    List<HudElement> out = new ArrayList<>();
    for (AbstractHudModule module : modules) {
      if (!module.placeable() || !module.enabled()) continue;
      HudElement e = nativeElements.get(module);
      if (e == null) nativeElements.put(module, e = new NativeHudElement(module));
      out.add(e);
    }
    return out;
  }

  public boolean editorOpen() { return editorOpen; }

  /**
   * Invoked when the HUD editor opened or closed.
   */
  public void editorOpen(boolean open) {
    if (editorOpen == open) return;
    editorOpen = open;
    HudCache.dirty = true;
  }

  /**
   * Adds a module after the others were created.
   */
  public void add(AbstractHudModule module) { modules.add(module); }

  public void remove(AbstractHudModule module) {
    modules.remove(module);
    nativeElements.remove(module);
    HudCache.dirty = true;
  }

  public AbstractHudModule find(String name) { for (AbstractHudModule m : modules) if (m.name().equals(name)) return m; return null; }
  public List<AbstractHudModule> modules() { return Collections.unmodifiableList(modules); }
}
