package dev.sui.feature.staff;

import dev.sapphire.text.T;
import dev.sui.Sui;
import dev.sui.feature.FeatureModule;
import dev.sui.feature.Features;
import dev.sui.hud.Setting;
import java.io.File;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Keyboard;

/**
 * The Staff Mode card, which holds the sticky nametag options and the X-Ray staff mod.
 *
 * <p>Only listed in the menu while staff mode is on, which Envoy detects from Apollo's staff mod message or the "Mod Mode"
 * tag. X-Ray only works while the server has granted it through Apollo.
 */
public final class StaffModeModule extends FeatureModule implements Features.Synced {
  private static final String STATE = "dev.envoy.module.staff.StaffState";

  public final Setting.Toggle xray = grouped("X-Ray", add(new Setting.Toggle("X-Ray", false,
      "Makes the terrain see-through while ores, spawners, chests and lava stay visible. Only works while the server has granted X-Ray (Apollo staff mods)")));
  public final Setting.Slider opacity = grouped("X-Ray", add(new Setting.Slider("Block opacity", 0.15f, 0.03f, 0.6f, 0.01f, "How solid the terrain stays while X-Ray is on (low = easier to see through)")));
  private final Setting.Toggle[] kinds = new Setting.Toggle[XRayState.NAMES.length];

  /**
   * The two staff keybinds, which only exist in Controls while staff mode is on.
   */
  private static final String[] KEY_LABELS = {"Toggle X-Ray", "Toggle Staff Nametags"};
  private static final int XRAY_KEY = 0, TAGS_KEY = 1;
  private final KeyBinding[] keys = new KeyBinding[KEY_LABELS.length];

  /**
   * The key the player chose for each.
   *
   * <p>Kept in config/sapphire-staff-keys.txt, as Minecraft forgets a bind that is not registered.
   */
  private final int[] chosenCodes = new int[KEY_LABELS.length];
  private boolean keysRegistered, codesLoaded, keyWasDown, started;
  private final java.util.Map<String, Method> stateCalls = new java.util.HashMap<>();

  public StaffModeModule() {
    super("Staff Mode", true);
    for (int i = 0; i < kinds.length; i++)
      kinds[i] = grouped("X-Ray blocks", add(new Setting.Toggle(XRayState.NAMES[i], true, "Show " + XRayState.NAMES[i].toLowerCase() + " in X-Ray")));
  }

  @Override public String category() { return "UTILITY"; }

  /**
   * Whether the card is listed in the menu, which is only while staff mode is on.
   */
  @Override
  public boolean visible() {
    return call("active");
  }

  /**
   * Returns an answer of Envoy's StaffState ("active", "allowsXray", "allowsNametags"), or false if Envoy is missing.
   */
  private boolean call(String method) {
    try {
      Method m = stateCalls.get(method);
      if (m == null) {
        m = Class.forName(STATE, true, getClass().getClassLoader()).getMethod(method);
        stateCalls.put(method, m);
      }
      return Boolean.TRUE.equals(m.invoke(null));
    } catch (Throwable error) {
      return false;
    }
  }

  private boolean xrayOn() {
    return enabled() && xray.get() && call("allowsXray");
  }

  /**
   * Prints a chat line for a keybind press.
   */
  private void announce(String what, boolean on, boolean granted) {
    String note = on && !granted ? " §7" + T.t("(the server has not granted it, so nothing shows yet)") : "";
    say(T.f("%s: %s", T.t(what), (on ? "§a" + T.t("on") : "§c" + T.t("off")) + note));
  }

  private void say(String text) {
    try {
      Minecraft mc = Minecraft.getMinecraft();
      if (mc.thePlayer != null) mc.thePlayer.addChatMessage(new net.minecraft.util.ChatComponentText("§9[Sapphire] §f" + text));
    } catch (Throwable error) {
      Sui.reportOnce("staff key message", error);
    }
  }

  private int wantedMask() {
    int mask = 0;
    for (int i = 0; i < kinds.length; i++) if (kinds[i].get()) mask |= 1 << i;
    return mask;
  }

  @Override
  public void sync() {
    Minecraft mc = Minecraft.getMinecraft();
    if (!started) { started = true; xray.set(false); }
    if (mc.gameSettings != null) {
      loadChosenCodes(mc);
      boolean staffMode = call("active");
      if (staffMode && !keysRegistered) registerKeys(mc);
      else if (!staffMode && keysRegistered) unregisterKeys(mc);
      if (keysRegistered) pollKeys(mc);
    }
    boolean running = xrayOn();
    int mask = wantedMask();
    XRayState.opacity = Math.max(0.03f, Math.min(0.6f, opacity.get()));
    // the terrain mesh differs while X-Ray is on (forced ore faces, ores in the translucent pass)
    // a change of state or categories has to mesh it again
    boolean remesh = running != XRayState.active || (running && mask != XRayState.mask);
    XRayState.mask = mask;
    XRayState.active = running;
    if (remesh) {
      try {
        mc.addScheduledTask(new Runnable() {
          @Override public void run() {
            try {
              if (mc.renderGlobal != null && mc.theWorld != null) mc.renderGlobal.loadRenderers();
            } catch (Throwable error) {
              Sui.reportOnce("x-ray remesh", error);
            }
          }
        });
      } catch (Throwable error) {
        Sui.reportOnce("x-ray remesh", error);
      }
    }
  }

  /**
   * Toggles the "Sticky nametags" switch of this card.
   */
  private void toggleStickyTags() {
    for (dev.sui.hud.Setting<?> setting : settings()) {
      if (setting instanceof Setting.Toggle && "Sticky nametags".equals(setting.name())) {
        Setting.Toggle toggle = (Setting.Toggle) setting;
        toggle.set(!toggle.get());
        announce("Staff nametags", toggle.get(), call("allowsNametags"));
        return;
      }
    }
    say(T.t("Staff nametags: the sticky-nametag switch is missing from this card, so nothing changed"));
  }

  /**
   * Reads the chosen keys once at startup, or from options.txt on the first run with this version.
   */
  private void loadChosenCodes(Minecraft mc) {
    if (codesLoaded) return;
    codesLoaded = true;
    boolean[] found = new boolean[KEY_LABELS.length];
    try {
      File file = new File(mc.mcDataDir, "config/sapphire-staff-keys.txt");
      if (file.isFile()) {
        for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
          int split = line.lastIndexOf('=');
          if (split <= 0) continue;
          String label = line.substring(0, split).trim();
          for (int i = 0; i < KEY_LABELS.length; i++) {
            if (!KEY_LABELS[i].equals(label)) continue;
            try { chosenCodes[i] = Integer.parseInt(line.substring(split + 1).trim()); found[i] = true; } catch (NumberFormatException ignored) { }
          }
        }
      }
      File options = new File(mc.mcDataDir, "options.txt");
      if (options.isFile()) {
        for (String line : Files.readAllLines(options.toPath(), StandardCharsets.UTF_8)) {
          for (int i = 0; i < KEY_LABELS.length; i++) {
            String prefix = "key_" + KEY_LABELS[i] + ":";
            if (found[i] || !line.startsWith(prefix)) continue;
            try { chosenCodes[i] = Integer.parseInt(line.substring(prefix.length()).trim()); } catch (NumberFormatException ignored) { }
          }
        }
      }
      saveChosenCodes(mc);
    } catch (Throwable error) {
      Sui.reportOnce("staff key codes", error);
    }
  }

  private void saveChosenCodes(Minecraft mc) {
    try {
      StringBuilder text = new StringBuilder();
      for (int i = 0; i < KEY_LABELS.length; i++) text.append(KEY_LABELS[i]).append('=').append(chosenCodes[i]).append('\n');
      File file = new File(mc.mcDataDir, "config/sapphire-staff-keys.txt");
      File parent = file.getParentFile();
      if (parent != null && !parent.isDirectory() && !parent.mkdirs()) return;
      Files.write(file.toPath(), text.toString().getBytes(StandardCharsets.UTF_8));
    } catch (Throwable error) {
      Sui.reportOnce("staff key codes", error);
    }
  }

  /**
   * Adds the two keybinds to Controls when staff mode starts.
   */
  private void registerKeys(Minecraft mc) {
    KeyBinding[] old = mc.gameSettings.keyBindings;
    KeyBinding[] all = Arrays.copyOf(old, old.length + KEY_LABELS.length);
    for (int i = 0; i < KEY_LABELS.length; i++) {
      if (keys[i] == null) keys[i] = new KeyBinding(KEY_LABELS[i], Keyboard.KEY_NONE, name());
      keys[i].setKeyCode(chosenCodes[i]);
      all[old.length + i] = keys[i];
    }
    mc.gameSettings.keyBindings = all;
    KeyBinding.resetKeyBindingArrayAndHash();
    keysRegistered = true;
  }

  /**
   * Removes the keybinds when staff mode ends, remembering any key the player picked meanwhile.
   */
  private void unregisterKeys(Minecraft mc) {
    for (int i = 0; i < KEY_LABELS.length; i++) {
      if (keys[i] != null) {
        chosenCodes[i] = keys[i].getKeyCode();
        // the hidden bind must never swallow a key press
        keys[i].setKeyCode(Keyboard.KEY_NONE);
      }
    }
    saveChosenCodes(mc);
    java.util.List<KeyBinding> kept = new java.util.ArrayList<>(Arrays.asList(mc.gameSettings.keyBindings));
    kept.removeAll(Arrays.asList(keys));
    mc.gameSettings.keyBindings = kept.toArray(new KeyBinding[kept.size()]);
    KeyBinding.resetKeyBindingArrayAndHash();
    keysRegistered = false;
    keyWasDown = false;
  }

  private void pollKeys(Minecraft mc) {
    boolean changed = false;
    for (int i = 0; i < KEY_LABELS.length; i++) {
      int code = keys[i].getKeyCode();
      if (code != chosenCodes[i]) { chosenCodes[i] = code; changed = true; }
    }
    if (changed) saveChosenCodes(mc);
    KeyBinding xrayKey = keys[XRAY_KEY], tagKey = keys[TAGS_KEY];
    if (xrayKey.getKeyCode() != 0 && mc.currentScreen == null) {
      // the state of the KeyBinding also covers mouse buttons, where Keyboard.isKeyDown would throw on a negative code
      boolean down = xrayKey.isKeyDown();
      if (down && !keyWasDown) {
        xray.set(!xray.get());
        announce("X-Ray", xray.get(), call("allowsXray"));
      }
      keyWasDown = down;
    }
    if (tagKey.getKeyCode() != 0 && mc.currentScreen == null) {
      while (tagKey.isPressed()) toggleStickyTags();
    }
  }
}
