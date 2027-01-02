package dev.sui.hud.module;

import dev.sapphire.text.T;
import dev.sapphire.replay.ReplayState;
import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.Anchor;
import dev.sui.hud.GameClock;
import dev.sui.hud.Setting;
import dev.sui.render.Draw;
import dev.sui.render.Shapes;
import dev.sui.sapphire.Gfx;
import java.util.function.Predicate;
import net.minecraft.client.settings.KeyBinding;

/**
 * Shows WASD with optional mouse buttons and space bar.
 *
 * <p>Each key is a rounded box of its own in the background color of the module, and fades to the pressed color while it
 * is held.
 */
public final class KeystrokesModule extends AbstractHudModule {
  private static final int DEFAULT_KEY = 18, GAP = 1;
  private static final float CPS_SCALE = .6f;
  private final CpsModule clicks;
  private final Predicate<KeyBinding> keyDown;
  private final Setting.Slider keySize = grouped("Keys shown", add(new Setting.Slider("Key size", DEFAULT_KEY, 10, 32, .5f)));
  private final Setting.Toggle movementKeys = grouped("Keys shown", add(new Setting.Toggle("Show movement keys", true)));
  private final Setting.Toggle arrows = grouped("Keys shown", add(new Setting.Toggle("Movement arrows", false, "Show arrows in the movement boxes")));
  private final Setting.Slider fadeTime = grouped("Pressed keys", adv(new Setting.Slider("Fade duration (ms)", 75, 0, 500, 1)));
  private final Setting.Slider lineThickness = grouped("Keys shown", adv(new Setting.Slider("Space bar thickness", 1, 1, 4.25f, .25f)));
  private final Setting.Color pressedColor = grouped("Pressed keys", adv(new Setting.Color("Pressed color", 0x6FFFFFFF, "Key background while the key is held")));
  private final Setting.Color pressedText = grouped("Pressed keys", adv(new Setting.Color("Pressed text color", 0xFF000000, "Letter colour while the key is held")));
  private final Setting.Toggle mouseButtons = grouped("Keys shown", add(new Setting.Toggle("Show mouse buttons", true, "Add left and right click boxes")));
  private final Setting.Toggle spaceBar = grouped("Keys shown", add(new Setting.Toggle("Show space bar", true, "Add a jump bar under the movement keys")));
  private final Setting.Toggle leftCps = grouped("Mouse buttons", add(new Setting.Toggle("Left click CPS", false)));
  private final Setting.Toggle rightCps = grouped("Mouse buttons", add(new Setting.Toggle("Right click CPS", false)));
  private final Setting.Toggle onlyCps = grouped("Mouse buttons", add(new Setting.Toggle("Click counts only", false)));
  private final float[] fade = new float[7];
  private long last;

  /**
   * The text of each movement key, along with the key code and font it was created for.
   */
  private final String[] keyLabel = new String[4];
  private final int[] keyCode = new int[4];
  private boolean keyFont;
  private float lastKeySize;

  public KeystrokesModule(CpsModule clicks, Predicate<KeyBinding> keyDown) {
    super("Keystrokes", false, Anchor.TOP_LEFT, 0, 0, 3 * DEFAULT_KEY + 2 * GAP, 3.5f * DEFAULT_KEY + 3 * GAP);
    this.clicks = clicks;
    this.keyDown = keyDown;
    background.makeDefault(false);
    textShadow.makeDefault(false);
  }

  @Override protected boolean padded() { return false; }

  //Draw every frame.
  @Override protected boolean everyFrame() { return true; }

  private float mouseTop(float key) {
    return jumpTop(key) + (spaceBar.get() ? key / 2 : 0) + GAP;
  }

  private float jumpTop(float key) {
    return 2 * GAP + (movementKeys.get() ? 2 * key : 0);
  }

  @Override public void tick() {
    float key = keySize.get();
    float bottom = jumpTop(key) - GAP;
    if (spaceBar.get()) bottom = jumpTop(key) + key / 2;
    if (mouseButtons.get()) bottom = mouseTop(key) + key;
    size(3 * key + 2 * GAP, bottom);
  }

  @Override protected void draw(float partialTicks, boolean editor) {
    if (nothingToShow()) return;
    long now = ReplayState.nanos();
    float ms = fadeTime.get();
    float step = last == 0 || ms == 0 || now < last ? 1 : Math.min(1, (now - last) / (ms * 1_000_000f));
    last = now;
    float key = keySize.get(), pitch = key + GAP;
    boolean active = mc.currentScreen == null;
    if (movementKeys.get()) {
      movement(0, "W", "\u25b2", pitch, 0, key, mc.gameSettings.keyBindForward, active, step);
      movement(1, "A", "\u25c0", 0, pitch, key, mc.gameSettings.keyBindLeft, active, step);
      movement(2, "S", "\u25bc", pitch, pitch, key, mc.gameSettings.keyBindBack, active, step);
      movement(3, "D", "\u25b6", pitch * 2, pitch, key, mc.gameSettings.keyBindRight, active, step);
      if (!arrows.get()) {
        keyFont = minecraftFont.get();
        lastKeySize = key;
      }
    }
    if (spaceBar.get()) {
      float y = jumpTop(key);
      boolean down = active && keyDown.test(mc.gameSettings.keyBindJump);
      float t = animate(6, down, step);
      int fill = Draw.lerpColor(backgroundColor.get(), pressedColor.get(), t);
      Draw.rounded(0, y, contentWidth(), y + key / 2, radius.get(), fill);
      if (border.get()) Shapes.roundedOutline(0, y, contentWidth(), y + key / 2, radius.get(), 1, borderColor.get());
      Draw.rect(contentWidth() / 3, y + 3, contentWidth() * 2 / 3, y + 3 + lineThickness.get(),
          down ? pressedText.get() : textColor.get());
    }
    if (mouseButtons.get()) {
      float y = mouseTop(key), half = (contentWidth() - GAP) / 2;
      long millis = GameClock.millis();
      mouse(4, key < 14 ? T.in("click", "L") : T.t("LMB"), 0, y, half, key, active && keyDown.test(mc.gameSettings.keyBindAttack),
          step, leftCps.get(), millis);
      mouse(5, key < 14 ? T.in("click", "R") : T.t("RMB"), half + GAP, y, half, key, active && keyDown.test(mc.gameSettings.keyBindUseItem),
          step, rightCps.get(), millis);
    }
  }

  @Override protected boolean nothingToShow() {
    return !movementKeys.get() && !spaceBar.get() && !mouseButtons.get();
  }

  private void movement(int i, String usual, String arrow, float x, float y, float key,
                        KeyBinding binding, boolean active, float step) {
    String label = arrows.get() ? arrow : name(i, binding, usual, key);
    boolean down = active && keyDown.test(binding);
    keyBackground(i, x, y, key, key, down, step);
    centered(label, x + key / 2, y + (key - lineHeight()) / 2f + 1, down ? pressedText.get() : textColor.get());
  }

  private void mouse(int i, String label, float x, float y, float w, float h, boolean down, float step,
                     boolean showCps, long millis) {
    keyBackground(i, x, y, w, h, down, step);
    int color = down ? pressedText.get() : textColor.get();
    float center = x + w / 2;
    float textHeight = lineHeight();
    float baseline = y + (h - textHeight) / 2 + 1;
    if (onlyCps.get()) {
      centered(Integer.toString(clicks.count(i == 4, millis)), center, baseline, color);
      return;
    }
    if (showCps) {
      String count = Integer.toString(clicks.count(i == 4, millis));
      String rate = count + " CPS";
      if (textWidth(rate) * CPS_SCALE > w - 2) rate = count;
      Gfx.push();
      try {
        Gfx.translate(center, y + h - textHeight + 2);
        Gfx.scale(CPS_SCALE);
        centered(rate, 0, 0, color);
      } finally {
        Gfx.pop();
      }
      baseline = y + (h - textHeight) / 4;
    }
    centered(label, center, baseline, color);
  }

  private void centered(String label, float center, float y, int color) {
    text(label, center - textMiddle(label), y, color);
  }

  private void keyBackground(int i, float x, float y, float w, float h, boolean down, float step) {
    float t = animate(i, down, step);
    Draw.rounded(x, y, x + w, y + h, radius.get(), Draw.lerpColor(backgroundColor.get(), pressedColor.get(), t));
    if (border.get()) Shapes.roundedOutline(x, y, x + w, y + h, radius.get(), 1, borderColor.get());
  }

  /**
   * Returns the name of the bound key, cut to what fits the box (LCONTROL becomes LCO).
   *
   * <p>An unbound key keeps its usual letter.
   */
  private String name(int i, KeyBinding binding, String usual, float width) {
    int code = binding.getKeyCode();
    boolean font = minecraftFont.get();
    if (code != keyCode[i] || font != keyFont || width != lastKeySize || keyLabel[i] == null) {
      keyCode[i] = code;
      String name = code < 0 ? "M" + (code + 101) : code == 0 ? null : org.lwjgl.input.Keyboard.getKeyName(code);
      if (name == null || name.isEmpty()) name = usual;
      if (width < 14) name = name.substring(0, 1);
      while (name.length() > 1 && textWidth(name) > width - 2) name = name.substring(0, name.length() - 1);
      keyLabel[i] = name;
    }
    return keyLabel[i];
  }
  private float animate(int i, boolean down, float step) {
    fade[i] = down ? Math.min(1, fade[i] + step) : Math.max(0, fade[i] - step);
    return fade[i];
  }
}
