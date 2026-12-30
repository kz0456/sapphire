package dev.replay.play;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.Timer;
import net.minecraft.world.EnumDifficulty;
import org.lwjgl.opengl.Display;

/**
 * What a replay changes and has to restore.
 */
final class SavedGame {
  private final Timer timer;
  private final Object hud;
  private final String title;
  private final int thirdPersonView, guiScale, renderDistance, particles;
  private final boolean hideGui, debug, profiler, pauseOnLostFocus, viewBobbing, smoothCamera, inventoryHint;
  private final float fov;
  private final EnumDifficulty difficulty;

  SavedGame(Minecraft mc, Game game, Timer instead) {
    GameSettings s = mc.gameSettings;
    thirdPersonView = s.thirdPersonView;
    guiScale = s.guiScale;
    renderDistance = s.renderDistanceChunks;
    particles = s.particleSetting;
    hideGui = s.hideGUI;
    debug = s.showDebugInfo;
    profiler = s.showDebugProfilerChart;
    pauseOnLostFocus = s.pauseOnLostFocus;
    viewBobbing = s.viewBobbing;
    smoothCamera = s.smoothCamera;
    fov = s.fovSetting;
    difficulty = s.difficulty;
    inventoryHint = s.showInventoryAchievementHint;
    title = Display.getTitle();
    hud = game.saveHud();
    timer = game.timer(instead);
    s.hideGUI = false;
    s.showDebugInfo = false;
    s.showDebugProfilerChart = false;
    s.smoothCamera = false;
  }

  void restore(Minecraft mc, Game game) {
    GameSettings s = mc.gameSettings;
    s.thirdPersonView = thirdPersonView;
    s.guiScale = guiScale;
    s.renderDistanceChunks = renderDistance;
    s.particleSetting = particles;
    s.hideGUI = hideGui;
    s.showDebugInfo = debug;
    s.showDebugProfilerChart = profiler;
    s.pauseOnLostFocus = pauseOnLostFocus;
    s.viewBobbing = viewBobbing;
    s.smoothCamera = smoothCamera;
    s.fovSetting = fov;
    s.difficulty = difficulty;
    s.showInventoryAchievementHint = inventoryHint;
    game.timer(timer);
    game.restoreHud(hud);
    if (!title.equals(Display.getTitle())) Display.setTitle(title);
  }
}
