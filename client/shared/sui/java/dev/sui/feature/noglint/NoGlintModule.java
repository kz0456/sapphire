package dev.sui.feature.noglint;

import dev.sapphire.text.T;
import dev.sui.feature.FeatureModule;
import dev.sui.feature.Features;
import dev.sui.hud.Setting;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import net.minecraft.client.settings.KeyBinding;

/**
 * Turns the enchantment shine off.
 *
 * <p>Every enchanted item is otherwise drawn twice (the item, then the moving shine over it), so in fights full of
 * enchanted armour and swords this saves a lot of drawing. The hooks are shared with Glint distance
 * ({@link dev.sui.render.GlintDistance#skip()}).
 *
 * <p>A key on the card toggles whether the shine is hidden, even while the card is off. Like the Chat Macros keys it is
 * not listed in Controls. Its code is kept in {@code config/sui/glint-key.txt}.
 */
public final class NoGlintModule extends FeatureModule implements Features.Synced {
  private static volatile NoGlintModule instance;

  public final Setting.Toggle hand = add(new Setting.Toggle("Hand and inventory", true,
      "No shine on the item in your hand, the hotbar and items in menus"));
  public final Setting.Toggle world = add(new Setting.Toggle("Players, armour and dropped items", true,
      "No shine on armour and held items of every player (you in third person too), mobs, item frames and items on the ground. This is the part that saves FPS"));
  private final Setting.Key keyRow = grouped("Key", add(new Setting.Key("Glint toggle key", 0,
      "Click, then press a key; pressing it in game hides or shows the enchantment shine. Escape clears it")));

  private int code;
  private KeyBinding key;

  public NoGlintModule() {
    super("No Glint", false);
    instance = this;
    code = loadCode();
    keyRow.bind(new Setting.Key.Binding() {
      @Override public int get() { return code; }

      @Override public void set(int value) {
        if (code == value) return;
        code = value;
        if (key != null) {
          key.setKeyCode(value);
          KeyBinding.resetKeyBindingArrayAndHash();
        }
        saveCode();
      }
    });
  }

  @Override public String category() { return "VISUALS"; }

  /**
   * Returns the module if it is enabled, or null.
   */
  public static NoGlintModule active() {
    NoGlintModule m = instance;
    return m != null && m.enabled() ? m : null;
  }

  /**
   * Handles the toggle key. Called every client tick, even while the card is off.
   *
   * <p>Key presses only count outside of menus.
   */
  @Override
  public void sync() {
    if (key == null) {
      if (mc.gameSettings == null) return;
      key = new KeyBinding("Toggle enchant glint", code, "Sapphire");
      KeyBinding.resetKeyBindingArrayAndHash();
    }
    boolean pressed = false;
    while (key.isPressed()) pressed = true;
    if (!pressed || code == 0 || mc.thePlayer == null) return;
    enabled(!userEnabled());
    try {
      if (dev.sui.Sui.config() != null && dev.sui.Sui.hud() != null) dev.sui.Sui.config().save(dev.sui.Sui.hud());
    } catch (Throwable error) {
      dev.sui.Sui.reportOnce("glint key save", error);
    }
    try {
      if (mc.ingameGUI != null) mc.ingameGUI.setRecordPlaying(T.t(userEnabled() ? "Enchant glint: hidden" : "Enchant glint: shown"), false);
    } catch (Throwable ignored) { }
  }

  private File codeFile() {
    return new File(mc.mcDataDir, "config/sui/glint-key.txt");
  }

  private int loadCode() {
    try {
      File file = codeFile();
      if (file.isFile()) return Integer.parseInt(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).trim());
    } catch (Throwable ignored) { }
    return 0;
  }

  private void saveCode() {
    try {
      File file = codeFile();
      if (!file.getParentFile().isDirectory()) file.getParentFile().mkdirs();
      Files.write(file.toPath(), Integer.toString(code).getBytes(StandardCharsets.UTF_8));
    } catch (Throwable error) {
      dev.sui.Sui.reportOnce("glint key", error);
    }
  }
}
