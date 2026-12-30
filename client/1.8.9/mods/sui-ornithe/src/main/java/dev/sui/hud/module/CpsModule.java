package dev.sui.hud.module;

import dev.sapphire.replay.HudValues;
import dev.sapphire.replay.ReplayState;
import dev.sui.hud.Anchor;
import dev.sui.hud.CpsCounter;
import dev.sui.hud.GameClock;
import dev.sui.hud.Setting;
import dev.sui.input.InputRules;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * Counts the clicks of the last second: presses of the attack and use keys with no screen open.
 *
 * <p>They are read from the game's input queue, which includes the left clicks the game drops while an item is in use.
 */
public final class CpsModule extends ValueModule {
  private final CpsCounter counter = new CpsCounter(64), rightCounter = new CpsCounter(64);
  private final Setting.Toggle rightClick = grouped("Display", add(new Setting.Toggle("Right click CPS", false, "Show right clicks too, like 8 | 3 CPS")));

  /**
   * Whether presses reach {@link #press}.
   *
   * <p>The two older ways of counting below are for a game where they do not.
   */
  private boolean pressesSeen;
  private boolean rightDown;

  public CpsModule() { super("CPS", true, Anchor.TOP_RIGHT, -5, 5, "CPS", "12", new Range(50, 1, 0, RED, 15, ORANGE)); }

  /**
   * Invoked when a key or mouse button went down, also with a screen open.
   */
  public void press(int keyCode) {
    pressesSeen = true;
    if (mc.gameSettings == null) return;
    int click = InputRules.click(keyCode, mc.gameSettings.keyBindAttack.getKeyCode(), mc.gameSettings.keyBindUseItem.getKeyCode(),
        mc.currentScreen != null);
    if (click == InputRules.LEFT) counter.click(GameClock.millis());
    else if (click == InputRules.RIGHT) rightCounter.click(GameClock.millis());
  }

  /**
   * Invoked when the game handles a left click, which it does not while an item is in use.
   *
   * <p>Only counted while no press has been seen.
   */
  public void click() {
    if (!pressesSeen) counter.click(GameClock.millis());
  }

  /**
   * Counts a new press of the use key once per frame.
   *
   * <p>Only used while no press has been seen.
   */
  public void frame() {
    if (pressesSeen) return;
    boolean down = false;
    if (mc.currentScreen == null && mc.gameSettings != null) {
      int code = mc.gameSettings.keyBindUseItem.getKeyCode();
      try {
        if (code >= 256) down = mc.gameSettings.keyBindUseItem.isKeyDown();
        else down = code < 0 ? Mouse.isButtonDown(code + 100) : code > 0 && Keyboard.isKeyDown(code);
      } catch (Throwable notReady) {
        down = false;
      }
    }
    if (down && !rightDown) rightCounter.click(GameClock.millis());
    rightDown = down;
  }

  int count(boolean left, long now) {
    // during a hold both HUDs use the same 20-tick window as the attack loop
    if (left && ReplayState.active) {
      String recorded = HudValues.replayed(HudValues.CLICKS);
      if (recorded != null) try { return Integer.parseInt(recorded); } catch (NumberFormatException damaged) { }
    } else if (left) {
      int held = dev.sui.extra.Extras.clicksHeld();
      if (held >= 0) return held;
    }
    return (left ? counter : rightCounter).count(now);
  }

  @Override protected int recordedAs() { return HudValues.CLICKS; }

  /**
   * Records the clicks of an attack loop, as those are not presses that the recording already has.
   */
  @Override protected void record(boolean shown) {
    int held = shown ? dev.sui.extra.Extras.clicksHeld() : -1;
    if (held >= 0) HudValues.show(HudValues.CLICKS, held);
    else HudValues.show(HudValues.CLICKS, null);
  }

  @Override protected void showRecorded(String clicks) { tick(); }

  @Override protected void replayJumped() {
    counter.clear();
    rightCounter.clear();
  }

  @Override public void tick() {
    long now = GameClock.millis();
    int left = count(true, now);
    if (rightClick.get()) value(left, left + " | " + count(false, now));
    else value(left);
  }
}
