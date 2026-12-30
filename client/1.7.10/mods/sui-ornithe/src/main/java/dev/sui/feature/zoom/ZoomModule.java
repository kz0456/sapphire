package dev.sui.feature.zoom;

import dev.sapphire.replay.ReplayState;
import dev.sui.Sui;
import dev.sui.feature.FeatureModule;
import dev.sui.feature.Features;
import dev.sui.hud.Setting;
import dev.sui.input.KeyLatch;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Keyboard;

/**
 * A spyglass key and a slow cinematic zoom.
 *
 * <p>Both are ramps from 0 to 1 that advance once per client tick, also while the card is off so that they can ease out.
 * Render hooks only read the current state.
 */
public final class ZoomModule extends FeatureModule implements Features.Synced {
  private static final String HOLD = "Hold", SWITCH = "Press to switch";
  private static final float MOST = 500f;

  private final Setting.Choice keyMode = grouped("Keys", add(Setting.tip(new Setting.Choice("Key mode", HOLD, HOLD, SWITCH),
      "Hold: zooms while the key is down. Press to switch: a tap starts and stops it, a longer press zooms until released")));

  private final Setting.Slider power = grouped("Main zoom", add(new Setting.Slider("Magnification", 4, 1, 50, 1,
      "How many times closer the main zoom brings things")));
  private final Setting.Slider inSeconds = grouped("Main zoom", add(new Setting.Slider("Ease-in time", 0.4f, 0, 5, 0.05f,
      "Seconds to reach full magnification; 0 snaps")));
  private final Setting.Slider outSeconds = grouped("Main zoom", add(new Setting.Slider("Ease-out time", 0.4f, 0, 5, 0.05f,
      "Seconds to return to the normal view; 0 snaps")));
  private final Setting.Choice inCurve = grouped("Main zoom", add(Setting.tip(
      new Setting.Choice("Ease-in curve", ZoomRamp.GLIDE, ZoomRamp.CURVES), "Shape of the zoom-in motion")));
  private final Setting.Choice outCurve = grouped("Main zoom", add(Setting.tip(
      new Setting.Choice("Ease-out curve", ZoomRamp.GLIDE, ZoomRamp.CURVES), "Shape of the zoom-out motion")));
  private final Setting.Toggle bigHand = grouped("Main zoom", add(new Setting.Toggle("Magnify held item", true,
      "Scale the hand and held item with the world")));

  private final Setting.Toggle wheel = grouped("Wheel steps", add(new Setting.Toggle("Mouse wheel refines zoom", false,
      "Scroll while zoomed to go closer or further")));
  private final Setting.Toggle keysOnly = grouped("Wheel steps", add(new Setting.Toggle("Refine with keys only", false,
      "Leave the wheel alone and use the step keys instead")));
  private final Setting.Toggle keepSteps = grouped("Wheel steps", add(new Setting.Toggle("Keep wheel steps", false,
      "Start the next zoom at the last stepped magnification")));
  private final Setting.Slider maxSteps = grouped("Wheel steps", add(new Setting.Slider("Max wheel steps", 10, 0, 50, 1,
      "How many steps closer than the base magnification you can go")));
  private final Setting.Slider stepPercent = grouped("Wheel steps", add(new Setting.Slider("Step factor (%)", 150, 100, 500, 1,
      "How much each step multiplies the magnification")));
  private final Setting.Slider glide = grouped("Wheel steps", add(new Setting.Slider("Step glide speed", 70, 0, 100, 1,
      "How fast a step settles; 100 jumps straight there")));

  private final Setting.Slider slowAim = grouped("Aim and camera", add(new Setting.Slider("Slow aim when magnified (%)", 0, 0, 100, 1,
      "How strongly mouse speed drops as you zoom in")));
  private final Setting.Toggle calmBob = grouped("Aim and camera", add(new Setting.Toggle("Steady head-bob", false,
      "Reduce walking bob while zoomed")));
  private final Setting.Slider smoothAim = grouped("Aim and camera", add(new Setting.Slider("Smooth aim while zoomed", 100, 0, 100, 1,
      "Mouse smoothing during the main zoom; 0 turns it off")));

  private final Setting.Slider cinePower = grouped("Cinematic zoom", add(new Setting.Slider("Cinematic zoom magnification", 4, 1, 50, 1,
      "How many times closer the cinematic zoom brings things")));
  private final Setting.Slider cineIn = grouped("Cinematic zoom", add(new Setting.Slider("Cinematic zoom in time", 10, 0, 30, 0.5f,
      "Seconds the cinematic zoom takes to arrive")));
  private final Setting.Slider cineOut = grouped("Cinematic zoom", add(new Setting.Slider("Cinematic zoom out time", 1, 0, 30, 0.5f,
      "Seconds it takes to pull back")));
  private final Setting.Toggle cineHideHud = grouped("Cinematic zoom", add(new Setting.Toggle("Hide HUD in cinematic zoom", true,
      "Clear the screen while the cinematic zoom is active")));

  private final KeyBinding magnifyKey = new KeyBinding("Zoom: magnify", dev.sui.config.Defaults.ZOOM_KEY, "Sapphire");
  private final KeyBinding cinematicKey = new KeyBinding("Zoom: cinematic zoom", Keyboard.KEY_NONE, "Sapphire");
  private final KeyBinding closerKey = new KeyBinding("Zoom: step closer", Keyboard.KEY_NONE, "Sapphire");
  private final KeyBinding backKey = new KeyBinding("Zoom: step back", Keyboard.KEY_NONE, "Sapphire");
  private boolean keysListed;

  private final ZoomRamp mainRamp = new ZoomRamp();
  private final ZoomRamp cineRamp = new ZoomRamp();
  private long ticks;
  private boolean mainOn, cineOn;
  private final KeyLatch mainLatch = new KeyLatch(), cineLatch = new KeyLatch();
  private int steps;
  private float stepNow = 1f, stepBefore = 1f;
  private float lastTotal = 1f;

  /**
   * The bob being drawn right now, where 0 is none, 1 is the world and 2 is the hand.
   */
  private int bobPass;

  public ZoomModule() {
    super("Zoom", true);
  }

  @Override protected boolean offInReplay() { return true; }

  @Override
  public String category() {
    return "VISUALS";
  }

  /**
   * Returns the module whether or not it is switched on, or null when it is not registered.
   *
   * <p>It still eases out while off.
   */
  public static ZoomModule instance() {
    return Features.get(ZoomModule.class);
  }

  @Override
  public void sync() {
    try {
      listKeys();
      step();
    } catch (Throwable error) {
      Sui.reportOnce("zoom tick", error);
    }
  }

  private void listKeys() throws Exception {
    if (keysListed || mc.gameSettings == null) return;
    keysListed = true;
    List<KeyBinding> mine = Arrays.asList(magnifyKey, cinematicKey, closerKey, backKey);
    File options = new File(mc.mcDataDir, "options.txt");
    if (options.isFile()) {
      List<String> lines = Files.readAllLines(options.toPath(), StandardCharsets.UTF_8);
      for (KeyBinding key : mine) {
        // also finds a key saved under its name before the card was renamed
        Integer code = dev.sui.config.CardRenames.savedKeyCode(lines, key.getKeyDescription());
        // a missing or damaged line keeps the default key
        if (code != null) key.setKeyCode(code);
      }
    }
    KeyBinding[] old = mc.gameSettings.keyBindings;
    KeyBinding[] all = Arrays.copyOf(old, old.length + mine.size());
    for (int i = 0; i < mine.size(); i++) all[old.length + i] = mine.get(i);
    mc.gameSettings.keyBindings = all;
    KeyBinding.resetKeyBindingArrayAndHash();
  }

  private void step() {
    ticks++;
    boolean live = enabled() && mc.thePlayer != null && mc.theWorld != null;
    boolean wasMain = mainOn;
    if (!live) {
      mainLatch.end();
      cineLatch.end();
      mainOn = cineOn = false;
      steps = 0;
      drain();
    } else {
      // a screen ends a zoom left on by a tap, as it ends a held one when the game lets go of its keys
      if (mc.currentScreen != null) {
        mainLatch.end();
        cineLatch.end();
      }
      long now = System.currentTimeMillis();
      boolean latch = SWITCH.equals(keyMode.get());
      mainLatch.sample(now, presses(magnifyKey), magnifyKey.getIsKeyPressed(), latch);
      cineLatch.sample(now, presses(cinematicKey), cinematicKey.getIsKeyPressed(), latch);
      mainOn = mainLatch.on();
      cineOn = cineLatch.on();
    }
    while (closerKey.isPressed()) if (mainOn) nudge(1);
    while (backKey.isPressed()) if (mainOn) nudge(-1);
    if (wasMain && !mainOn && !keepSteps.get()) steps = 0;
    clampSteps();

    if (mainRamp.target() != (mainOn ? 1f : 0f)) {
      mainRamp.aim(ticks, mainOn ? 1f : 0f, mainOn ? inSeconds.get() : outSeconds.get(), mainOn ? inCurve.get() : outCurve.get(),
          Math.max(1f, power.get() * stepNow));
    }
    if (cineRamp.target() != (cineOn ? 1f : 0f)) {
      cineRamp.aim(ticks, cineOn ? 1f : 0f, cineOn ? cineIn.get() : cineOut.get(), "Linear");
    }

    stepBefore = stepNow;
    float goal = stepGoal();
    float speed = glide.get() / 100f;
    if (speed >= 0.999f) stepNow = goal;
    else stepNow += (goal - stepNow) * Math.max(0.03f, speed);
    if (Math.abs(goal - stepNow) < 1.0E-4f) stepNow = goal;

    float total = magnification(1f);
    if (Math.abs(total - lastTotal) > 1.0E-4f && mc.renderGlobal != null && mc.theWorld != null) mc.renderGlobal.rebuildDisplayListEntities();
    lastTotal = total;
  }

  private static int presses(KeyBinding key) {
    int presses = 0;
    while (key.isPressed()) presses++;
    return presses;
  }

  private void drain() {
    while (magnifyKey.isPressed()) { /* forget presses made while unusable */ }
    while (cinematicKey.isPressed()) { /* same */ }
  }

  private float stepFactor() {
    return stepPercent.get() / 100f;
  }

  private float stepGoal() {
    return (float) Math.pow(stepFactor(), steps);
  }

  /**
   * Returns the fewest steps allowed, which is the first that reaches 1x.
   */
  private int fewestSteps() {
    double factor = stepFactor();
    if (factor <= 1.0001) return 0;
    return -(int) Math.ceil(Math.log(power.get()) / Math.log(factor) - 1.0E-6);
  }

  private void clampSteps() {
    int most = Math.round(maxSteps.get());
    if (steps > most) steps = most;
    int least = fewestSteps();
    if (steps < least) steps = least;
  }

  private void nudge(int direction) {
    steps += direction;
    clampSteps();
  }

  /**
   * Returns the total world magnification for this frame, where 1 is none.
   */
  public float magnification(float partialTicks) {
    // a replay has the zoom it was recorded with
    if (ReplayState.active) return 1f;
    float stepped = stepBefore + (stepNow - stepBefore) * partialTicks;
    float mainFull = Math.max(1f, power.get() * stepped);
    float main = ZoomRamp.magnification(mainFull, mainRamp.at(ticks, partialTicks), mainRamp.viewAngle());
    float cine = 1f + (cinePower.get() - 1f) * cineRamp.at(ticks, partialTicks);
    float total = main * cine;
    return total < 1f ? 1f : Math.min(MOST, total);
  }

  /**
   * Returns the FOV after zoom.
   *
   * @param worldPass False for the hand pass.
   */
  public float zoomedFov(float fov, float partialTicks, boolean worldPass) {
    if (!worldPass && !bigHand.get()) return fov;
    float total = magnification(partialTicks);
    return total <= 1f ? fov : fov / total;
  }

  /**
   * Invoked with the delta of the mouse wheel.
   *
   * @return Whether it was spent on zoom steps, in which case the game must not see it.
   */
  public boolean takeWheel(int delta) {
    if (delta == 0 || !mainOn || !enabled() || !wheel.get() || keysOnly.get() || mc.currentScreen != null) return false;
    nudge(delta > 0 ? 1 : -1);
    return true;
  }

  /**
   * Returns vanilla's mouse sensitivity, lowered with the magnification.
   */
  public float sensitivity(float vanilla) {
    float total = ReplayState.active ? 1f : lastTotal;
    float strength = slowAim.get() / 100f;
    if (total <= 1.0001f || strength <= 0f) return vanilla;
    float speed = 1f + (1f / total - 1f) * strength;
    float curve = vanilla * 0.6f + 0.2f;
    float slowed = curve * (float) Math.cbrt(speed);
    return (slowed - 0.2f) / 0.6f;
  }

  /**
   * Whether the cinematic camera is forced on.
   */
  public boolean forcesSmoothCamera() {
    return !ReplayState.active && (cineOn || (mainOn && smoothAim.get() > 0f));
  }

  /**
   * Returns the step of the mouse filter, where lower "smooth aim" values follow the mouse faster.
   */
  public float smoothingStep(float vanilla) {
    if (cineOn || !mainOn || smoothAim.get() <= 0f || !(vanilla > 0f) || vanilla >= 1f) return vanilla;
    return (float) Math.pow(vanilla, smoothAim.get() / 100f);
  }

  /**
   * Whether the cinematic zoom hides the HUD.
   */
  public boolean hidesHud() {
    return !ReplayState.active && cineOn && cineHideHud.get();
  }

  public void bobStart(boolean hand) {
    bobPass = hand ? 2 : 1;
  }

  public void bobEnd() {
    bobPass = 0;
  }

  /**
   * Returns the scale of the walking bob being drawn.
   */
  public float bobScale() {
    if (bobPass == 0 || !calmBob.get() || ReplayState.active) return 1f;
    float total = lastTotal;
    if (bobPass == 2 && !bigHand.get()) return 1f;
    return total <= 1.0001f ? 1f : (float) Math.pow(total, -0.75);
  }
}
