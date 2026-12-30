package dev.sui.extra;

import dev.sui.Release;
import dev.sui.Sui;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarInputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Slot;

/**
 * The {@link InputExtra} the service gave this player, if any. It is kept in memory only.
 */
public final class Extras {
  /**
   * The version of what an extra is built against. To be raised when {@link InputExtra} or anything else extras use
   * changes.
   */
  public static final int LEVEL = 1;

  private static volatile String id = "";
  private static volatile Class<?> waiting;
  private static volatile boolean changed;
  private static InputExtra extra;
  private static boolean started, local;

  private Extras() {}

  /**
   * The id of the extra last given, or an empty string.
   */
  public static String id() { return id; }

  /**
   * Replaces the extra on the next tick.
   *
   * @param next The id of the new extra, or an empty string to have none.
   * @param jar The jar of the new extra. Its Main-Class is an {@link InputExtra}.
   */
  public static void give(String next, byte[] jar) throws IOException, ClassNotFoundException {
    waiting = next.isEmpty() ? null : read(jar);
    id = next;
    changed = true;
  }

  private static Class<?> read(byte[] jar) throws IOException, ClassNotFoundException {
    final Map<String, byte[]> classes = new HashMap<>();
    String main;
    try (JarInputStream in = new JarInputStream(new ByteArrayInputStream(jar))) {
      main = in.getManifest() == null ? null : in.getManifest().getMainAttributes().getValue(Attributes.Name.MAIN_CLASS);
      byte[] buffer = new byte[8192];
      for (JarEntry entry; (entry = in.getNextJarEntry()) != null; ) {
        if (!entry.getName().endsWith(".class")) continue;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        classes.put(entry.getName().substring(0, entry.getName().length() - 6).replace('/', '.'), out.toByteArray());
      }
    }
    if (main == null) throw new IOException("no main class");
    return new ClassLoader(Extras.class.getClassLoader()) {
      @Override protected Class<?> findClass(String name) throws ClassNotFoundException {
        byte[] code = classes.get(name);
        if (code == null) throw new ClassNotFoundException(name);
        return defineClass(name, code, 0, code.length);
      }
    }.loadClass(main);
  }

  private static void start() {
    started = true;
    String path = Release.DEV ? System.getProperty("sapphire.extra") : null;
    if (path == null) return;
    try {
      give("local", Files.readAllBytes(new File(path).toPath()));
      local = true;
    } catch (Exception | LinkageError error) {
      Sui.reportOnce("local extra", error);
    }
  }

  /**
   * Whether the service decides which extra is used. A development build can be started with one of its own.
   */
  public static boolean served() { return !local; }

  private static void change() {
    changed = false;
    remove();
    Class<?> type = waiting;
    waiting = null;
    if (type == null) return;
    try {
      InputExtra next = (InputExtra) type.getConstructor().newInstance();
      Sui.hud().add(next);
      Sui.config().added(next);
      extra = next;
    } catch (Exception | LinkageError error) {
      Sui.reportOnce("extra", error);
    }
  }

  private static void remove() {
    InputExtra old = extra;
    extra = null;
    if (old == null) return;
    Sui.config().removed(old);
    Sui.hud().remove(old);
  }

  private static void failed(Throwable error) {
    Sui.reportOnce("extra", error);
    remove();
  }

  public static void frame() {
    if (extra == null) return;
    try { extra.frame(); } catch (Exception | LinkageError error) { failed(error); }
  }

  public static boolean tick(Minecraft mc) {
    if (Sui.hud() == null || Sui.config() == null) return false;
    if (!started) start();
    if (changed) change();
    if (extra == null) return false;
    try {
      return extra.tick(mc);
    } catch (Exception | LinkageError error) {
      failed(error);
      return false;
    }
  }

  public static void release() {
    if (extra == null) return;
    try { extra.release(); } catch (Exception | LinkageError error) { failed(error); }
  }

  public static boolean attack(Minecraft mc, boolean pressed) {
    if (extra == null) return pressed;
    try {
      return extra.attack(mc, pressed);
    } catch (Exception | LinkageError error) {
      failed(error);
      return pressed;
    }
  }

  public static void quickMoved(Minecraft mc, GuiContainer gui, Slot slot) {
    if (extra == null) return;
    try { extra.quickMoved(mc, gui, slot); } catch (Exception | LinkageError error) { failed(error); }
  }

  public static boolean repeatQuickMove(Minecraft mc, GuiContainer gui, Slot slot) {
    if (extra == null) return false;
    try {
      return extra.repeatQuickMove(mc, gui, slot);
    } catch (Exception | LinkageError error) {
      failed(error);
      return false;
    }
  }

  public static int clicksHeld() {
    if (extra == null) return -1;
    try {
      return extra.clicksHeld();
    } catch (Exception | LinkageError error) {
      failed(error);
      return -1;
    }
  }
}
