package dev.hcfopt;

import java.lang.reflect.Field;
import net.minecraft.server.MinecraftServer;

/**
 * Keeps Ornithe Standard Libraries working when a singleplayer world is opened right after leaving another.
 *
 * <p>The library keeps the running server in a static field, which a server sets when it starts and clears when it
 * stopped. A new server can start while the old one is still saving, which then clears the field of the new one and
 * crashes it. The library also refuses to set up a world while the last one is still set up.
 *
 * <p>Every server thread remembers the one before it, and a new singleplayer server waits up to 10 seconds for that one to
 * end before it loads its worlds. It then sets the field to itself, and again on every tick.
 * {@code -Dsapphire.oslServerFix=false} turns this off.
 */
public final class OslServerRace {
  private static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("sapphire.oslServerFix"));
  private static final long WAIT_MS = 10_000L;
  private static volatile Thread last;
  private static final ThreadLocal<Thread> PREVIOUS = new ThreadLocal<>();
  private static Field field;
  private static boolean looked;

  private OslServerRace() {
  }

  /**
   * Invoked when a server thread starts. Remembers the thread of the server before it.
   */
  public static void running(MinecraftServer server) {
    if (!ENABLED) return;
    Thread current = Thread.currentThread();
    Thread before = last;
    if (before != null && before != current) PREVIOUS.set(before);
    last = current;
  }

  /**
   * Invoked when a new singleplayer server is about to load its worlds. Waits for the old server to end and then takes
   * the field.
   */
  public static void starting(MinecraftServer server) {
    if (!ENABLED) return;
    Thread old = PREVIOUS.get();
    PREVIOUS.remove();
    Thread current = Thread.currentThread();
    if (old != null && old != current && old.isAlive()) {
      try {
        old.join(WAIT_MS);
      } catch (InterruptedException e) {
        current.interrupt();
      }
    }
    keep(server);
  }

  public static void keep(MinecraftServer server) {
    if (!ENABLED || server == null) return;
    try {
      if (!looked) {
        looked = true;
        Field f = Class.forName("net.ornithemc.osl.lifecycle.impl.server.MinecraftServerAccess").getField("INSTANCE");
        f.setAccessible(true);
        field = f;
      }
      if (field != null && field.get(null) != server) field.set(null, server);
    } catch (Throwable missing) {
      // there is nothing to fix without the library, or in a version without the field
      field = null;
    }
  }
}
